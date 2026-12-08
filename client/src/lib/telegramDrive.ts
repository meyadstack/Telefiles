import bigInt from 'big-integer';
import { Api, TelegramClient, sessions, password as telegramPassword } from 'telegram';
import { NewMessage, type NewMessageEvent } from 'telegram/events';
import { Logger, LogLevel } from 'telegram/extensions/Logger';
import {
  TELEGRAM_MAX_FILE_SIZE_PREMIUM,
  TELEGRAM_MAX_FILE_SIZE_STANDARD,
  type BreadcrumbItem,
  type CloudIndexManifest,
  type FileItem,
  type FolderItem,
  type GalleryFolderSummary,
  type MediaKind,
  type StorageStats,
  type StoredFileRecord,
  type StoredFolderRecord,
  type TelegramChatTarget,
  type UserProfile,
} from '../../../shared/types';

const { StringSession } = sessions;

const STORAGE_CHANNEL_TITLE = 'Telefiles Cloud';
const INDEX_FILENAME = 'telefiles-index.json';
const INDEX_CAPTION = '#telefiles_index_v2';

const LS_API_ID = 'telefiles_tg_api_id';
const LS_API_HASH = 'telefiles_tg_api_hash';
const LS_SESSION = 'telefiles_tg_session';

export interface SavedCredentials {
  apiId: number;
  apiHash: string;
}

const IMAGE_EXTS = new Set(['.jpg', '.jpeg', '.png', '.gif', '.webp', '.avif', '.bmp', '.svg', '.heic', '.heif']);
const VIDEO_EXTS = new Set(['.mp4', '.webm', '.mov', '.mkv', '.avi', '.m4v', '.ogv']);
const AUDIO_EXTS = new Set(['.mp3', '.wav', '.ogg', '.flac', '.m4a', '.aac', '.opus']);
const ARCHIVE_EXTS = new Set(['.zip', '.tar', '.gz', '.tgz', '.rar', '.7z']);
const DOC_EXTS = new Set(['.pdf', '.doc', '.docx', '.xls', '.xlsx', '.ppt', '.pptx', '.txt', '.md', '.csv', '.json']);

export function classifyMediaKind(mimeType: string, fileName: string): MediaKind {
  const mime = (mimeType || '').toLowerCase();
  const dot = fileName.lastIndexOf('.');
  const ext = dot >= 0 ? fileName.slice(dot).toLowerCase() : '';
  if (mime.startsWith('image/') || IMAGE_EXTS.has(ext)) return 'image';
  if (mime.startsWith('video/') || VIDEO_EXTS.has(ext)) return 'video';
  if (mime.startsWith('audio/') || AUDIO_EXTS.has(ext)) return 'audio';
  if (ARCHIVE_EXTS.has(ext) || mime.includes('zip') || mime.includes('compressed')) return 'archive';
  if (DOC_EXTS.has(ext) || mime === 'application/pdf' || mime.startsWith('text/')) return 'document';
  return 'other';
}

export function normalizePhone(raw: string): string {
  const clean = raw.trim().replace(/[\s\-().]/g, '');
  if (!clean) return '';
  return clean.startsWith('+') ? clean : `+${clean}`;
}

export function translateTelegramError(err: unknown): string {
  const anyErr = err as { errorMessage?: string; message?: string; seconds?: number };
  const code = anyErr?.errorMessage || '';
  const msg = anyErr?.message || 'Telegram request failed';

  if (code === 'PHONE_NUMBER_INVALID' || msg.includes('PHONE_NUMBER_INVALID')) {
    return 'Invalid phone number. Include your country code (e.g. +14155550199).';
  }
  if (code === 'PHONE_CODE_INVALID' || msg.includes('PHONE_CODE_INVALID')) {
    return 'Incorrect verification code. Check Telegram and try again.';
  }
  if (code === 'PHONE_CODE_EXPIRED' || msg.includes('PHONE_CODE_EXPIRED')) {
    return 'Verification code expired. Request a new code.';
  }
  if (code === 'PASSWORD_HASH_INVALID' || msg.includes('PASSWORD_HASH_INVALID')) {
    return 'Incorrect two-step verification password.';
  }
  if (code === 'API_ID_INVALID' || msg.includes('API_ID_INVALID')) {
    return 'Invalid Telegram API ID or API Hash. Check your credentials from my.telegram.org/apps.';
  }
  if (code.startsWith('FLOOD_WAIT') || typeof anyErr?.seconds === 'number') {
    const secs = anyErr?.seconds ?? Number(code.split('_').pop() || 60);
    return `Telegram rate limit reached. Wait ${secs} seconds and try again.`;
  }
  if (code === 'AUTH_TOKEN_INVALID' || code === 'AUTH_TOKEN_EXPIRED') {
    return 'QR code expired or invalid. Refresh QR and scan again.';
  }
  return msg;
}

function bytesToBase64Url(bytes: Uint8Array): string {
  let binary = '';
  for (let i = 0; i < bytes.length; i++) {
    binary += String.fromCharCode(bytes[i]!);
  }
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/g, '');
}

