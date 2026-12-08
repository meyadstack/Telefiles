import crypto from 'node:crypto';
import { Api, TelegramClient, sessions, password as telegramPassword, Logger } from 'telegram';
import { LogLevel } from 'telegram/extensions/Logger.js';
import { getTelegramCredentials } from '../config.js';
import { decryptText } from '../crypto.js';
import type { DbUserRow } from '../db.js';

const { StringSession } = sessions;

interface PendingLogin {
  client: TelegramClient;
  phoneNumber: string;
  phoneCodeHash: string;
  createdAt: number;
  needsPassword: boolean;
}

interface PendingQrLogin {
  client: TelegramClient;
  apiId: number;
  apiHash: string;
  qrUrl: string;
  expiresAt: number;
  createdAt: number;
}

interface PooledClient {
  client: TelegramClient;
  lastUsed: number;
}

const pendingLogins = new Map<string, PendingLogin>();
const pendingQrLogins = new Map<string, PendingQrLogin>();
const clientPool = new Map<string, PooledClient>();
const connectingPromises = new Map<string, Promise<TelegramClient>>();

const PENDING_TTL_MS = 10 * 60 * 1000;
const POOL_IDLE_TTL_MS = 30 * 60 * 1000;

function createLogger(): Logger {
  return new Logger(LogLevel.WARN);
}

export function normalizePhone(raw: string): string {
  const trimmed = raw.trim().replace(/[\s\-().]/g, '');
  if (!trimmed) return '';
  return trimmed.startsWith('+') ? trimmed : `+${trimmed}`;
}

export function translateTelegramError(err: unknown): { status: number; message: string; code?: string } {
  const anyErr = err as { errorMessage?: string; message?: string; seconds?: number };
  const code = anyErr?.errorMessage || '';
  const msg = anyErr?.message || 'Telegram request failed';

  if (code === 'PHONE_NUMBER_INVALID' || msg.includes('PHONE_NUMBER_INVALID')) {
    return { status: 400, code, message: 'Invalid phone number. Include your country code (e.g. +14155550199).' };
  }
  if (code === 'PHONE_CODE_INVALID' || msg.includes('PHONE_CODE_INVALID')) {
    return { status: 400, code, message: 'The verification code is incorrect. Check Telegram and try again.' };
  }
  if (code === 'PHONE_CODE_EXPIRED' || msg.includes('PHONE_CODE_EXPIRED')) {
    return { status: 400, code, message: 'That verification code has expired. Request a new code.' };
  }
  if (code === 'PHONE_CODE_EMPTY') {
    return { status: 400, code, message: 'Please enter the verification code sent to your Telegram.' };
  }
  if (code === 'PASSWORD_HASH_INVALID' || msg.includes('PASSWORD_HASH_INVALID')) {
    return { status: 400, code, message: 'Incorrect two-step verification password.' };
  }
  if (code === 'API_ID_INVALID' || msg.includes('API_ID_INVALID')) {
    return { status: 400, code, message: 'Invalid Telegram API ID or API Hash. Check your credentials from my.telegram.org.' };
  }
  if (code.startsWith('FLOOD_WAIT') || msg.includes('FLOOD_WAIT') || typeof anyErr?.seconds === 'number') {
    const secs = anyErr?.seconds ?? Number(code.split('_').pop() || 60);
    return {
      status: 429,
      code: 'FLOOD_WAIT',
      message: `Telegram rate limit reached. Please wait ${secs} seconds before trying again.`,
    };
  }
  if (code === 'PHONE_NUMBER_BANNED') {
    return { status: 403, code, message: 'This phone number is restricted by Telegram.' };
  }
  if (code === 'AUTH_KEY_UNREGISTERED' || code === 'SESSION_REVOKED' || code === 'USER_DEACTIVATED') {
    return { status: 401, code, message: 'Your Telegram session was revoked. Please sign in again.' };
  }
  return { status: 500, code: code || undefined, message: msg };
}

