import fs from 'node:fs';
import { Router } from 'express';
import { z } from 'zod';
import {
  buildBreadcrumbs,
  createFolder,
  deleteFolderRecord,
  enrichFolder,
  getFilesInSubtree,
  getFolderById,
  getGalleryForFolder,
  getStorageStats,
  listAllFolders,
  listFilesInFolder,
  listFoldersInParent,
  moveFolder,
  renameFolder,
  searchFolders,
} from '../db.js';
import { requireAuth } from '../middleware/auth.js';
import { getUserClient } from '../telegram/manager.js';
import { deleteTelegramMessages } from '../telegram/storage.js';
import { removeThumbnail } from '../utils/media.js';
import type { FolderContentsResponse, GalleryResponse } from '../../../shared/types.js';

export const foldersRouter = Router();
foldersRouter.use(requireAuth);

foldersRouter.get('/tree', (req, res) => {
  const user = req.user!;
  res.json({
    folders: listAllFolders(user.id),
    stats: getStorageStats(user.id),
  });
});

foldersRouter.get('/contents', (req, res) => {
  const user = req.user!;
  const rawFolderId = typeof req.query.folderId === 'string' && req.query.folderId.trim() !== ''
    ? req.query.folderId.trim()
    : null;
  const search = typeof req.query.search === 'string' ? req.query.search.trim() : '';

  let currentFolder = null;
  if (rawFolderId) {
    const found = getFolderById(user.id, rawFolderId);
    if (!found) {
      res.status(404).json({ error: 'Folder not found.' });
      return;
    }
    currentFolder = enrichFolder(user.id, found);
  }

  const folders = search
    ? searchFolders(user.id, search)
    : listFoldersInParent(user.id, rawFolderId);
  const files = listFilesInFolder(user.id, rawFolderId, search);
  const breadcrumbs = buildBreadcrumbs(user.id, rawFolderId);
  const stats = getStorageStats(user.id);

  const response: FolderContentsResponse = {
    folder: currentFolder,
    breadcrumbs,
    folders,
    files,
    stats,
  };
  res.json(response);
});

foldersRouter.get('/gallery', (req, res) => {
  const user = req.user!;
  const rawFolderId = typeof req.query.folderId === 'string' && req.query.folderId.trim() !== ''
    ? req.query.folderId.trim()
    : null;

  let currentFolder = null;
  if (rawFolderId) {
    const found = getFolderById(user.id, rawFolderId);
    if (!found) {
      res.status(404).json({ error: 'Folder not found.' });
      return;
    }
    currentFolder = enrichFolder(user.id, found);
  }

  const { subfolders, media } = getGalleryForFolder(user.id, rawFolderId);
  const response: GalleryResponse = {
    folder: currentFolder,
    breadcrumbs: buildBreadcrumbs(user.id, rawFolderId),
    subfolders,
    media,
    allFolders: listAllFolders(user.id),
  };
  res.json(response);
});

const createFolderSchema = z.object({
  name: z.string().trim().min(1, 'Folder name is required').max(120, 'Folder name is too long'),
  parentId: z.string().nullable().optional().default(null),
});

foldersRouter.post('/', (req, res) => {
  const user = req.user!;
  const parsed = createFolderSchema.safeParse(req.body);
  if (!parsed.success) {
    res.status(400).json({ error: parsed.error.issues[0]?.message || 'Invalid folder data.' });
    return;
  }

  try {
    const folder = createFolder(user.id, parsed.data.name, parsed.data.parentId ?? null);
    res.status(201).json({ folder, stats: getStorageStats(user.id) });
  } catch (err) {
    const message = (err as Error).message;
    const status = message.includes('already exists') ? 409 : 400;
    res.status(status).json({ error: message });
  }
});

const updateFolderSchema = z.object({
  name: z.string().trim().min(1).max(120).optional(),
  parentId: z.string().nullable().optional(),
});

foldersRouter.patch('/:id', (req, res) => {
  const user = req.user!;
  const folderId = req.params.id;
  const parsed = updateFolderSchema.safeParse(req.body);
  if (!parsed.success) {
    res.status(400).json({ error: parsed.error.issues[0]?.message || 'Invalid update payload.' });
    return;
  }

  try {
    let folder = getFolderById(user.id, folderId);
    if (!folder) {
      res.status(404).json({ error: 'Folder not found.' });
      return;
    }

    let updated = enrichFolder(user.id, folder);
    if (parsed.data.parentId !== undefined) {
      updated = moveFolder(user.id, folderId, parsed.data.parentId);
    }
    if (parsed.data.name !== undefined) {
      updated = renameFolder(user.id, folderId, parsed.data.name);
    }
    res.json({ folder: updated });
  } catch (err) {
    const message = (err as Error).message;
    const status = message.includes('already exists') ? 409 : 400;
    res.status(status).json({ error: message });
  }
});

foldersRouter.delete('/:id', async (req, res) => {
  const user = req.user!;
  const folderId = req.params.id;
  const existing = getFolderById(user.id, folderId);
  if (!existing) {
    res.status(404).json({ error: 'Folder not found.' });
    return;
  }

  const subtreeFiles = getFilesInSubtree(user.id, folderId);
  const telegramMsgIds = subtreeFiles
    .filter((f) => f.storage_mode === 'telegram' && f.telegram_message_id !== null)
    .map((f) => Number(f.telegram_message_id));

  if (telegramMsgIds.length > 0 && user.storage_mode === 'telegram') {
    try {
      const client = await getUserClient(user);
      await deleteTelegramMessages(client, user, telegramMsgIds);
    } catch {
      // Proceed with local removal even if Telegram deletion fails
    }
  }

  for (const file of subtreeFiles) {
    removeThumbnail(user.id, file.id);
    if (file.sandbox_blob_path && fs.existsSync(file.sandbox_blob_path)) {
      try {
        fs.unlinkSync(file.sandbox_blob_path);
      } catch {
        // ignore
      }
    }
  }

  deleteFolderRecord(user.id, folderId);
  res.json({
    ok: true,
    deletedFiles: subtreeFiles.length,
    stats: getStorageStats(user.id),
  });
});