function base64UrlToBuffer(str: string): Buffer {
  const padded = str.replace(/-/g, '+').replace(/_/g, '/') + '==='.slice((str.length + 3) % 4);
  const bin = atob(padded);
  const arr = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) {
    arr[i] = bin.charCodeAt(i);
  }
  return Buffer.from(arr);
}

async function createImageThumbnailAndDims(
  file: File,
): Promise<{ width: number | null; height: number | null; thumbBlob: Blob | null }> {
  try {
    const url = URL.createObjectURL(file);
    try {
      const img = await new Promise<HTMLImageElement>((resolve, reject) => {
        const el = new Image();
        el.onload = () => resolve(el);
        el.onerror = reject;
        el.src = url;
      });
      const width = img.naturalWidth || null;
      const height = img.naturalHeight || null;
      const maxDim = 320;
      const scale = Math.min(1, maxDim / Math.max(img.naturalWidth || 1, img.naturalHeight || 1));
      const tw = Math.max(1, Math.round((img.naturalWidth || 1) * scale));
      const th = Math.max(1, Math.round((img.naturalHeight || 1) * scale));
      const canvas = document.createElement('canvas');
      canvas.width = tw;
      canvas.height = th;
      const ctx = canvas.getContext('2d');
      if (!ctx) return { width, height, thumbBlob: null };
      ctx.drawImage(img, 0, 0, tw, th);
      const blob = await new Promise<Blob | null>((resolve) =>
        canvas.toBlob((b) => resolve(b), 'image/jpeg', 0.8),
      );
      return { width, height, thumbBlob: blob };
    } finally {
      URL.revokeObjectURL(url);
    }
  } catch {
    return { width: null, height: null, thumbBlob: null };
  }
}

class DirectTelegramDrive {
  private client: TelegramClient | null = null;
  private pendingPhone = '';
  private pendingPhoneCodeHash = '';

  private channelPeer: Api.InputPeerChannel | null = null;
  private channelIdStr = '';
  private channelTitle = STORAGE_CHANNEL_TITLE;
  private indexMessageId: number | null = null;
  private manifest: CloudIndexManifest = {
    version: 2,
    updatedAt: new Date().toISOString(),
    folders: [],
    files: [],
  };
  private userProfile: UserProfile | null = null;

  private thumbCache = new Map<number, string>();
  private mediaCache = new Map<number, string>();
  private thumbInflight = new Map<number, Promise<string | null>>();

  getCredentials(): SavedCredentials | null {
    const rawId = localStorage.getItem(LS_API_ID) || (import.meta.env.VITE_TELEGRAM_API_ID as string | undefined) || '';
    const rawHash = localStorage.getItem(LS_API_HASH) || (import.meta.env.VITE_TELEGRAM_API_HASH as string | undefined) || '';
    const apiId = Number(rawId.trim());
    const apiHash = rawHash.trim();
    if (Number.isInteger(apiId) && apiId > 0 && apiHash.length >= 16) {
      return { apiId, apiHash };
    }
    return null;
  }

  saveCredentials(apiId: number, apiHash: string): SavedCredentials {
    const cleanHash = apiHash.trim();
    if (!Number.isInteger(apiId) || apiId <= 0) {
      throw new Error('Telegram API ID must be a positive integer.');
    }
    if (!/^[a-fA-F0-9]{16,64}$/.test(cleanHash)) {
      throw new Error('Telegram API Hash must be a valid hex string from my.telegram.org/apps.');
    }
    localStorage.setItem(LS_API_ID, String(apiId));
    localStorage.setItem(LS_API_HASH, cleanHash);
    return { apiId, apiHash: cleanHash };
  }

  hasSavedSession(): boolean {
    return Boolean(localStorage.getItem(LS_SESSION) && this.getCredentials());
  }

  private async ensureClient(fresh = false): Promise<TelegramClient> {
    const creds = this.getCredentials();
    if (!creds) {
      throw new Error('Enter your Telegram API ID & API Hash from my.telegram.org/apps first.');
    }
    if (fresh && this.client) {
      await this.client.disconnect().catch(() => {});
      this.client = null;
    }
    if (!this.client) {
      const savedSession = fresh ? '' : localStorage.getItem(LS_SESSION) || '';
      this.client = new TelegramClient(new StringSession(savedSession), creds.apiId, creds.apiHash, {
        connectionRetries: 5,
        useWSS: true,
        baseLogger: new Logger(LogLevel.WARN),
      });
    }
    if (!this.client.connected) {
      await this.client.connect();
    }
    return this.client;
  }

  async restoreSession(): Promise<{ user: UserProfile; stats: StorageStats } | null> {
    if (!this.hasSavedSession()) return null;
    try {
      const client = await this.ensureClient(false);
      const authorized = await client.isUserAuthorized();
      if (!authorized) {
        localStorage.removeItem(LS_SESSION);
        return null;
      }
      const user = await this.finishLoginSetup(client);
      return { user, stats: this.getStats() };
    } catch {
      return null;
    }
  }

