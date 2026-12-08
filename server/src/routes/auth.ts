import crypto from 'node:crypto';
import { Router, type Response } from 'express';
import { z } from 'zod';
import { getTelegramCredentials, saveTelegramCredentials } from '../config.js';
import { encryptText, generateSessionToken, hashToken } from '../crypto.js';
import {
  createAuthSession,
  deleteAuthSession,
  getStorageStats,
  getUserById,
  toUserProfile,
  upsertUser,
} from '../db.js';
import { requireAuth, SESSION_COOKIE_NAME } from '../middleware/auth.js';
import {
  disconnectUserClient,
  normalizePhone,
  pollQrLogin,
  registerUserClient,
  startPhoneLogin,
  startQrLogin,
  translateTelegramError,
  verifyLoginCode,
  verifyLoginPassword,
} from '../telegram/manager.js';
import { ensureStorageChannel } from '../telegram/storage.js';
import {
  TELEGRAM_MAX_FILE_SIZE_PREMIUM,
  TELEGRAM_MAX_FILE_SIZE_STANDARD,
  type AuthConfigResponse,
} from '../../../shared/types.js';

export const authRouter = Router();

interface SandboxPending {
  phoneNumber: string;
  code: string;
  createdAt: number;
}

interface SandboxQrPending {
  qrUrl: string;
  expiresAt: number;
  approved: boolean;
  phoneNumber: string;
}

const sandboxPending = new Map<string, SandboxPending>();
const sandboxQrPending = new Map<string, SandboxQrPending>();

function setSessionCookie(res: Response, rawToken: string): void {
  res.cookie(SESSION_COOKIE_NAME, rawToken, {
    httpOnly: true,
    sameSite: 'lax',
    secure: process.env.NODE_ENV === 'production',
    path: '/',
    maxAge: 30 * 24 * 60 * 60 * 1000,
  });
}

authRouter.get('/config', (_req, res) => {
  const creds = getTelegramCredentials();
  const payload: AuthConfigResponse = {
    telegramConfigured: Boolean(creds),
    apiIdPreview: creds ? `${String(creds.apiId).slice(0, 3)}••••` : null,
    sandboxAvailable: true,
    maxFileSizeStandardBytes: TELEGRAM_MAX_FILE_SIZE_STANDARD,
    maxFileSizePremiumBytes: TELEGRAM_MAX_FILE_SIZE_PREMIUM,
  };
  res.json(payload);
});

const setupSchema = z.object({
  apiId: z.union([z.number(), z.string()]).transform((v) => Number(v)),
  apiHash: z.string().min(16),
});

authRouter.post('/setup-credentials', (req, res) => {
  const parsed = setupSchema.safeParse(req.body);
  if (!parsed.success) {
    res.status(400).json({ error: 'Provide a valid numeric API ID and hex API Hash from my.telegram.org.' });
    return;
  }
  try {
    saveTelegramCredentials(parsed.data.apiId, parsed.data.apiHash);
    res.json({
      ok: true,
      telegramConfigured: true,
      apiIdPreview: `${String(parsed.data.apiId).slice(0, 3)}••••`,
    });
  } catch (err) {
    res.status(400).json({ error: (err as Error).message });
  }
});

const sendCodeSchema = z.object({
  phoneNumber: z.string().min(6),
  mode: z.enum(['telegram', 'sandbox']).optional().default('telegram'),
});

authRouter.post('/send-code', async (req, res) => {
  const parsed = sendCodeSchema.safeParse(req.body);
  if (!parsed.success) {
    res.status(400).json({ error: 'Enter a valid phone number including country code (e.g. +14155550199).' });
    return;
  }

  const { phoneNumber, mode } = parsed.data;

  if (mode === 'sandbox') {
    const normalized = normalizePhone(phoneNumber);
    if (!/^\+\d{7,15}$/.test(normalized)) {
      res.status(400).json({ error: 'Invalid phone number. Include your country code (e.g. +14155550199).' });
      return;
    }
    const loginToken = `sbx_${crypto.randomBytes(20).toString('base64url')}`;
    sandboxPending.set(loginToken, {
      phoneNumber: normalized,
      code: '123456',
      createdAt: Date.now(),
    });
    res.json({
      loginToken,
      phoneNumber: normalized,
      isCodeViaApp: false,
      mode: 'sandbox',
      sandboxHint: 'Local Sandbox Mode: enter verification code 123456',
    });
    return;
  }

  if (!getTelegramCredentials()) {
    res.status(400).json({
      error: 'Telegram API ID & API Hash are not configured yet. Add them in Server Credentials or .env first.',
      needsCredentials: true,
    });
    return;
  }

  try {
    const result = await startPhoneLogin(phoneNumber);
    res.json({
      loginToken: result.loginToken,
      phoneNumber: result.phoneNumber,
      isCodeViaApp: result.isCodeViaApp,
      mode: 'telegram',
    });
  } catch (err) {
    const mapped = translateTelegramError(err);
    res.status(mapped.status).json({ error: mapped.message, code: mapped.code });
  }
});

