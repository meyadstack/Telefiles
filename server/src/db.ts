import crypto from 'node:crypto';
import { DatabaseSync } from 'node:sqlite';
import { DB_PATH } from './config.js';
import {
  TELEGRAM_MAX_FILE_SIZE_PREMIUM,
  TELEGRAM_MAX_FILE_SIZE_STANDARD,
  type BreadcrumbItem,
  type FileItem,
  type FolderItem,
  type GalleryFolderSummary,
  type MediaKind,
  type ShareLinkItem,
  type ShareTargetType,
  type StorageMode,
  type StorageStats,
  type UserProfile,
} from '../../shared/types.js';

export interface DbUserRow {
  id: string;
  phone: string;
  telegram_user_id: string;
  first_name: string;
  last_name: string | null;
  username: string | null;
  is_premium: number;
  storage_mode: StorageMode;
  encrypted_session: string | null;
  storage_channel_id: string | null;
  storage_channel_access_hash: string | null;
  storage_channel_title: string | null;
  created_at: string;
  updated_at: string;
}

export interface DbFolderRow {
  id: string;
  user_id: string;
  parent_id: string | null;
  name: string;
  created_at: string;
  updated_at: string;
}

export interface DbFileRow {
  id: string;
  user_id: string;
  folder_id: string | null;
  name: string;
  mime_type: string;
  size: number;
  media_kind: MediaKind;
  width: number | null;
  height: number | null;
  has_thumbnail: number;
  storage_mode: StorageMode;
  telegram_channel_id: string | null;
  telegram_message_id: number | null;
  sandbox_blob_path: string | null;
  created_at: string;
  updated_at: string;
}

export interface DbShareRow {
  id: string;
  token: string;
  user_id: string;
  target_type: ShareTargetType;
  target_id: string;
  expires_at: string | null;
  download_count: number;
  created_at: string;
}

export const db = new DatabaseSync(DB_PATH);

db.exec(`
  PRAGMA journal_mode = WAL;
  PRAGMA foreign_keys = ON;
  PRAGMA busy_timeout = 5000;

  CREATE TABLE IF NOT EXISTS users (
    id TEXT PRIMARY KEY,
    phone TEXT NOT NULL,
    telegram_user_id TEXT NOT NULL,
    first_name TEXT NOT NULL,
    last_name TEXT,
    username TEXT,
    is_premium INTEGER NOT NULL DEFAULT 0,
    storage_mode TEXT NOT NULL DEFAULT 'telegram',
    encrypted_session TEXT,
    storage_channel_id TEXT,
    storage_channel_access_hash TEXT,
    storage_channel_title TEXT,
    created_at TEXT NOT NULL,
    updated_at TEXT NOT NULL,
    UNIQUE(telegram_user_id, storage_mode)
  );

  CREATE TABLE IF NOT EXISTS auth_sessions (
    token_hash TEXT PRIMARY KEY,
    user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    expires_at TEXT NOT NULL,
    created_at TEXT NOT NULL
  );

  CREATE TABLE IF NOT EXISTS folders (
    id TEXT PRIMARY KEY,
    user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    parent_id TEXT REFERENCES folders(id) ON DELETE CASCADE,
    name TEXT NOT NULL,
    created_at TEXT NOT NULL,
    updated_at TEXT NOT NULL
  );

  CREATE TABLE IF NOT EXISTS files (
    id TEXT PRIMARY KEY,
    user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    folder_id TEXT REFERENCES folders(id) ON DELETE CASCADE,
    name TEXT NOT NULL,
    mime_type TEXT NOT NULL,
    size INTEGER NOT NULL,
    media_kind TEXT NOT NULL,
    width INTEGER,
    height INTEGER,
    has_thumbnail INTEGER NOT NULL DEFAULT 0,
    storage_mode TEXT NOT NULL DEFAULT 'telegram',
    telegram_channel_id TEXT,
    telegram_message_id INTEGER,
    sandbox_blob_path TEXT,
    created_at TEXT NOT NULL,
    updated_at TEXT NOT NULL
  );

  CREATE TABLE IF NOT EXISTS shares (
    id TEXT PRIMARY KEY,
    token TEXT NOT NULL UNIQUE,
    user_id TEXT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    target_type TEXT NOT NULL,
    target_id TEXT NOT NULL,
    expires_at TEXT,
    download_count INTEGER NOT NULL DEFAULT 0,
    created_at TEXT NOT NULL
  );

  CREATE INDEX IF NOT EXISTS idx_auth_sessions_user ON auth_sessions(user_id);
  CREATE INDEX IF NOT EXISTS idx_folders_user_parent ON folders(user_id, parent_id);
  CREATE INDEX IF NOT EXISTS idx_files_user_folder ON files(user_id, folder_id);
  CREATE INDEX IF NOT EXISTS idx_files_user_media ON files(user_id, media_kind, folder_id);
  CREATE INDEX IF NOT EXISTS idx_shares_token ON shares(token);
  CREATE INDEX IF NOT EXISTS idx_shares_user_target ON shares(user_id, target_type, target_id);
`);