  // --- Phone Number Login ---
  async sendPhoneCode(rawPhone: string): Promise<{ phoneNumber: string; isCodeViaApp: boolean }> {
    const creds = this.getCredentials();
    if (!creds) throw new Error('Enter your Telegram API ID & API Hash first.');
    const phoneNumber = normalizePhone(rawPhone);
    if (!/^\+\d{7,15}$/.test(phoneNumber)) {
      throw new Error('Invalid phone number. Include country code (e.g. +14155550199).');
    }

    const client = await this.ensureClient(true);
    const sent = await client.sendCode({ apiId: creds.apiId, apiHash: creds.apiHash }, phoneNumber);
    this.pendingPhone = phoneNumber;
    this.pendingPhoneCodeHash = sent.phoneCodeHash;
    return { phoneNumber, isCodeViaApp: Boolean(sent.isCodeViaApp) };
  }

  async verifyPhoneCode(
    code: string,
  ): Promise<
    | { status: 'password_required'; passwordHint: string | null }
    | { status: 'authenticated'; user: UserProfile; stats: StorageStats }
  > {
    const client = this.client;
    if (!client) throw new Error('Login session expired. Start again.');
    try {
      await client.invoke(
        new Api.auth.SignIn({
          phoneNumber: this.pendingPhone,
          phoneCodeHash: this.pendingPhoneCodeHash,
          phoneCode: code.trim().replace(/\s+/g, ''),
        }),
      );
      const user = await this.finishLoginSetup(client);
      return { status: 'authenticated', user, stats: this.getStats() };
    } catch (err: unknown) {
      if ((err as { errorMessage?: string })?.errorMessage === 'SESSION_PASSWORD_NEEDED') {
        const pwInfo = await client.invoke(new Api.account.GetPassword());
        return { status: 'password_required', passwordHint: pwInfo.hint || null };
      }
      throw new Error(translateTelegramError(err));
    }
  }

  async verifyTwoFactorPassword(
    twoFactorPassword: string,
  ): Promise<{ user: UserProfile; stats: StorageStats }> {
    const client = this.client;
    if (!client) throw new Error('Two-step verification session expired. Start again.');
    try {
      const pwInfo = await client.invoke(new Api.account.GetPassword());
      const srpCheck = await telegramPassword.computeCheck(pwInfo, twoFactorPassword);
      await client.invoke(new Api.auth.CheckPassword({ password: srpCheck }));
      const user = await this.finishLoginSetup(client);
      return { user, stats: this.getStats() };
    } catch (err) {
      throw new Error(translateTelegramError(err));
    }
  }

  // --- QR Code Login (Mobile logged in -> scans QR shown on PC) ---
  async startQrLogin(): Promise<{ qrUrl: string; expiresAt: number }> {
    const creds = this.getCredentials();
    if (!creds) throw new Error('Enter your Telegram API ID & API Hash first.');
    const client = await this.ensureClient(true);
    const exported = await client.invoke(
      new Api.auth.ExportLoginToken({
        apiId: creds.apiId,
        apiHash: creds.apiHash,
        exceptIds: [],
      }),
    );
    if (!(exported instanceof Api.auth.LoginToken)) {
      throw new Error('Unexpected QR response from Telegram.');
    }
    return {
      qrUrl: `tg://login?token=${bytesToBase64Url(exported.token)}`,
      expiresAt: Number(exported.expires) * 1000,
    };
  }

  async pollQrLogin(): Promise<
    | { status: 'pending'; qrUrl: string; expiresAt: number }
    | { status: 'password_required'; passwordHint: string | null }
    | { status: 'authenticated'; user: UserProfile; stats: StorageStats }
  > {
    const creds = this.getCredentials();
    const client = this.client;
    if (!creds || !client) throw new Error('QR session expired.');

    try {
      let res = await client.invoke(
        new Api.auth.ExportLoginToken({
          apiId: creds.apiId,
          apiHash: creds.apiHash,
          exceptIds: [],
        }),
      );

      if (res instanceof Api.auth.LoginTokenMigrateTo) {
        await client._switchDC(res.dcId);
        res = await client.invoke(new Api.auth.ImportLoginToken({ token: res.token }));
      }

      if (res instanceof Api.auth.LoginTokenSuccess) {
        const user = await this.finishLoginSetup(client);
        return { status: 'authenticated', user, stats: this.getStats() };
      }

      if (res instanceof Api.auth.LoginToken) {
        return {
          status: 'pending',
          qrUrl: `tg://login?token=${bytesToBase64Url(res.token)}`,
          expiresAt: Number(res.expires) * 1000,
        };
      }

      throw new Error('Unexpected QR status from Telegram.');
    } catch (err: unknown) {
      if ((err as { errorMessage?: string })?.errorMessage === 'SESSION_PASSWORD_NEEDED') {
        const pwInfo = await client.invoke(new Api.account.GetPassword());
        return { status: 'password_required', passwordHint: pwInfo.hint || null };
      }
      throw new Error(translateTelegramError(err));
    }
  }

  // --- Logged-in PC -> Link Mobile (QR) ---
  getMobilePairQrUrl(): string {
    const creds = this.getCredentials();
    const user = this.userProfile;
    if (!creds || !user) throw new Error('Sign in first.');
    const params = new URLSearchParams({
      apiId: String(creds.apiId),
      apiHash: creds.apiHash,
      phone: user.phone,
    });
    return `telefiles://pair?${params.toString()}`;
  }