const verifyCodeSchema = z.object({
  loginToken: z.string().min(10),
  code: z.string().min(3),
});

authRouter.post('/verify-code', async (req, res) => {
  const parsed = verifyCodeSchema.safeParse(req.body);
  if (!parsed.success) {
    res.status(400).json({ error: 'Enter the verification code sent to your Telegram account.' });
    return;
  }

  const { loginToken, code } = parsed.data;

  if (loginToken.startsWith('sbx_')) {
    const pending = sandboxPending.get(loginToken);
    if (!pending || Date.now() - pending.createdAt > 10 * 60 * 1000) {
      sandboxPending.delete(loginToken);
      res.status(400).json({ error: 'Sandbox verification expired. Request a new code.' });
      return;
    }
    if (code.trim() !== pending.code) {
      res.status(400).json({ error: 'Invalid sandbox verification code. Use 123456.' });
      return;
    }
    sandboxPending.delete(loginToken);

    const digits = pending.phoneNumber.replace(/\D/g, '');
    const userRow = upsertUser({
      phone: pending.phoneNumber,
      telegramUserId: `sandbox_${digits}`,
      firstName: `User ${digits.slice(-4)}`,
      lastName: null,
      username: `telefiles_${digits.slice(-4)}`,
      storageMode: 'sandbox',
      encryptedSession: null,
      storageChannelId: `sandbox_ch_${digits}`,
      storageChannelAccessHash: 'sandbox',
      storageChannelTitle: 'Telefiles Cloud (Local Sandbox)',
    });

    const rawToken = generateSessionToken();
    createAuthSession(hashToken(rawToken), userRow.id);
    setSessionCookie(res, rawToken);

    res.json({
      status: 'authenticated',
      user: toUserProfile(userRow),
      stats: getStorageStats(userRow.id),
    });
    return;
  }

  try {
    const result = await verifyLoginCode(loginToken, code);
    if (result.status === 'password_required') {
      res.json({
        status: 'password_required',
        passwordHint: result.passwordHint,
      });
      return;
    }

    const { auth } = result;
    const encryptedSession = encryptText(auth.sessionString);
    let userRow = upsertUser({
      phone: auth.phoneNumber,
      telegramUserId: auth.telegramUserId,
      firstName: auth.firstName,
      lastName: auth.lastName,
      username: auth.username,
      isPremium: auth.isPremium,
      storageMode: 'telegram',
      encryptedSession,
    });

    registerUserClient(userRow.id, auth.client);
    await ensureStorageChannel(auth.client, userRow);
    userRow = getUserById(userRow.id) ?? userRow;

    const rawToken = generateSessionToken();
    createAuthSession(hashToken(rawToken), userRow.id);
    setSessionCookie(res, rawToken);

    res.json({
      status: 'authenticated',
      user: toUserProfile(userRow),
      stats: getStorageStats(userRow.id),
    });
  } catch (err) {
    const mapped = translateTelegramError(err);
    res.status(mapped.status).json({ error: mapped.message, code: mapped.code });
  }
});

const verifyPasswordSchema = z.object({
  loginToken: z.string().min(10),
  password: z.string().min(1),
});

authRouter.post('/verify-password', async (req, res) => {
  const parsed = verifyPasswordSchema.safeParse(req.body);
  if (!parsed.success) {
    res.status(400).json({ error: 'Enter your Telegram two-step verification password.' });
    return;
  }

  try {
    const auth = await verifyLoginPassword(parsed.data.loginToken, parsed.data.password);
    const encryptedSession = encryptText(auth.sessionString);
    let userRow = upsertUser({
      phone: auth.phoneNumber,
      telegramUserId: auth.telegramUserId,
      firstName: auth.firstName,
      lastName: auth.lastName,
      username: auth.username,
      isPremium: auth.isPremium,
      storageMode: 'telegram',
      encryptedSession,
    });

    registerUserClient(userRow.id, auth.client);
    await ensureStorageChannel(auth.client, userRow);
    userRow = getUserById(userRow.id) ?? userRow;

    const rawToken = generateSessionToken();
    createAuthSession(hashToken(rawToken), userRow.id);
    setSessionCookie(res, rawToken);

    res.json({
      status: 'authenticated',
      user: toUserProfile(userRow),
      stats: getStorageStats(userRow.id),
    });
  } catch (err) {
    const mapped = translateTelegramError(err);
    res.status(mapped.status).json({ error: mapped.message, code: mapped.code });
  }
});

authRouter.get('/me', requireAuth, (req, res) => {
  const user = req.user!;
  res.json({
    user: toUserProfile(user),
    stats: getStorageStats(user.id),
  });
});

authRouter.post('/logout', requireAuth, async (req, res) => {
  const user = req.user!;
  if (req.sessionTokenHash) {
    deleteAuthSession(req.sessionTokenHash);
  }
  await disconnectUserClient(user.id);
  res.clearCookie(SESSION_COOKIE_NAME, { path: '/' });
  res.json({ ok: true });
});