// Safe migration for existing SQLite databases created before is_premium was added
try {
  const cols = db.prepare('PRAGMA table_info(users)').all() as unknown as { name: string }[];
  if (!cols.some((c) => c.name === 'is_premium')) {
    db.exec('ALTER TABLE users ADD COLUMN is_premium INTEGER NOT NULL DEFAULT 0');
  }
} catch {
  // ignore
}

export function getUserMaxFileSize(user: DbUserRow): number {
  return user.is_premium ? TELEGRAM_MAX_FILE_SIZE_PREMIUM : TELEGRAM_MAX_FILE_SIZE_STANDARD;
}

export function toUserProfile(row: DbUserRow): UserProfile {
  const isPremium = Boolean(row.is_premium);
  return {
    id: row.id,
    phone: row.phone,
    firstName: row.first_name,
    lastName: row.last_name,
    username: row.username,
    telegramUserId: row.telegram_user_id,
    isPremium,
    maxFileSizeBytes: isPremium ? TELEGRAM_MAX_FILE_SIZE_PREMIUM : TELEGRAM_MAX_FILE_SIZE_STANDARD,
    storageMode: row.storage_mode,
    storageChannelTitle: row.storage_channel_title,
    storageChannelId: row.storage_channel_id,
    createdAt: row.created_at,
  };
}

export function toFileItem(row: DbFileRow): FileItem {
  return {
    id: row.id,
    folderId: row.folder_id,
    name: row.name,
    mimeType: row.mime_type,
    size: Number(row.size),
    mediaKind: row.media_kind,
    width: row.width !== null ? Number(row.width) : null,
    height: row.height !== null ? Number(row.height) : null,
    hasThumbnail: Boolean(row.has_thumbnail),
    storageMode: row.storage_mode,
    telegramMessageId: row.telegram_message_id !== null ? Number(row.telegram_message_id) : null,
    createdAt: row.created_at,
    updatedAt: row.updated_at,
  };
}