  async approveMobileQrToken(rawLink: string): Promise<void> {
    const client = this.client;
    if (!client) throw new Error('Not signed in.');
    const match = /token=([A-Za-z0-9_-]+)/.exec(rawLink.trim());
    if (!match || !match[1]) {
      throw new Error('Invalid tg://login link.');
    }
    const tokenBuf = base64UrlToBuffer(match[1]);
    await client.invoke(new Api.auth.AcceptLoginToken({ token: tokenBuf }));
  }

  watchTelegramLoginCode(onCode: (code: string) => void): () => void {
    const client = this.client;
    if (!client) return () => {};
    const handler = (event: NewMessageEvent) => {
      const msg = event.message;
      const senderId = msg.senderId?.toString() || msg.chatId?.toString() || '';
      if (senderId === '777000' && msg.message) {
        const match = /\b(\d{5})\b/.exec(msg.message);
        if (match && match[1]) {
          onCode(match[1]);
        }
      }
    };
    const builder = new NewMessage({});
    client.addEventHandler(handler, builder);
    return () => {
      try {
        client.removeEventHandler(handler, builder);
      } catch {
        // ignore
      }
    };
  }

  async logout(): Promise<void> {
    if (this.client) {
      try {
        await this.client.invoke(new Api.auth.LogOut());
      } catch {
        // ignore
      }
      await this.client.disconnect().catch(() => {});
      this.client = null;
    }
    localStorage.removeItem(LS_SESSION);
    this.clearCaches();
    this.channelPeer = null;
    this.channelIdStr = '';
    this.indexMessageId = null;
    this.userProfile = null;
    this.manifest = { version: 2, updatedAt: new Date().toISOString(), folders: [], files: [] };
  }

  private clearCaches() {
    for (const url of this.thumbCache.values()) URL.revokeObjectURL(url);
    for (const url of this.mediaCache.values()) URL.revokeObjectURL(url);
    this.thumbCache.clear();
    this.mediaCache.clear();
    this.thumbInflight.clear();
  }

  private async finishLoginSetup(client: TelegramClient): Promise<UserProfile> {
    const sessionStr = String(client.session.save() ?? '');
    if (sessionStr) {
      localStorage.setItem(LS_SESSION, sessionStr);
    }

    const me = await client.getMe();
    if (!(me instanceof Api.User)) {
      throw new Error('Unable to resolve Telegram account profile.');
    }

    await this.ensureStorageChannel(client);
    await this.loadCloudIndex(client);

    const isPremium = Boolean(me.premium);
    const phone = me.phone ? normalizePhone(me.phone) : this.pendingPhone || `tg:${me.id.toString()}`;
    const profile: UserProfile = {
      id: me.id.toString(),
      phone,
      firstName: me.firstName || 'Telegram User',
      lastName: me.lastName || null,
      username: me.username || null,
      telegramUserId: me.id.toString(),
      isPremium,
      maxFileSizeBytes: isPremium ? TELEGRAM_MAX_FILE_SIZE_PREMIUM : TELEGRAM_MAX_FILE_SIZE_STANDARD,
      storageChannelTitle: this.channelTitle,
      storageChannelId: this.channelIdStr,
    };
    this.userProfile = profile;
    return profile;
  }

  private async ensureStorageChannel(client: TelegramClient): Promise<Api.InputPeerChannel> {
    const dialogs = await client.getDialogs({ limit: 100 });
    for (const dialog of dialogs) {
      const entity = dialog.entity;
      if (
        entity instanceof Api.Channel &&
        entity.creator &&
        entity.broadcast &&
        entity.title === STORAGE_CHANNEL_TITLE &&
        entity.accessHash
      ) {
        this.channelIdStr = entity.id.toString();
        this.channelTitle = entity.title;
        this.channelPeer = new Api.InputPeerChannel({
          channelId: bigInt(entity.id.toString()),
          accessHash: bigInt(entity.accessHash.toString()),
        });
        return this.channelPeer;
      }
    }

    const updates = await client.invoke(
      new Api.channels.CreateChannel({
        title: STORAGE_CHANNEL_TITLE,
        about: 'Private cloud storage managed by Telefiles. Keep this channel to preserve your files and folders.',
        broadcast: true,
      }),
    );

    let created: Api.Channel | undefined;
    if ('chats' in updates && Array.isArray(updates.chats)) {
      created = updates.chats.find((c): c is Api.Channel => c instanceof Api.Channel);
    }
    if (!created || !created.accessHash) {
      throw new Error('Could not create private Telefiles Cloud channel.');
    }

    this.channelIdStr = created.id.toString();
    this.channelTitle = created.title || STORAGE_CHANNEL_TITLE;
    this.channelPeer = new Api.InputPeerChannel({
      channelId: bigInt(created.id.toString()),
      accessHash: bigInt(created.accessHash.toString()),
    });
    return this.channelPeer;
  }

