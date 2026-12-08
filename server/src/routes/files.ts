import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import { Router } from 'express';
import multer from 'multer';
import { z } from 'zod';
import { SANDBOX_BLOBS_DIR, UPLOADS_TMP_DIR } from '../config.js';
import {
  buildBreadcrumbs,
  deleteFileRecord,
  getFileById,
  getFolderById,
  getStorageStats,
  getUserMaxFileSize,
  insertFile,
  moveFile,
  renameFile,
} from '../db.js';
import { requireAuth } from '../middleware/auth.js';
import { getUserClient, translateTelegramError } from '../telegram/manager.js';
import {
  deleteTelegramMessages,
  streamTelegramFile,
  uploadFileToTelegram,
} from '../telegram/storage.js';
import {
  classifyMediaKind,
  decodeUploadFilename,
  generateImageThumbnail,
  getThumbnailPath,
  removeThumbnail,
  resolveMimeType,
  streamLocalFile,
} from '../utils/media.js';
import {
  TELEGRAM_MAX_FILE_SIZE_PREMIUM,
  type FileItem,
} from '../../../shared/types.js';

export const filesRouter = Router();
filesRouter.use(requireAuth);

const upload = multer({
  storage: multer.diskStorage({
    destination: (_req, _file, cb) => cb(null, UPLOADS_TMP_DIR),
    filename: (_req, _file, cb) => cb(null, `${Date.now()}-${crypto.randomUUID()}`),
  }),
  limits: {
    fileSize: TELEGRAM_MAX_FILE_SIZE_PREMIUM, // 4,000 MiB Telegram Premium ceiling; per-user standard 2,000 MiB enforced below
    files: 25,
  },
});

function formatLimitGb(bytes: number): string {
  return bytes >= TELEGRAM_MAX_FILE_SIZE_PREMIUM ? '4 GB' : '2 GB';
}

function formatSizeReadable(bytes: number): string {
  if (bytes >= 1024 * 1024 * 1024) return `${(bytes / (1024 * 1024 * 1024)).toFixed(2)} GB`;
  if (bytes >= 1024 * 1024) return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
  return `${Math.max(1, Math.round(bytes / 1024))} KB`;
}