export async function startPhoneLogin(rawPhone: string): Promise<{
  loginToken: string;
  phoneNumber: string;
  isCodeViaApp: boolean;
}> {
  const creds = getTelegramCredentials();
  if (!creds) {
    throw new Error('Telegram API credentials are not configured yet.');
  }

  const phoneNumber = normalizePhone(rawPhone);
  if (!/^\+\d{7,15}$/.test(phoneNumber)) {
    throw Object.assign(new Error('Invalid phone number format'), { errorMessage: 'PHONE_NUMBER_INVALID' });
  }

  const client = new TelegramClient(new StringSession(''), creds.apiId, creds.apiHash, {
    connectionRetries: 5,
    baseLogger: createLogger(),
  });

  try {
    await client.connect();
    const sent = await client.sendCode({ apiId: creds.apiId, apiHash: creds.apiHash }, phoneNumber);
    const loginToken = crypto.randomBytes(24).toString('base64url');
    pendingLogins.set(loginToken, {
      client,
      phoneNumber,
      phoneCodeHash: sent.phoneCodeHash,
      createdAt: Date.now(),
      needsPassword: false,
    });
    return {
      loginToken,
      phoneNumber,
      isCodeViaApp: Boolean(sent.isCodeViaApp),
    };
  } catch (err) {
    await client.disconnect().catch(() => {});
    throw err;
  }
}

export interface CompletedTelegramAuth {
  client: TelegramClient;
  phoneNumber: string;
  telegramUserId: string;
  firstName: string;
  lastName: string | null;
  username: string | null;
  isPremium: boolean;
  sessionString: string;
}

async function extractAuthResult(client: TelegramClient, phoneNumber: string): Promise<CompletedTelegramAuth> {
  const me = await client.getMe();
  if (!(me instanceof Api.User)) {
    throw new Error('Could not resolve Telegram user profile.');
  }
  const resolvedPhone = phoneNumber || (me.phone ? normalizePhone(me.phone) : `tg:${me.id.toString()}`);
  const sessionString = String(client.session.save() ?? '');
  return {
    client,
    phoneNumber: resolvedPhone,
    telegramUserId: me.id.toString(),
    firstName: me.firstName || 'Telegram User',
    lastName: me.lastName || null,
    username: me.username || null,
    isPremium: Boolean(me.premium),
    sessionString,
  };
}

export async function verifyLoginCode(
  loginToken: string,
  code: string,
): Promise<
  | { status: 'authenticated'; auth: CompletedTelegramAuth }
  | { status: 'password_required'; passwordHint: string | null }
> {
  const pending = pendingLogins.get(loginToken);
  if (!pending) {
    throw new Error('Login session expired. Please request a new code.');
  }
  const cleanCode = code.trim().replace(/\s+/g, '');
  if (!cleanCode) {
    throw Object.assign(new Error('Code is required'), { errorMessage: 'PHONE_CODE_EMPTY' });
  }

  try {
    await pending.client.invoke(
      new Api.auth.SignIn({
        phoneNumber: pending.phoneNumber,
        phoneCodeHash: pending.phoneCodeHash,
        phoneCode: cleanCode,
      }),
    );
    const auth = await extractAuthResult(pending.client, pending.phoneNumber);
    pendingLogins.delete(loginToken);
    return { status: 'authenticated', auth };
  } catch (err: unknown) {
    const errorMessage = (err as { errorMessage?: string })?.errorMessage;
    if (errorMessage === 'SESSION_PASSWORD_NEEDED') {
      pending.needsPassword = true;
      const pwInfo = await pending.client.invoke(new Api.account.GetPassword());
      return {
        status: 'password_required',
        passwordHint: pwInfo.hint || null,
      };
    }
    throw err;
  }
}