  async refreshCloudIndex(): Promise<void> {
    if (!this.client) return;
    await this.loadCloudIndex(this.client);
  }

  private async loadCloudIndex(client: TelegramClient): Promise<void> {
    const peer = this.channelPeer;
    if (!peer) return;

    // 1. Check pinned messages first for telefiles-index.json
    let indexMsg: Api.Message | undefined;
    try {
      const pinned = await client.getMessages(peer, {
        filter: new Api.InputMessagesFilterPinned(),
        limit: 5,
      });
      indexMsg = pinned.find((m) => this.isIndexMessage(m));
    } catch {
      // fallback to recent history
    }

    if (!indexMsg) {
      const recent = await client.getMessages(peer, { limit: 40 });
      indexMsg = recent.find((m) => this.isIndexMessage(m));
    }

    if (indexMsg && indexMsg.media) {
      try {
        const downloaded = await client.downloadMedia(indexMsg, {});
        if (downloaded) {
          const text =
            typeof downloaded === 'string'
              ? downloaded
              : new TextDecoder().decode(downloaded instanceof Uint8Array ? downloaded : new Uint8Array(downloaded));
          const parsed = JSON.parse(text) as Partial<CloudIndexManifest>;
          this.indexMessageId = indexMsg.id;
          this.manifest = {
            version: 2,
            updatedAt: parsed.updatedAt || new Date().toISOString(),
            folders: Array.isArray(parsed.folders) ? parsed.folders : [],
            files: Array.isArray(parsed.files) ? parsed.files : [],
          };
          return;
        }
      } catch {
        // corrupt or unreadable index — initialize clean
      }
    }

    this.indexMessageId = null;
    this.manifest = { version: 2, updatedAt: new Date().toISOString(), folders: [], files: [] };
  }

  private isIndexMessage(msg: Api.Message): boolean {
    if (msg.message?.includes(INDEX_CAPTION)) return true;
    if (msg.media instanceof Api.MessageMediaDocument && msg.media.document instanceof Api.Document) {
      const attr = msg.media.document.attributes.find(
        (a): a is Api.DocumentAttributeFilename => a instanceof Api.DocumentAttributeFilename,
      );
      if (attr?.fileName === INDEX_FILENAME) return true;
    }
    return false;
  }

  private async saveCloudIndex(): Promise<void> {
    const client = this.client;
    const peer = this.channelPeer;
    if (!client || !peer) return;

    this.manifest.updatedAt = new Date().toISOString();
    const jsonBytes = new TextEncoder().encode(JSON.stringify(this.manifest));
    const indexFile = new File([jsonBytes], INDEX_FILENAME, { type: 'application/json' });
    const oldIndexMsgId = this.indexMessageId;

    const sent = await client.sendFile(peer, {
      file: indexFile,
      caption: INDEX_CAPTION,
      forceDocument: true,
    });

    this.indexMessageId = sent.id;

    try {
      await client.invoke(
        new Api.messages.UpdatePinnedMessage({
          peer,
          id: sent.id,
          silent: true,
        }),
      );
    } catch {
      // non-fatal
    }

    if (oldIndexMsgId && oldIndexMsgId !== sent.id) {
      try {
        await client.deleteMessages(peer, [oldIndexMsgId], { revoke: true });
      } catch {
        // non-fatal
      }
    }
  }

  // --- Folder & File Queries (Derived from synced Telegram Cloud Index) ---
  getStats(): StorageStats {
    let totalBytes = 0;
    let imageCount = 0;
    let videoCount = 0;
    for (const f of this.manifest.files) {
      totalBytes += f.size;
      if (f.mediaKind === 'image') imageCount += 1;
      if (f.mediaKind === 'video') videoCount += 1;
    }
    return {
      totalFiles: this.manifest.files.length,
      totalFolders: this.manifest.folders.length,
      totalBytes,
      imageCount,
      videoCount,
    };
  }

  private getDescendantFolderIds(rootId: string): Set<string> {
    const set = new Set<string>([rootId]);
    let added = true;
    while (added) {
      added = false;
      for (const f of this.manifest.folders) {
        if (f.parentId && set.has(f.parentId) && !set.has(f.id)) {
          set.add(f.id);
          added = true;
        }
      }
    }
    return set;
  }

  private enrichFolder(rec: StoredFolderRecord): FolderItem {
    const subIds = this.getDescendantFolderIds(rec.id);
    let fileCount = 0;
    let mediaCount = 0;
    let totalBytes = 0;
    for (const f of this.manifest.files) {
      if (f.folderId && subIds.has(f.folderId)) {
        fileCount += 1;
        totalBytes += f.size;
        if (f.mediaKind === 'image' || f.mediaKind === 'video') mediaCount += 1;
      }
    }
    const subfolderCount = this.manifest.folders.filter((f) => f.parentId === rec.id).length;
    return { ...rec, fileCount, subfolderCount, mediaCount, totalBytes };
  }

  private toFileItem(rec: StoredFileRecord): FileItem {
    return { ...rec, hasThumbnail: rec.mediaKind === 'image' };
  }