const qrStartSchema = z.object({
  mode: z.enum(['telegram', 'sandbox']).optional().default('telegram'),
});

authRouter.post('/qr/start', async (req, res) => {
  const parsed = qrStartSchema.safeParse(req.body ?? {});
  const mode = parsed.success ? parsed.data.mode : 'telegram';

  if (mode === 'sandbox') {
    const qrId = `sbxqr_${crypto.randomBytes(16).toString('base64url')}`;
    const qrUrl = `tg://login?token=sandbox_${qrId}`;
    const expiresAt = Date.now() + 5 * 60 * 1000;
    sandboxQrPending.set(qrId, {
      qrUrl,
      expiresAt,
      approved: false,
      phoneNumber: '+14155550199',
    });
    res.json({
      qrId,
      qrUrl,
      expiresAt: new Date(expiresAt).toISOString(),
      mode: 'sandbox',
    });
    return;
  }

  if (!getTelegramCredentials()) {
    res.status(400).json({
      error: 'Telegram API ID & API Hash are not configured yet. Add them in Server Credentials or .env first.',
      needsCredentials: true,
    });
    return;
  }

  try {
    const started = await startQrLogin();
    res.json({
      qrId: started.qrId,
      qrUrl: started.qrUrl,
      expiresAt: started.expiresAt,
      mode: 'telegram',
    });
  } catch (err) {
    const mapped = translateTelegramError(err);
    res.status(mapped.status).json({ error: mapped.message, code: mapped.code });
  }
});

authRouter.post('/qr/sandbox-approve/:qrId', (req, res) => {
  const qrId = req.params.qrId;
  const entry = sandboxQrPending.get(qrId);
  if (!entry || Date.now() > entry.expiresAt) {
    sandboxQrPending.delete(qrId);
    res.status(404).json({ error: 'QR session expired.' });
    return;
  }
  const phone = typeof req.body?.phoneNumber === 'string' && req.body.phoneNumber.trim()
    ? normalizePhone(req.body.phoneNumber)
    : entry.phoneNumber;
  entry.phoneNumber = phone;
  entry.approved = true;
  res.json({ ok: true });
});

authRouter.get('/qr/status/:qrId', async (req, res) => {
  const qrId = req.params.qrId;

  if (qrId.startsWith('sbxqr_')) {
    const entry = sandboxQrPending.get(qrId);
    if (!entry || Date.now() > entry.expiresAt) {
      sandboxQrPending.delete(qrId);
      res.json({ status: 'expired' });
      return;
    }
    if (!entry.approved) {
      res.json({
        status: 'pending',
        qrUrl: entry.qrUrl,
        expiresAt: new Date(entry.expiresAt).toISOString(),
      });
      return;
    }
    sandboxQrPending.delete(qrId);
    const digits = entry.phoneNumber.replace(/\D/g, '') || '0199';
    const userRow = upsertUser({
      phone: entry.phoneNumber,
      telegramUserId: `sandbox_${digits}`,
      firstName: `User ${digits.slice(-4)}`,
      lastName: null,
      username: `telefiles_${digits.slice(-4)}`,
      storageMode: 'sandbox',
      encryptedSession: null,
      storageChannelId: `sandbox_ch_${digits}`,
      storageChannelAccessHash: 'sandbox',
      storageChannelTitle: 'Telefiles Cloud (Local Sandbox)',
    });
    const rawToken = generateSessionToken();
    createAuthSession(hashToken(rawToken), userRow.id);
    setSessionCookie(res, rawToken);
    res.json({
      status: 'authenticated',
      user: toUserProfile(userRow),
      stats: getStorageStats(userRow.id),
    });
    return;
  }

  try {
    const polled = await pollQrLogin(qrId);
    if (polled.status === 'expired' || polled.status === 'pending' || polled.status === 'password_required') {
      res.json(polled);
      return;
    }

    const { auth } = polled;
    const encryptedSession = encryptText(auth.sessionString);
    let userRow = upsertUser({
      phone: auth.phoneNumber,
      telegramUserId: auth.telegramUserId,
      firstName: auth.firstName,
      lastName: auth.lastName,
      username: auth.username,
      isPremium: auth.isPremium,
      storageMode: 'telegram',
      encryptedSession,
    });

    registerUserClient(userRow.id, auth.client);
    await ensureStorageChannel(auth.client, userRow);
    userRow = getUserById(userRow.id) ?? userRow;

    const rawToken = generateSessionToken();
    createAuthSession(hashToken(rawToken), userRow.id);
    setSessionCookie(res, rawToken);

    res.json({
      status: 'authenticated',
      user: toUserProfile(userRow),
      stats: getStorageStats(userRow.id),
    });
  } catch (err) {
    const mapped = translateTelegramError(err);
    res.status(mapped.status).json({ error: mapped.message, code: mapped.code });
  }
});