export async function verifyLoginPassword(
  loginToken: string,
  twoFactorPassword: string,
): Promise<CompletedTelegramAuth> {
  const pending = pendingLogins.get(loginToken);
  if (!pending || !pending.needsPassword) {
    throw new Error('Two-step verification session expired. Please start login again.');
  }

  const pwInfo = await pending.client.invoke(new Api.account.GetPassword());
  const srpCheck = await telegramPassword.computeCheck(pwInfo, twoFactorPassword);
  await pending.client.invoke(new Api.auth.CheckPassword({ password: srpCheck }));

  const auth = await extractAuthResult(pending.client, pending.phoneNumber);
  pendingLogins.delete(loginToken);
  return auth;
}

function buildQrLoginUrl(tokenBytes: Buffer | Uint8Array): string {
  const buf = Buffer.isBuffer(tokenBytes) ? tokenBytes : Buffer.from(tokenBytes);
  return `tg://login?token=${buf.toString('base64url')}`;
}

export async function startQrLogin(): Promise<{
  qrId: string;
  qrUrl: string;
  expiresAt: string;
}> {
  const creds = getTelegramCredentials();
  if (!creds) {
    throw new Error('Telegram API credentials are not configured yet.');
  }

  const client = new TelegramClient(new StringSession(''), creds.apiId, creds.apiHash, {
    connectionRetries: 5,
    baseLogger: createLogger(),
  });

  try {
    await client.connect();
    const exported = await client.invoke(
      new Api.auth.ExportLoginToken({
        apiId: creds.apiId,
        apiHash: creds.apiHash,
        exceptIds: [],
      }),
    );

    if (!(exported instanceof Api.auth.LoginToken)) {
      throw new Error('Unexpected QR login token response from Telegram.');
    }

    const qrId = crypto.randomBytes(20).toString('base64url');
    const qrUrl = buildQrLoginUrl(exported.token);
    const expiresAt = Number(exported.expires) * 1000;

    pendingQrLogins.set(qrId, {
      client,
      apiId: creds.apiId,
      apiHash: creds.apiHash,
      qrUrl,
      expiresAt,
      createdAt: Date.now(),
    });

    return {
      qrId,
      qrUrl,
      expiresAt: new Date(expiresAt).toISOString(),
    };
  } catch (err) {
    await client.disconnect().catch(() => {});
    throw err;
  }
}

export async function pollQrLogin(qrId: string): Promise<
  | { status: 'expired' }
  | { status: 'pending'; qrUrl: string; expiresAt: string }
  | { status: 'password_required'; loginToken: string; passwordHint: string | null }
  | { status: 'authenticated'; auth: CompletedTelegramAuth }
> {
  const pending = pendingQrLogins.get(qrId);
  if (!pending) {
    return { status: 'expired' };
  }

  try {
    let result = await pending.client.invoke(
      new Api.auth.ExportLoginToken({
        apiId: pending.apiId,
        apiHash: pending.apiHash,
        exceptIds: [],
      }),
    );

    if (result instanceof Api.auth.LoginTokenMigrateTo) {
      await pending.client._switchDC(result.dcId);
      result = await pending.client.invoke(
        new Api.auth.ImportLoginToken({ token: result.token }),
      );
    }

    if (result instanceof Api.auth.LoginTokenSuccess) {
      const me = await pending.client.getMe();
      const phoneStr = me instanceof Api.User && me.phone ? normalizePhone(me.phone) : '+0000000000';
      const auth = await extractAuthResult(pending.client, phoneStr);
      pendingQrLogins.delete(qrId);
      return { status: 'authenticated', auth };
    }

    if (result instanceof Api.auth.LoginToken) {
      const qrUrl = buildQrLoginUrl(result.token);
      const expiresAt = Number(result.expires) * 1000;
      pending.qrUrl = qrUrl;
      pending.expiresAt = expiresAt;
      return {
        status: 'pending',
        qrUrl,
        expiresAt: new Date(expiresAt).toISOString(),
      };
    }

    return {
      status: 'pending',
      qrUrl: pending.qrUrl,
      expiresAt: new Date(pending.expiresAt).toISOString(),
    };
  } catch (err: unknown) {
    const errorMessage = (err as { errorMessage?: string })?.errorMessage;
    if (errorMessage === 'SESSION_PASSWORD_NEEDED') {
      const pwInfo = await pending.client.invoke(new Api.account.GetPassword());
      const loginToken = crypto.randomBytes(24).toString('base64url');
      pendingLogins.set(loginToken, {
        client: pending.client,
        phoneNumber: '',
        phoneCodeHash: '',
        createdAt: Date.now(),
        needsPassword: true,
      });
      pendingQrLogins.delete(qrId);
      return {
        status: 'password_required',
        loginToken,
        passwordHint: pwInfo.hint || null,
      };
    }
    throw err;
  }
}