  getAllFolders(): FolderItem[] {
    return [...this.manifest.folders]
      .sort((a, b) => a.name.localeCompare(b.name, undefined, { sensitivity: 'base' }))
      .map((f) => this.enrichFolder(f));
  }

  getBreadcrumbs(folderId: string | null): BreadcrumbItem[] {
    const trail: BreadcrumbItem[] = [];
    let cursor = folderId;
    const seen = new Set<string>();
    while (cursor && !seen.has(cursor)) {
      seen.add(cursor);
      const found = this.manifest.folders.find((f) => f.id === cursor);
      if (!found) break;
      trail.unshift({ id: found.id, name: found.name });
      cursor = found.parentId;
    }
    trail.unshift({ id: null, name: 'My Drive' });
    return trail;
  }

  getFolderContents(folderId: string | null, search = ''): {
    breadcrumbs: BreadcrumbItem[];
    folders: FolderItem[];
    files: FileItem[];
    stats: StorageStats;
  } {
    const q = search.trim().toLowerCase();
    const folders = (
      q
        ? this.manifest.folders.filter((f) => f.name.toLowerCase().includes(q))
        : this.manifest.folders.filter((f) => f.parentId === folderId)
    )
      .sort((a, b) => a.name.localeCompare(b.name, undefined, { sensitivity: 'base' }))
      .map((f) => this.enrichFolder(f));

    const files = (
      q
        ? this.manifest.files.filter((f) => f.name.toLowerCase().includes(q))
        : this.manifest.files.filter((f) => f.folderId === folderId)
    )
      .sort((a, b) => b.createdAt.localeCompare(a.createdAt))
      .map((f) => this.toFileItem(f));

    return {
      breadcrumbs: this.getBreadcrumbs(folderId),
      folders,
      files,
      stats: this.getStats(),
    };
  }

  getGallery(folderId: string | null): {
    breadcrumbs: BreadcrumbItem[];
    subfolders: GalleryFolderSummary[];
    media: FileItem[];
    allFolders: FolderItem[];
  } {
    const childFolders = this.manifest.folders
      .filter((f) => f.parentId === folderId)
      .sort((a, b) => a.name.localeCompare(b.name, undefined, { sensitivity: 'base' }));

    const subfolders: GalleryFolderSummary[] = childFolders.map((folder) => {
      const subIds = this.getDescendantFolderIds(folder.id);
      const previewFiles = this.manifest.files
        .filter((f) => f.folderId && subIds.has(f.folderId) && (f.mediaKind === 'image' || f.mediaKind === 'video'))
        .sort((a, b) => b.createdAt.localeCompare(a.createdAt))
        .slice(0, 4)
        .map((f) => this.toFileItem(f));
      return { ...this.enrichFolder(folder), previewFiles };
    });

    const media = this.manifest.files
      .filter((f) => f.folderId === folderId && (f.mediaKind === 'image' || f.mediaKind === 'video'))
      .sort((a, b) => b.createdAt.localeCompare(a.createdAt))
      .map((f) => this.toFileItem(f));

    return {
      breadcrumbs: this.getBreadcrumbs(folderId),
      subfolders,
      media,
      allFolders: this.getAllFolders(),
    };
  }

  // --- Mutations ---
  async createFolder(name: string, parentId: string | null, persist = true): Promise<FolderItem> {
    const trimmed = name.trim();
    if (!trimmed) throw new Error('Folder name cannot be empty.');
    const existing = this.manifest.folders.find(
      (f) => f.parentId === parentId && f.name.toLowerCase() === trimmed.toLowerCase(),
    );
    if (existing) {
      throw new Error(`A folder named "${trimmed}" already exists here.`);
    }
    const now = new Date().toISOString();
    const rec: StoredFolderRecord = {
      id: crypto.randomUUID(),
      name: trimmed,
      parentId,
      createdAt: now,
      updatedAt: now,
    };
    this.manifest.folders.push(rec);
    if (persist) await this.saveCloudIndex();
    return this.enrichFolder(rec);
  }

  ensureFolderPathInMemory(baseFolderId: string | null, segments: string[]): string | null {
    let parentId = baseFolderId;
    const now = new Date().toISOString();
    for (const seg of segments) {
      const trimmed = seg.trim();
      if (!trimmed) continue;
      const existing = this.manifest.folders.find(
        (f) => f.parentId === parentId && f.name.toLowerCase() === trimmed.toLowerCase(),
      );
      if (existing) {
        parentId = existing.id;
      } else {
        const rec: StoredFolderRecord = {
          id: crypto.randomUUID(),
          name: trimmed,
          parentId,
          createdAt: now,
          updatedAt: now,
        };
        this.manifest.folders.push(rec);
        parentId = rec.id;
      }
    }
    return parentId;
  }

  async renameFolder(folderId: string, newName: string): Promise<void> {
    const trimmed = newName.trim();
    if (!trimmed) throw new Error('Folder name cannot be empty.');
    const target = this.manifest.folders.find((f) => f.id === folderId);
    if (!target) throw new Error('Folder not found.');
    const dup = this.manifest.folders.find(
      (f) => f.id !== folderId && f.parentId === target.parentId && f.name.toLowerCase() === trimmed.toLowerCase(),
    );
    if (dup) throw new Error(`A folder named "${trimmed}" already exists here.`);
    target.name = trimmed;
    target.updatedAt = new Date().toISOString();
    await this.saveCloudIndex();
  }