export function upsertUser(input: {
  phone: string;
  telegramUserId: string;
  firstName: string;
  lastName: string | null;
  username: string | null;
  isPremium?: boolean;
  storageMode: StorageMode;
  encryptedSession: string | null;
  storageChannelId?: string | null;
  storageChannelAccessHash?: string | null;
  storageChannelTitle?: string | null;
}): DbUserRow {
  const now = new Date().toISOString();
  const isPremiumInt = input.isPremium ? 1 : 0;
  const existing = db
    .prepare('SELECT * FROM users WHERE telegram_user_id = ? AND storage_mode = ?')
    .get(input.telegramUserId, input.storageMode) as DbUserRow | undefined;

  if (existing) {
    db.prepare(
      `UPDATE users
       SET phone = ?,
           first_name = ?,
           last_name = ?,
           username = ?,
           is_premium = ?,
           encrypted_session = COALESCE(?, encrypted_session),
           storage_channel_id = COALESCE(?, storage_channel_id),
           storage_channel_access_hash = COALESCE(?, storage_channel_access_hash),
           storage_channel_title = COALESCE(?, storage_channel_title),
           updated_at = ?
       WHERE id = ?`,
    ).run(
      input.phone,
      input.firstName,
      input.lastName,
      input.username,
      isPremiumInt,
      input.encryptedSession,
      input.storageChannelId ?? null,
      input.storageChannelAccessHash ?? null,
      input.storageChannelTitle ?? null,
      now,
      existing.id,
    );
    return db.prepare('SELECT * FROM users WHERE id = ?').get(existing.id) as unknown as DbUserRow;
  }

  const id = crypto.randomUUID();
  db.prepare(
    `INSERT INTO users (
      id, phone, telegram_user_id, first_name, last_name, username, is_premium, storage_mode,
      encrypted_session, storage_channel_id, storage_channel_access_hash, storage_channel_title,
      created_at, updated_at
    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
  ).run(
    id,
    input.phone,
    input.telegramUserId,
    input.firstName,
    input.lastName,
    input.username,
    isPremiumInt,
    input.storageMode,
    input.encryptedSession,
    input.storageChannelId ?? null,
    input.storageChannelAccessHash ?? null,
    input.storageChannelTitle ?? null,
    now,
    now,
  );
  return db.prepare('SELECT * FROM users WHERE id = ?').get(id) as unknown as DbUserRow;
}

export function updateUserStorageChannel(
  userId: string,
  channelId: string,
  accessHash: string,
  title: string,
): void {
  db.prepare(
    `UPDATE users
     SET storage_channel_id = ?, storage_channel_access_hash = ?, storage_channel_title = ?, updated_at = ?
     WHERE id = ?`,
  ).run(channelId, accessHash, title, new Date().toISOString(), userId);
}

export function getUserById(userId: string): DbUserRow | undefined {
  return db.prepare('SELECT * FROM users WHERE id = ?').get(userId) as unknown as DbUserRow | undefined;
}

export function createAuthSession(tokenHash: string, userId: string, ttlDays = 30): void {
  const now = new Date();
  const expiresAt = new Date(now.getTime() + ttlDays * 24 * 60 * 60 * 1000).toISOString();
  db.prepare(
    'INSERT INTO auth_sessions (token_hash, user_id, expires_at, created_at) VALUES (?, ?, ?, ?)',
  ).run(tokenHash, userId, expiresAt, now.toISOString());
}

export function getUserBySessionHash(tokenHash: string): DbUserRow | undefined {
  const now = new Date().toISOString();
  const row = db
    .prepare(
      `SELECT u.* FROM auth_sessions s
       JOIN users u ON u.id = s.user_id
       WHERE s.token_hash = ? AND s.expires_at > ?`,
    )
    .get(tokenHash, now) as unknown as DbUserRow | undefined;
  return row;
}

export function deleteAuthSession(tokenHash: string): void {
  db.prepare('DELETE FROM auth_sessions WHERE token_hash = ?').run(tokenHash);
}

export function getFolderById(userId: string, folderId: string): DbFolderRow | undefined {
  return db
    .prepare('SELECT * FROM folders WHERE id = ? AND user_id = ?')
    .get(folderId, userId) as unknown as DbFolderRow | undefined;
}

export function buildBreadcrumbs(userId: string, folderId: string | null): BreadcrumbItem[] {
  const trail: BreadcrumbItem[] = [];
  let currentId = folderId;
  const visited = new Set<string>();
  while (currentId) {
    if (visited.has(currentId)) break;
    visited.add(currentId);
    const folder = getFolderById(userId, currentId);
    if (!folder) break;
    trail.unshift({ id: folder.id, name: folder.name });
    currentId = folder.parent_id;
  }
  trail.unshift({ id: null, name: 'My Drive' });
  return trail;
}

export function getDescendantFolderIds(userId: string, rootFolderId: string): string[] {
  const rows = db
    .prepare(
      `WITH RECURSIVE sub(id) AS (
         SELECT id FROM folders WHERE id = ? AND user_id = ?
         UNION ALL
         SELECT f.id FROM folders f JOIN sub s ON f.parent_id = s.id WHERE f.user_id = ?
       )
       SELECT id FROM sub`,
    )
    .all(rootFolderId, userId, userId) as unknown as { id: string }[];
  return rows.map((r) => r.id);
}

export function enrichFolder(userId: string, row: DbFolderRow): FolderItem {
  const descendantIds = getDescendantFolderIds(userId, row.id);
  const placeholders = descendantIds.map(() => '?').join(',');

  const fileAgg = db
    .prepare(
      `SELECT
         COUNT(*) as file_count,
         COALESCE(SUM(size), 0) as total_bytes,
         SUM(CASE WHEN media_kind IN ('image', 'video') THEN 1 ELSE 0 END) as media_count
       FROM files
       WHERE user_id = ? AND folder_id IN (${placeholders})`,
    )
    .get(userId, ...descendantIds) as unknown as {
    file_count: number;
    total_bytes: number;
    media_count: number | null;
  };

  const subfolderAgg = db
    .prepare('SELECT COUNT(*) as cnt FROM folders WHERE user_id = ? AND parent_id = ?')
    .get(userId, row.id) as unknown as { cnt: number };

  return {
    id: row.id,
    name: row.name,
    parentId: row.parent_id,
    createdAt: row.created_at,
    updatedAt: row.updated_at,
    fileCount: Number(fileAgg.file_count || 0),
    subfolderCount: Number(subfolderAgg.cnt || 0),
    mediaCount: Number(fileAgg.media_count || 0),
    totalBytes: Number(fileAgg.total_bytes || 0),
  };
}

export function listFoldersInParent(userId: string, parentId: string | null): FolderItem[] {
  const rows = (
    parentId === null
      ? db
          .prepare('SELECT * FROM folders WHERE user_id = ? AND parent_id IS NULL ORDER BY LOWER(name) ASC')
          .all(userId)
      : db
          .prepare('SELECT * FROM folders WHERE user_id = ? AND parent_id = ? ORDER BY LOWER(name) ASC')
          .all(userId, parentId)
  ) as unknown as DbFolderRow[];
  return rows.map((r) => enrichFolder(userId, r));
}

export function listAllFolders(userId: string): FolderItem[] {
  const rows = db
    .prepare('SELECT * FROM folders WHERE user_id = ? ORDER BY LOWER(name) ASC')
    .all(userId) as unknown as DbFolderRow[];
  return rows.map((r) => enrichFolder(userId, r));
}

export function createFolder(userId: string, name: string, parentId: string | null): FolderItem {
  const trimmed = name.trim();
  if (!trimmed) throw new Error('Folder name cannot be empty.');
  if (parentId !== null) {
    const parent = getFolderById(userId, parentId);
    if (!parent) throw new Error('Parent folder not found.');
  }

  const dup =
    parentId === null
      ? db
          .prepare('SELECT id FROM folders WHERE user_id = ? AND parent_id IS NULL AND LOWER(name) = LOWER(?)')
          .get(userId, trimmed)
      : db
          .prepare('SELECT id FROM folders WHERE user_id = ? AND parent_id = ? AND LOWER(name) = LOWER(?)')
          .get(userId, parentId, trimmed);
  if (dup) {
    throw new Error(`A folder named "${trimmed}" already exists here.`);
  }

  const now = new Date().toISOString();
  const id = crypto.randomUUID();
  db.prepare(
    'INSERT INTO folders (id, user_id, parent_id, name, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?)',
  ).run(id, userId, parentId, trimmed, now, now);

  const created = getFolderById(userId, id)!;
  return enrichFolder(userId, created);
}

export function renameFolder(userId: string, folderId: string, newName: string): FolderItem {
  const folder = getFolderById(userId, folderId);
  if (!folder) throw new Error('Folder not found.');
  const trimmed = newName.trim();
  if (!trimmed) throw new Error('Folder name cannot be empty.');

  const dup =
    folder.parent_id === null
      ? db
          .prepare(
            'SELECT id FROM folders WHERE user_id = ? AND parent_id IS NULL AND LOWER(name) = LOWER(?) AND id != ?',
          )
          .get(userId, trimmed, folderId)
      : db
          .prepare(
            'SELECT id FROM folders WHERE user_id = ? AND parent_id = ? AND LOWER(name) = LOWER(?) AND id != ?',
          )
          .get(userId, folder.parent_id, trimmed, folderId);
  if (dup) {
    throw new Error(`A folder named "${trimmed}" already exists here.`);
  }

  db.prepare('UPDATE folders SET name = ?, updated_at = ? WHERE id = ? AND user_id = ?').run(
    trimmed,
    new Date().toISOString(),
    folderId,
    userId,
  );
  return enrichFolder(userId, getFolderById(userId, folderId)!);
}

export function moveFolder(userId: string, folderId: string, targetParentId: string | null): FolderItem {
  const folder = getFolderById(userId, folderId);
  if (!folder) throw new Error('Folder not found.');
  if (targetParentId === folderId) {
    throw new Error('Cannot move a folder into itself.');
  }
  if (targetParentId !== null) {
    const target = getFolderById(userId, targetParentId);
    if (!target) throw new Error('Destination folder not found.');
    const descendants = getDescendantFolderIds(userId, folderId);
    if (descendants.includes(targetParentId)) {
      throw new Error('Cannot move a folder inside one of its subfolders.');
    }
  }

  db.prepare('UPDATE folders SET parent_id = ?, updated_at = ? WHERE id = ? AND user_id = ?').run(
    targetParentId,
    new Date().toISOString(),
    folderId,
    userId,
  );
  return enrichFolder(userId, getFolderById(userId, folderId)!);
}

export function getFilesInSubtree(userId: string, folderId: string): DbFileRow[] {
  const descendantIds = getDescendantFolderIds(userId, folderId);
  if (descendantIds.length === 0) return [];
  const placeholders = descendantIds.map(() => '?').join(',');
  return db
    .prepare(`SELECT * FROM files WHERE user_id = ? AND folder_id IN (${placeholders})`)
    .all(userId, ...descendantIds) as unknown as DbFileRow[];
}

export function deleteFolderRecord(userId: string, folderId: string): void {
  db.prepare('DELETE FROM folders WHERE id = ? AND user_id = ?').run(folderId, userId);
}

export function insertFile(input: {
  id: string;
  userId: string;
  folderId: string | null;
  name: string;
  mimeType: string;
  size: number;
  mediaKind: MediaKind;
  width: number | null;
  height: number | null;
  hasThumbnail: boolean;
  storageMode: StorageMode;
  telegramChannelId: string | null;
  telegramMessageId: number | null;
  sandboxBlobPath: string | null;
}): FileItem {
  const now = new Date().toISOString();
  db.prepare(
    `INSERT INTO files (
      id, user_id, folder_id, name, mime_type, size, media_kind, width, height,
      has_thumbnail, storage_mode, telegram_channel_id, telegram_message_id, sandbox_blob_path,
      created_at, updated_at
    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
  ).run(
    input.id,
    input.userId,
    input.folderId,
    input.name,
    input.mimeType,
    input.size,
    input.mediaKind,
    input.width,
    input.height,
    input.hasThumbnail ? 1 : 0,
    input.storageMode,
    input.telegramChannelId,
    input.telegramMessageId,
    input.sandboxBlobPath,
    now,
    now,
  );
  const row = db
    .prepare('SELECT * FROM files WHERE id = ? AND user_id = ?')
    .get(input.id, input.userId) as unknown as DbFileRow;
  return toFileItem(row);
}

export function getFileById(userId: string, fileId: string): DbFileRow | undefined {
  return db
    .prepare('SELECT * FROM files WHERE id = ? AND user_id = ?')
    .get(fileId, userId) as unknown as DbFileRow | undefined;
}

export function listFilesInFolder(userId: string, folderId: string | null, search?: string): FileItem[] {
  if (search && search.trim()) {
    const like = `%${search.trim()}%`;
    const rows = db
      .prepare('SELECT * FROM files WHERE user_id = ? AND name LIKE ? ORDER BY created_at DESC')
      .all(userId, like) as unknown as DbFileRow[];
    return rows.map(toFileItem);
  }
  const rows = (
    folderId === null
      ? db
          .prepare('SELECT * FROM files WHERE user_id = ? AND folder_id IS NULL ORDER BY created_at DESC')
          .all(userId)
      : db
          .prepare('SELECT * FROM files WHERE user_id = ? AND folder_id = ? ORDER BY created_at DESC')
          .all(userId, folderId)
  ) as unknown as DbFileRow[];
  return rows.map(toFileItem);
}

export function searchFolders(userId: string, search: string): FolderItem[] {
  const like = `%${search.trim()}%`;
  const rows = db
    .prepare('SELECT * FROM folders WHERE user_id = ? AND name LIKE ? ORDER BY LOWER(name) ASC')
    .all(userId, like) as unknown as DbFolderRow[];
  return rows.map((r) => enrichFolder(userId, r));
}

export function renameFile(userId: string, fileId: string, newName: string): FileItem {
  const existing = getFileById(userId, fileId);
  if (!existing) throw new Error('File not found.');
  const trimmed = newName.trim();
  if (!trimmed) throw new Error('File name cannot be empty.');
  db.prepare('UPDATE files SET name = ?, updated_at = ? WHERE id = ? AND user_id = ?').run(
    trimmed,
    new Date().toISOString(),
    fileId,
    userId,
  );
  return toFileItem(getFileById(userId, fileId)!);
}

export function moveFile(userId: string, fileId: string, targetFolderId: string | null): FileItem {
  const existing = getFileById(userId, fileId);
  if (!existing) throw new Error('File not found.');
  if (targetFolderId !== null) {
    const folder = getFolderById(userId, targetFolderId);
    if (!folder) throw new Error('Destination folder not found.');
  }
  db.prepare('UPDATE files SET folder_id = ?, updated_at = ? WHERE id = ? AND user_id = ?').run(
    targetFolderId,
    new Date().toISOString(),
    fileId,
    userId,
  );
  return toFileItem(getFileById(userId, fileId)!);
}

export function deleteFileRecord(userId: string, fileId: string): void {
  db.prepare('DELETE FROM files WHERE id = ? AND user_id = ?').run(fileId, userId);
}

export function getStorageStats(userId: string): StorageStats {
  const fileAgg = db
    .prepare(
      `SELECT
         COUNT(*) as total_files,
         COALESCE(SUM(size), 0) as total_bytes,
         SUM(CASE WHEN media_kind = 'image' THEN 1 ELSE 0 END) as image_count,
         SUM(CASE WHEN media_kind = 'video' THEN 1 ELSE 0 END) as video_count
       FROM files WHERE user_id = ?`,
    )
    .get(userId) as unknown as {
    total_files: number;
    total_bytes: number;
    image_count: number | null;
    video_count: number | null;
  };
  const folderAgg = db
    .prepare('SELECT COUNT(*) as total_folders FROM folders WHERE user_id = ?')
    .get(userId) as unknown as { total_folders: number };

  return {
    totalFiles: Number(fileAgg.total_files || 0),
    totalFolders: Number(folderAgg.total_folders || 0),
    totalBytes: Number(fileAgg.total_bytes || 0),
    imageCount: Number(fileAgg.image_count || 0),
    videoCount: Number(fileAgg.video_count || 0),
  };
}

export function getGalleryForFolder(userId: string, folderId: string | null): {
  subfolders: GalleryFolderSummary[];
  media: FileItem[];
} {
  const childFolders = listFoldersInParent(userId, folderId);
  const subfolders: GalleryFolderSummary[] = childFolders.map((folder) => {
    const descendantIds = getDescendantFolderIds(userId, folder.id);
    const placeholders = descendantIds.map(() => '?').join(',');
    const previews = db
      .prepare(
        `SELECT * FROM files
         WHERE user_id = ? AND folder_id IN (${placeholders}) AND media_kind IN ('image', 'video')
         ORDER BY created_at DESC LIMIT 4`,
      )
      .all(userId, ...descendantIds) as unknown as DbFileRow[];
    return {
      ...folder,
      previewFiles: previews.map(toFileItem),
    };
  });

  const mediaRows = (
    folderId === null
      ? db
          .prepare(
            `SELECT * FROM files
             WHERE user_id = ? AND folder_id IS NULL AND media_kind IN ('image', 'video')
             ORDER BY created_at DESC`,
          )
          .all(userId)
      : db
          .prepare(
            `SELECT * FROM files
             WHERE user_id = ? AND folder_id = ? AND media_kind IN ('image', 'video')
             ORDER BY created_at DESC`,
          )
          .all(userId, folderId)
  ) as unknown as DbFileRow[];

  return {
    subfolders,
    media: mediaRows.map(toFileItem),
  };
}

function resolveShareTargetName(userId: string, targetType: ShareTargetType, targetId: string): string | null {
  if (targetType === 'file') {
    return getFileById(userId, targetId)?.name ?? null;
  }
  return getFolderById(userId, targetId)?.name ?? null;
}

export function toShareLinkItem(row: DbShareRow, targetName: string): ShareLinkItem {
  return {
    id: row.id,
    token: row.token,
    targetType: row.target_type,
    targetId: row.target_id,
    targetName,
    expiresAt: row.expires_at,
    downloadCount: Number(row.download_count || 0),
    createdAt: row.created_at,
  };
}

export function createOrUpdateShareLink(
  userId: string,
  targetType: ShareTargetType,
  targetId: string,
  expiresInHours: number | null,
): ShareLinkItem {
  const targetName = resolveShareTargetName(userId, targetType, targetId);
  if (!targetName) {
    throw new Error(targetType === 'file' ? 'File not found.' : 'Folder not found.');
  }

  const now = new Date();
  const expiresAt =
    expiresInHours && expiresInHours > 0
      ? new Date(now.getTime() + expiresInHours * 60 * 60 * 1000).toISOString()
      : null;

  const existing = db
    .prepare('SELECT * FROM shares WHERE user_id = ? AND target_type = ? AND target_id = ?')
    .get(userId, targetType, targetId) as unknown as DbShareRow | undefined;

  if (existing) {
    db.prepare('UPDATE shares SET expires_at = ? WHERE id = ?').run(expiresAt, existing.id);
    const updated = db.prepare('SELECT * FROM shares WHERE id = ?').get(existing.id) as unknown as DbShareRow;
    return toShareLinkItem(updated, targetName);
  }

  const id = crypto.randomUUID();
  const token = crypto.randomBytes(16).toString('base64url');
  db.prepare(
    `INSERT INTO shares (id, token, user_id, target_type, target_id, expires_at, download_count, created_at)
     VALUES (?, ?, ?, ?, ?, ?, 0, ?)`,
  ).run(id, token, userId, targetType, targetId, expiresAt, now.toISOString());

  const created = db.prepare('SELECT * FROM shares WHERE id = ?').get(id) as unknown as DbShareRow;
  return toShareLinkItem(created, targetName);
}

export function getShareForTarget(
  userId: string,
  targetType: ShareTargetType,
  targetId: string,
): ShareLinkItem | null {
  const row = db
    .prepare('SELECT * FROM shares WHERE user_id = ? AND target_type = ? AND target_id = ?')
    .get(userId, targetType, targetId) as unknown as DbShareRow | undefined;
  if (!row) return null;
  const targetName = resolveShareTargetName(userId, targetType, targetId);
  if (!targetName) {
    db.prepare('DELETE FROM shares WHERE id = ?').run(row.id);
    return null;
  }
  return toShareLinkItem(row, targetName);
}

export function listSharesForUser(userId: string): ShareLinkItem[] {
  const rows = db
    .prepare('SELECT * FROM shares WHERE user_id = ? ORDER BY created_at DESC')
    .all(userId) as unknown as DbShareRow[];
  const items: ShareLinkItem[] = [];
  for (const row of rows) {
    const targetName = resolveShareTargetName(userId, row.target_type, row.target_id);
    if (!targetName) {
      db.prepare('DELETE FROM shares WHERE id = ?').run(row.id);
      continue;
    }
    items.push(toShareLinkItem(row, targetName));
  }
  return items;
}

export function deleteShareLink(userId: string, shareId: string): boolean {
  const result = db.prepare('DELETE FROM shares WHERE id = ? AND user_id = ?').run(shareId, userId);
  return Number(result.changes) > 0;
}

export function getActiveShareByToken(token: string): DbShareRow | undefined {
  const row = db
    .prepare('SELECT * FROM shares WHERE token = ?')
    .get(token) as unknown as DbShareRow | undefined;
  if (!row) return undefined;
  if (row.expires_at && new Date(row.expires_at).getTime() <= Date.now()) {
    return undefined;
  }
  return row;
}

export function incrementShareDownloadCount(shareId: string): void {
  db.prepare('UPDATE shares SET download_count = download_count + 1 WHERE id = ?').run(shareId);
}

export function buildRelativeBreadcrumbs(
  userId: string,
  rootFolderId: string,
  currentFolderId: string,
): BreadcrumbItem[] {
  const trail: BreadcrumbItem[] = [];
  let cursor: string | null = currentFolderId;
  const visited = new Set<string>();
  while (cursor) {
    if (visited.has(cursor)) break;
    visited.add(cursor);
    const folder = getFolderById(userId, cursor);
    if (!folder) break;
    trail.unshift({ id: folder.id, name: folder.name });
    if (folder.id === rootFolderId) break;
    cursor = folder.parent_id;
  }
  return trail;
}
