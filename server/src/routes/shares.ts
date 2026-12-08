import fs from 'node:fs';
import { Router, type Request, type Response } from 'express';
import { z } from 'zod';
import {
  buildRelativeBreadcrumbs,
  createOrUpdateShareLink,
  deleteShareLink,
  enrichFolder,
  getActiveShareByToken,
  getDescendantFolderIds,
  getFileById,
  getFolderById,
  getShareForTarget,
  getUserById,
  incrementShareDownloadCount,
  listFilesInFolder,
  listFoldersInParent,
  listSharesForUser,
  toFileItem,
  type DbFileRow,
  type DbUserRow,
} from '../db.js';
import { requireAuth } from '../middleware/auth.js';
import { getUserClient, translateTelegramError } from '../telegram/manager.js';
import { streamTelegramFile } from '../telegram/storage.js';
import { getThumbnailPath, streamLocalFile } from '../utils/media.js';
import type { PublicShareResponse } from '../../../shared/types.js';

export const sharesRouter = Router();
sharesRouter.use(requireAuth);

sharesRouter.get('/', (req, res) => {
  const user = req.user!;
  const targetType = req.query.targetType;
  const targetId = req.query.targetId;
  if (
    (targetType === 'file' || targetType === 'folder') &&
    typeof targetId === 'string' &&
    targetId.trim() !== ''
  ) {
    const share = getShareForTarget(user.id, targetType, targetId.trim());
    res.json({ share });
    return;
  }
  res.json({ shares: listSharesForUser(user.id) });
});

const createShareSchema = z.object({
  targetType: z.enum(['file', 'folder']),
  targetId: z.string().min(1),
  expiresInHours: z.number().int().positive().max(24 * 365).nullable().optional().default(null),
});

sharesRouter.post('/', (req, res) => {
  const user = req.user!;
  const parsed = createShareSchema.safeParse(req.body);
  if (!parsed.success) {
    res.status(400).json({ error: 'Invalid share payload.' });
    return;
  }
  try {
    const share = createOrUpdateShareLink(
      user.id,
      parsed.data.targetType,
      parsed.data.targetId,
      parsed.data.expiresInHours ?? null,
    );
    res.status(201).json({ share });
  } catch (err) {
    res.status(404).json({ error: (err as Error).message });
  }
});

sharesRouter.delete('/:id', (req, res) => {
  const user = req.user!;
  const deleted = deleteShareLink(user.id, req.params.id);
  if (!deleted) {
    res.status(404).json({ error: 'Share link not found.' });
    return;
  }
  res.json({ ok: true });
});

// Public unauthenticated share routes
export const publicSharesRouter = Router();

function resolveSharedFile(
  token: string,
  requestedFileId: string | undefined,
): { shareId: string; owner: DbUserRow; file: DbFileRow } | null {
  const share = getActiveShareByToken(token);
  if (!share) return null;
  const owner = getUserById(share.user_id);
  if (!owner) return null;

  if (share.target_type === 'file') {
    if (requestedFileId && requestedFileId !== share.target_id) return null;
    const file = getFileById(owner.id, share.target_id);
    if (!file) return null;
    return { shareId: share.id, owner, file };
  }

  if (!requestedFileId) return null;
  const file = getFileById(owner.id, requestedFileId);
  if (!file || !file.folder_id) return null;
  const allowedFolderIds = getDescendantFolderIds(owner.id, share.target_id);
  if (!allowedFolderIds.includes(file.folder_id)) return null;
  return { shareId: share.id, owner, file };
}