  async moveFolder(folderId: string, targetParentId: string | null): Promise<void> {
    const target = this.manifest.folders.find((f) => f.id === folderId);
    if (!target) throw new Error('Folder not found.');
    if (targetParentId === folderId) throw new Error('Cannot move a folder into itself.');
    if (targetParentId && this.getDescendantFolderIds(folderId).has(targetParentId)) {
      throw new Error('Cannot move a folder inside one of its subfolders.');
    }
    target.parentId = targetParentId;
    target.updatedAt = new Date().toISOString();
    await this.saveCloudIndex();
  }

  async deleteFolder(folderId: string): Promise<void> {
    const subIds = this.getDescendantFolderIds(folderId);
    const filesToDelete = this.manifest.files.filter((f) => f.folderId && subIds.has(f.folderId));
    const msgIds = filesToDelete.map((f) => f.telegramMessageId);

    if (this.client && this.channelPeer && msgIds.length > 0) {
      try {
        await this.client.deleteMessages(this.channelPeer, msgIds, { revoke: true });
      } catch {
        // best effort
      }
    }

    this.manifest.folders = this.manifest.folders.filter((f) => !subIds.has(f.id));
    this.manifest.files = this.manifest.files.filter((f) => !(f.folderId && subIds.has(f.folderId)));
    await this.saveCloudIndex();
  }

  async renameFile(fileId: string, newName: string): Promise<void> {
    const trimmed = newName.trim();
    if (!trimmed) throw new Error('File name cannot be empty.');
    const target = this.manifest.files.find((f) => f.id === fileId);
    if (!target) throw new Error('File not found.');
    target.name = trimmed;
    target.updatedAt = new Date().toISOString();
    await this.saveCloudIndex();
  }

  async moveFile(fileId: string, targetFolderId: string | null): Promise<void> {
    const target = this.manifest.files.find((f) => f.id === fileId);
    if (!target) throw new Error('File not found.');
    target.folderId = targetFolderId;
    target.updatedAt = new Date().toISOString();
    await this.saveCloudIndex();
  }

  async deleteFile(fileId: string): Promise<void> {
    const target = this.manifest.files.find((f) => f.id === fileId);
    if (!target) return;
    if (this.client && this.channelPeer) {
      try {
        await this.client.deleteMessages(this.channelPeer, [target.telegramMessageId], { revoke: true });
      } catch {
        // best effort
      }
    }
    this.manifest.files = this.manifest.files.filter((f) => f.id !== fileId);
    await this.saveCloudIndex();
  }

  async uploadFile(
    file: File,
    folderId: string | null,
    onProgress?: (percent: number) => void,
    saveIndexImmediately = true,
  ): Promise<FileItem> {
    const client = this.client;
    const peer = this.channelPeer;
    const user = this.userProfile;
    if (!client || !peer || !user) throw new Error('Sign in with Telegram first.');

    if (file.size > user.maxFileSizeBytes) {
      const limitLabel = user.isPremium ? '4 GB' : '2 GB';
      const upgradeHint = user.isPremium ? '' : ' (Telegram Premium supports up to 4 GB)';
      throw new Error(`"${file.name}" exceeds Telegram's ${limitLabel} per-file limit${upgradeHint}.`);
    }

    const mimeType = file.type || 'application/octet-stream';
    const mediaKind = classifyMediaKind(mimeType, file.name);
    let width: number | null = null;
    let height: number | null = null;
    let thumbFile: File | undefined;

    if (mediaKind === 'image') {
      const res = await createImageThumbnailAndDims(file);
      width = res.width;
      height = res.height;
      if (res.thumbBlob) {
        thumbFile = new File([res.thumbBlob], 'thumb.jpg', { type: 'image/jpeg' });
      }
    }

    const folderLabel = this.getBreadcrumbs(folderId)
      .map((b) => b.name)
      .join(' / ');

    const sent = await client.sendFile(peer, {
      file,
      caption: `Folder: ${folderLabel}\nFile: ${file.name}`,
      forceDocument: true,
      thumb: thumbFile,
      workers: 4,
      progressCallback: (progress) => {
        onProgress?.(Math.min(99, Math.round(progress * 100)));
      },
    });

    if (thumbFile) {
      this.thumbCache.set(sent.id, URL.createObjectURL(thumbFile));
    }

    const now = new Date().toISOString();
    const rec: StoredFileRecord = {
      id: crypto.randomUUID(),
      folderId,
      name: file.name,
      mimeType,
      size: file.size,
      mediaKind,
      width,
      height,
      telegramMessageId: sent.id,
      createdAt: now,
      updatedAt: now,
    };
    this.manifest.files.unshift(rec);
    if (saveIndexImmediately) {
      await this.saveCloudIndex();
    }
    onProgress?.(100);
    return this.toFileItem(rec);
  }

  async flushIndex(): Promise<void> {
    await this.saveCloudIndex();
  }