export function registerUserClient(userId: string, client: TelegramClient): void {
  const existing = clientPool.get(userId);
  if (existing && existing.client !== client) {
    existing.client.disconnect().catch(() => {});
  }
  clientPool.set(userId, { client, lastUsed: Date.now() });
}

export async function getUserClient(user: DbUserRow): Promise<TelegramClient> {
  if (user.storage_mode !== 'telegram') {
    throw new Error('User is in sandbox storage mode.');
  }
  const cached = clientPool.get(user.id);
  if (cached) {
    cached.lastUsed = Date.now();
    if (!cached.client.connected) {
      await cached.client.connect();
    }
    return cached.client;
  }

  const inflight = connectingPromises.get(user.id);
  if (inflight) return inflight;

  const promise = (async () => {
    const creds = getTelegramCredentials();
    if (!creds) {
      throw new Error('Telegram API credentials are not configured on the server.');
    }
    if (!user.encrypted_session) {
      throw Object.assign(new Error('Missing Telegram session'), { errorMessage: 'AUTH_KEY_UNREGISTERED' });
    }
    const sessionStr = decryptText(user.encrypted_session);
    const client = new TelegramClient(new StringSession(sessionStr), creds.apiId, creds.apiHash, {
      connectionRetries: 5,
      baseLogger: createLogger(),
    });
    await client.connect();
    const authorized = await client.isUserAuthorized();
    if (!authorized) {
      await client.disconnect().catch(() => {});
      throw Object.assign(new Error('Session no longer authorized'), { errorMessage: 'SESSION_REVOKED' });
    }
    clientPool.set(user.id, { client, lastUsed: Date.now() });
    return client;
  })();

  connectingPromises.set(user.id, promise);
  try {
    return await promise;
  } finally {
    connectingPromises.delete(user.id);
  }
}

export async function disconnectUserClient(userId: string): Promise<void> {
  const cached = clientPool.get(userId);
  if (cached) {
    clientPool.delete(userId);
    await cached.client.disconnect().catch(() => {});
  }
}

export async function shutdownAllClients(): Promise<void> {
  const tasks: Promise<unknown>[] = [];
  for (const [, p] of pendingLogins) {
    tasks.push(p.client.disconnect().catch(() => {}));
  }
  pendingLogins.clear();
  for (const [, q] of pendingQrLogins) {
    tasks.push(q.client.disconnect().catch(() => {}));
  }
  pendingQrLogins.clear();
  for (const [, c] of clientPool) {
    tasks.push(c.client.disconnect().catch(() => {}));
  }
  clientPool.clear();
  await Promise.allSettled(tasks);
}

// Background cleanup for abandoned login flows and idle Telegram clients
const cleanupTimer = setInterval(() => {
  const now = Date.now();
  for (const [token, pending] of pendingLogins) {
    if (now - pending.createdAt > PENDING_TTL_MS) {
      pendingLogins.delete(token);
      pending.client.disconnect().catch(() => {});
    }
  }
  for (const [qrId, pending] of pendingQrLogins) {
    if (now - pending.createdAt > PENDING_TTL_MS) {
      pendingQrLogins.delete(qrId);
      pending.client.disconnect().catch(() => {});
    }
  }
  for (const [userId, entry] of clientPool) {
    if (now - entry.lastUsed > POOL_IDLE_TTL_MS) {
      clientPool.delete(userId);
      entry.client.disconnect().catch(() => {});
    }
  }
}, 60_000);
cleanupTimer.unref();