filesRouter.post(
  '/upload',
  (req, res, next) => {
    const user = req.user!;
    const declaredSize = Number(req.headers['x-file-size']);
    const maxFileBytes = getUserMaxFileSize(user);
    if (Number.isFinite(declaredSize) && declaredSize > maxFileBytes) {
      const limitLabel = formatLimitGb(maxFileBytes);
      const upgradeHint = user.is_premium ? '' : ' (Telegram Premium supports up to 4 GB)';
      res.status(413).json({
        error: `File (${formatSizeReadable(declaredSize)}) exceeds Telegram's ${limitLabel} per-file limit${upgradeHint}.`,
        code: 'FILE_TOO_LARGE',
        maxFileSizeBytes: maxFileBytes,
      });
      return;
    }
    next();
  },
  upload.array('files', 25),
  async (req, res) => {
  const user = req.user!;
  const uploadedFiles = (req.files as Express.Multer.File[] | undefined) || [];
  const rawFolderId = typeof req.body?.folderId === 'string' && req.body.folderId.trim() !== ''
    ? req.body.folderId.trim()
    : null;

  if (uploadedFiles.length === 0) {
    res.status(400).json({ error: 'Select at least one file to upload.' });
    return;
  }

  // Enforce per-user Telegram file size limit (2,000 MiB standard / 4,000 MiB Telegram Premium)
  const maxFileBytes = getUserMaxFileSize(user);
  const oversized = uploadedFiles.find((f) => f.size > maxFileBytes);
  if (oversized) {
    const oversizedName = decodeUploadFilename(oversized.originalname || 'file');
    for (const f of uploadedFiles) {
      fs.unlink(f.path, () => {});
    }
    const limitLabel = formatLimitGb(maxFileBytes);
    const upgradeHint = user.is_premium ? '' : ' (Telegram Premium supports up to 4 GB)';
    res.status(413).json({
      error: `"${oversizedName}" (${formatSizeReadable(oversized.size)}) exceeds Telegram's ${limitLabel} per-file limit${upgradeHint}.`,
      code: 'FILE_TOO_LARGE',
      maxFileSizeBytes: maxFileBytes,
    });
    return;
  }

  if (rawFolderId) {
    const folder = getFolderById(user.id, rawFolderId);
    if (!folder) {
      for (const f of uploadedFiles) {
        fs.unlink(f.path, () => {});
      }
      res.status(404).json({ error: 'Target folder not found.' });
      return;
    }
  }

  const breadcrumbs = buildBreadcrumbs(user.id, rawFolderId);
  const folderLabel = breadcrumbs.map((b) => b.name).join(' / ');

  const savedItems: FileItem[] = [];

  try {
    const telegramClient = user.storage_mode === 'telegram' ? await getUserClient(user) : null;

    for (const file of uploadedFiles) {
      const fileId = crypto.randomUUID();
      const fileName = decodeUploadFilename(file.originalname || 'untitled');
      const mimeType = resolveMimeType(file.mimetype, fileName);
      const mediaKind = classifyMediaKind(mimeType, fileName);

      let width: number | null = null;
      let height: number | null = null;
      let thumbPath: string | null = null;

      if (mediaKind === 'image') {
        const thumbResult = await generateImageThumbnail(file.path, user.id, fileId);
        width = thumbResult.width;
        height = thumbResult.height;
        thumbPath = thumbResult.thumbPath;
      }

      if (user.storage_mode === 'telegram' && telegramClient) {
        const tgResult = await uploadFileToTelegram(telegramClient, user, {
          tempPath: file.path,
          fileName,
          size: file.size,
          folderLabel,
          thumbPath: thumbPath ?? undefined,
        });

        const item = insertFile({
          id: fileId,
          userId: user.id,
          folderId: rawFolderId,
          name: fileName,
          mimeType,
          size: file.size,
          mediaKind,
          width,
          height,
          hasThumbnail: Boolean(thumbPath),
          storageMode: 'telegram',
          telegramChannelId: tgResult.channelId,
          telegramMessageId: tgResult.messageId,
          sandboxBlobPath: null,
        });
        savedItems.push(item);
      } else {
        const userBlobDir = path.join(SANDBOX_BLOBS_DIR, path.basename(user.id));
        fs.mkdirSync(userBlobDir, { recursive: true });
        const destPath = path.join(userBlobDir, fileId);
        fs.copyFileSync(file.path, destPath);

        const item = insertFile({
          id: fileId,
          userId: user.id,
          folderId: rawFolderId,
          name: fileName,
          mimeType,
          size: file.size,
          mediaKind,
          width,
          height,
          hasThumbnail: Boolean(thumbPath),
          storageMode: 'sandbox',
          telegramChannelId: null,
          telegramMessageId: null,
          sandboxBlobPath: destPath,
        });
        savedItems.push(item);
      }
    }

    res.status(201).json({
      files: savedItems,
      stats: getStorageStats(user.id),
    });
  } catch (err) {
    const mapped = translateTelegramError(err);
    res.status(mapped.status).json({ error: mapped.message, code: mapped.code });
  } finally {
    for (const file of uploadedFiles) {
      fs.unlink(file.path, () => {});
    }
  }
});