publicSharesRouter.get('/:token', (req, res) => {
  const share = getActiveShareByToken(req.params.token);
  if (!share) {
    res.status(404).json({ error: 'This share link is invalid or has expired.' });
    return;
  }

  const owner = getUserById(share.user_id);
  if (!owner) {
    res.status(404).json({ error: 'Shared resource is no longer available.' });
    return;
  }

  const ownerName = owner.last_name ? `${owner.first_name} ${owner.last_name}` : owner.first_name;

  if (share.target_type === 'file') {
    const file = getFileById(owner.id, share.target_id);
    if (!file) {
      res.status(404).json({ error: 'Shared file was deleted.' });
      return;
    }
    const response: PublicShareResponse = {
      token: share.token,
      targetType: 'file',
      ownerName,
      expiresAt: share.expires_at,
      downloadCount: Number(share.download_count || 0),
      file: toFileItem(file),
    };
    res.json(response);
    return;
  }

  const rootFolder = getFolderById(owner.id, share.target_id);
  if (!rootFolder) {
    res.status(404).json({ error: 'Shared folder was deleted.' });
    return;
  }

  const requestedFolderId =
    typeof req.query.folderId === 'string' && req.query.folderId.trim() !== ''
      ? req.query.folderId.trim()
      : share.target_id;

  const allowedIds = getDescendantFolderIds(owner.id, share.target_id);
  if (!allowedIds.includes(requestedFolderId)) {
    res.status(403).json({ error: 'Access outside the shared folder is not allowed.' });
    return;
  }

  const currentFolderRow = getFolderById(owner.id, requestedFolderId)!;
  const response: PublicShareResponse = {
    token: share.token,
    targetType: 'folder',
    ownerName,
    expiresAt: share.expires_at,
    downloadCount: Number(share.download_count || 0),
    folder: enrichFolder(owner.id, currentFolderRow),
    breadcrumbs: buildRelativeBreadcrumbs(owner.id, share.target_id, requestedFolderId),
    subfolders: listFoldersInParent(owner.id, requestedFolderId),
    files: listFilesInFolder(owner.id, requestedFolderId),
  };
  res.json(response);
});

async function streamPublicFile(req: Request, res: Response, download: boolean): Promise<void> {
  const token = String(req.params.token || '');
  const fileId = req.params.fileId ? String(req.params.fileId) : undefined;
  const resolved = resolveSharedFile(token, fileId);
  if (!resolved) {
    res.status(404).json({ error: 'Shared file not found or link expired.' });
    return;
  }

  const { shareId, owner, file } = resolved;
  if (download) {
    incrementShareDownloadCount(shareId);
  }

  if (file.storage_mode === 'sandbox' && file.sandbox_blob_path) {
    streamLocalFile(
      file.sandbox_blob_path,
      { mimeType: file.mime_type, fileName: file.name, download },
      req,
      res,
    );
    return;
  }

  if (file.telegram_message_id === null) {
    res.status(404).json({ error: 'Telegram message reference missing for this file.' });
    return;
  }

  try {
    const client = await getUserClient(owner);
    await streamTelegramFile(
      client,
      owner,
      {
        messageId: Number(file.telegram_message_id),
        size: Number(file.size),
        mimeType: file.mime_type,
        fileName: file.name,
        download,
      },
      req,
      res,
    );
  } catch (err) {
    if (!res.headersSent) {
      const mapped = translateTelegramError(err);
      res.status(mapped.status).json({ error: mapped.message });
    } else if (!res.writableEnded) {
      res.end();
    }
  }
}

publicSharesRouter.get('/:token/files/:fileId/thumbnail', async (req, res) => {
  const resolved = resolveSharedFile(req.params.token, req.params.fileId);
  if (!resolved) {
    res.status(404).end();
    return;
  }
  const { owner, file } = resolved;
  const thumbPath = getThumbnailPath(owner.id, file.id);
  if (fs.existsSync(thumbPath)) {
    res.setHeader('Content-Type', 'image/webp');
    res.setHeader('Cache-Control', 'public, max-age=3600');
    fs.createReadStream(thumbPath).pipe(res);
    return;
  }
  if (file.media_kind === 'image') {
    await streamPublicFile(req, res, false);
    return;
  }
  res.status(404).end();
});

publicSharesRouter.get('/:token/files/:fileId/stream', async (req, res) => {
  await streamPublicFile(req, res, false);
});

publicSharesRouter.get('/:token/files/:fileId/download', async (req, res) => {
  await streamPublicFile(req, res, true);
});