  // --- Media Loading & Direct Telegram Downloads ---
  async getThumbnailObjectUrl(file: FileItem): Promise<string | null> {
    const cached = this.thumbCache.get(file.telegramMessageId);
    if (cached) return cached;

    const inflight = this.thumbInflight.get(file.telegramMessageId);
    if (inflight) return inflight;

    const promise = (async () => {
      const client = this.client;
      const peer = this.channelPeer;
      if (!client || !peer) return null;
      try {
        const msgs = await client.getMessages(peer, { ids: [file.telegramMessageId] });
        const msg = msgs[0];
        if (!msg || !msg.media) return null;

        let raw: Buffer | string | undefined;
        try {
          raw = await client.downloadMedia(msg, { thumb: 0 });
        } catch {
          raw = undefined;
        }
        if (!raw && file.size <= 8 * 1024 * 1024) {
          raw = await client.downloadMedia(msg, {});
        }
        if (!raw || typeof raw === 'string') return null;

        const bytes = raw instanceof Uint8Array ? new Uint8Array(raw) : new Uint8Array(Buffer.from(raw));
        const blob = new Blob([bytes], { type: file.mimeType.startsWith('image/') ? file.mimeType : 'image/jpeg' });
        const url = URL.createObjectURL(blob);
        this.thumbCache.set(file.telegramMessageId, url);
        return url;
      } catch {
        return null;
      } finally {
        this.thumbInflight.delete(file.telegramMessageId);
      }
    })();

    this.thumbInflight.set(file.telegramMessageId, promise);
    return promise;
  }

  async getFullMediaObjectUrl(file: FileItem, onProgress?: (pct: number) => void): Promise<string> {
    const cached = this.mediaCache.get(file.telegramMessageId);
    if (cached) return cached;

    const blob = await this.downloadFileBlob(file, onProgress);
    const url = URL.createObjectURL(blob);
    this.mediaCache.set(file.telegramMessageId, url);
    return url;
  }

  async downloadFileBlob(file: FileItem, onProgress?: (pct: number) => void): Promise<Blob> {
    const client = this.client;
    const peer = this.channelPeer;
    if (!client || !peer) throw new Error('Not signed in.');

    const msgs = await client.getMessages(peer, { ids: [file.telegramMessageId] });
    const msg = msgs[0];
    if (!msg || !msg.media) throw new Error('File message not found in your Telefiles Cloud channel.');

    const raw = await client.downloadMedia(msg, {
      progressCallback: (received, total) => {
        const r = Number(received.toString());
        const t = Number(total.toString()) || file.size;
        if (t > 0) onProgress?.(Math.min(100, Math.round((r / t) * 100)));
      },
    });
    if (!raw || typeof raw === 'string') {
      throw new Error('Could not download file bytes from Telegram.');
    }
    const bytes = raw instanceof Uint8Array ? new Uint8Array(raw) : new Uint8Array(Buffer.from(raw));
    return new Blob([bytes], { type: file.mimeType || 'application/octet-stream' });
  }

  async triggerBrowserDownload(file: FileItem, onProgress?: (pct: number) => void): Promise<void> {
    const url = await this.getFullMediaObjectUrl(file, onProgress);
    const a = document.createElement('a');
    a.href = url;
    a.download = file.name;
    document.body.appendChild(a);
    a.click();
    a.remove();
  }

  // --- Serverless Sharing (Forward to any Telegram Chat / Native Web Share / Link) ---
  getTelegramMessageLink(messageId: number): string {
    return `https://t.me/c/${this.channelIdStr}/${messageId}`;
  }

  async listTelegramChats(): Promise<TelegramChatTarget[]> {
    const client = this.client;
    if (!client) return [];
    const dialogs = await client.getDialogs({ limit: 40 });
    const targets: TelegramChatTarget[] = [];
    for (const d of dialogs) {
      if (!d.id) continue;
      const idStr = d.id.toString();
      if (idStr === `-100${this.channelIdStr}` || idStr === this.channelIdStr) continue;
      const isMe = this.userProfile && idStr === this.userProfile.telegramUserId;
      targets.push({
        id: idStr,
        title: isMe ? 'Saved Messages' : d.title || d.name || 'Telegram Chat',
        subtitle: isMe ? 'Your Telegram Saved Messages' : d.isChannel ? 'Channel' : d.isGroup ? 'Group' : 'Direct chat',
        isSavedMessages: Boolean(isMe),
      });
    }
    return targets;
  }

  async forwardFilesToChat(targetChatId: string, messageIds: number[]): Promise<void> {
    const client = this.client;
    const peer = this.channelPeer;
    if (!client || !peer || messageIds.length === 0) return;
    await client.forwardMessages(targetChatId, {
      fromPeer: peer,
      messages: messageIds,
      dropAuthor: true,
    });
  }

  getFilesInFolderSubtree(folderId: string): FileItem[] {
    const subIds = this.getDescendantFolderIds(folderId);
    return this.manifest.files
      .filter((f) => f.folderId && subIds.has(f.folderId))
      .map((f) => this.toFileItem(f));
  }
}

export const telegramDrive = new DirectTelegramDrive();