filesRouter.get('/:id/thumbnail', async (req, res) => {
  const user = req.user!;
  const file = getFileById(user.id, req.params.id);
  if (!file) {
    res.status(404).end();
    return;
  }

  const thumbPath = getThumbnailPath(user.id, file.id);
  if (fs.existsSync(thumbPath)) {
    res.setHeader('Content-Type', 'image/webp');
    res.setHeader('Cache-Control', 'private, max-age=86400');
    fs.createReadStream(thumbPath).pipe(res);
    return;
  }

  // Fallback for images without cached thumb (e.g. SVG or cleared cache)
  if (file.media_kind === 'image') {
    if (file.storage_mode === 'sandbox' && file.sandbox_blob_path) {
      streamLocalFile(
        file.sandbox_blob_path,
        { mimeType: file.mime_type, fileName: file.name, download: false },
        req,
        res,
      );
      return;
    }
    if (file.storage_mode === 'telegram' && file.telegram_message_id !== null) {
      try {
        const client = await getUserClient(user);
        await streamTelegramFile(
          client,
          user,
          {
            messageId: Number(file.telegram_message_id),
            size: Number(file.size),
            mimeType: file.mime_type,
            fileName: file.name,
            download: false,
          },
          req,
          res,
        );
        return;
      } catch (err) {
        const mapped = translateTelegramError(err);
        if (!res.headersSent) res.status(mapped.status).end();
        return;
      }
    }
  }

  res.status(404).end();
});

async function handleFileStream(
  req: Parameters<typeof filesRouter.get>[1] extends (req: infer R, ...args: any[]) => any ? R : never,
  res: Parameters<typeof filesRouter.get>[1] extends (_req: any, res: infer S, ...args: any[]) => any ? S : never,
  download: boolean,
): Promise<void> {
  const user = req.user!;
  const fileId = String(req.params.id || '');
  const file = getFileById(user.id, fileId);
  if (!file) {
    res.status(404).json({ error: 'File not found.' });
    return;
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
    const client = await getUserClient(user);
    await streamTelegramFile(
      client,
      user,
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
      res.status(mapped.status).json({ error: mapped.message, code: mapped.code });
    } else if (!res.writableEnded) {
      res.end();
    }
  }
}

filesRouter.get('/:id/stream', async (req, res) => {
  await handleFileStream(req, res, false);
});

filesRouter.get('/:id/download', async (req, res) => {
  await handleFileStream(req, res, true);
});

const updateFileSchema = z.object({
  name: z.string().trim().min(1).max(255).optional(),
  folderId: z.string().nullable().optional(),
});

filesRouter.patch('/:id', (req, res) => {
  const user = req.user!;
  const parsed = updateFileSchema.safeParse(req.body);
  if (!parsed.success) {
    res.status(400).json({ error: parsed.error.issues[0]?.message || 'Invalid file update payload.' });
    return;
  }

  try {
    const fileId = req.params.id;
    let fileRow = getFileById(user.id, fileId);
    if (!fileRow) {
      res.status(404).json({ error: 'File not found.' });
      return;
    }

    let updated: FileItem | null = null;
    if (parsed.data.folderId !== undefined) {
      updated = moveFile(user.id, fileId, parsed.data.folderId);
    }
    if (parsed.data.name !== undefined) {
      updated = renameFile(user.id, fileId, parsed.data.name);
    }
    res.json({ file: updated });
  } catch (err) {
    res.status(400).json({ error: (err as Error).message });
  }
});

filesRouter.delete('/:id', async (req, res) => {
  const user = req.user!;
  const file = getFileById(user.id, req.params.id);
  if (!file) {
    res.status(404).json({ error: 'File not found.' });
    return;
  }

  if (file.storage_mode === 'telegram' && file.telegram_message_id !== null) {
    try {
      const client = await getUserClient(user);
      await deleteTelegramMessages(client, user, [Number(file.telegram_message_id)]);
    } catch {
      // Proceed with DB deletion
    }
  }

  removeThumbnail(user.id, file.id);
  if (file.sandbox_blob_path && fs.existsSync(file.sandbox_blob_path)) {
    try {
      fs.unlinkSync(file.sandbox_blob_path);
    } catch {
      // ignore
    }
  }

  deleteFileRecord(user.id, file.id);
  res.json({ ok: true, stats: getStorageStats(user.id) });
});
