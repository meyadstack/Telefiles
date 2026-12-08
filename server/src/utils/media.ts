import fs from 'node:fs';
import path from 'node:path';
import type { Request, Response } from 'express';
import sharp from 'sharp';
import { THUMBS_DIR } from '../config.js';
import type { MediaKind } from '../../../shared/types.js';

const IMAGE_EXTS = new Set(['.jpg', '.jpeg', '.png', '.gif', '.webp', '.avif', '.bmp', '.svg', '.heic', '.heif', '.ico', '.tiff']);
const VIDEO_EXTS = new Set(['.mp4', '.webm', '.mov', '.mkv', '.avi', '.m4v', '.ogv', '.3gp']);
const AUDIO_EXTS = new Set(['.mp3', '.wav', '.ogg', '.flac', '.m4a', '.aac', '.opus']);
const ARCHIVE_EXTS = new Set(['.zip', '.tar', '.gz', '.tgz', '.rar', '.7z', '.bz2', '.xz']);
const DOC_EXTS = new Set(['.pdf', '.doc', '.docx', '.xls', '.xlsx', '.ppt', '.pptx', '.txt', '.md', '.csv', '.json', '.xml', '.rtf']);

const EXT_TO_MIME: Record<string, string> = {
  '.jpg': 'image/jpeg',
  '.jpeg': 'image/jpeg',
  '.png': 'image/png',
  '.gif': 'image/gif',
  '.webp': 'image/webp',
  '.avif': 'image/avif',
  '.svg': 'image/svg+xml',
  '.bmp': 'image/bmp',
  '.mp4': 'video/mp4',
  '.webm': 'video/webm',
  '.mov': 'video/quicktime',
  '.mkv': 'video/x-matroska',
  '.mp3': 'audio/mpeg',
  '.wav': 'audio/wav',
  '.ogg': 'audio/ogg',
  '.m4a': 'audio/mp4',
  '.pdf': 'application/pdf',
  '.txt': 'text/plain',
  '.md': 'text/markdown',
  '.json': 'application/json',
  '.csv': 'text/csv',
  '.zip': 'application/zip',
};

export function resolveMimeType(rawMime: string | undefined, fileName: string): string {
  const ext = path.extname(fileName).toLowerCase();
  if (!rawMime || rawMime === 'application/octet-stream') {
    return EXT_TO_MIME[ext] || 'application/octet-stream';
  }
  return rawMime;
}

export function classifyMediaKind(mimeType: string, fileName: string): MediaKind {
  const lowerMime = mimeType.toLowerCase();
  const ext = path.extname(fileName).toLowerCase();

  if (lowerMime.startsWith('image/') || IMAGE_EXTS.has(ext)) return 'image';
  if (lowerMime.startsWith('video/') || VIDEO_EXTS.has(ext)) return 'video';
  if (lowerMime.startsWith('audio/') || AUDIO_EXTS.has(ext)) return 'audio';
  if (ARCHIVE_EXTS.has(ext) || lowerMime.includes('zip') || lowerMime.includes('tar') || lowerMime.includes('compressed')) {
    return 'archive';
  }
  if (
    DOC_EXTS.has(ext) ||
    lowerMime === 'application/pdf' ||
    lowerMime.startsWith('text/') ||
    lowerMime.includes('document') ||
    lowerMime.includes('spreadsheet') ||
    lowerMime.includes('presentation')
  ) {
    return 'document';
  }
  return 'other';
}

export function decodeUploadFilename(rawName: string): string {
  // Multer/busboy occasionally interprets UTF-8 filenames as latin1
  try {
    const decoded = Buffer.from(rawName, 'latin1').toString('utf8');
    if (decoded && !decoded.includes('\uFFFD') && decoded !== rawName) {
      // Only adopt decoded if rawName looks like mojibake (non-ASCII bytes in latin1 range)
      if (/[\u0080-\u00FF]/.test(rawName)) {
        return decoded;
      }
    }
  } catch {
    // keep rawName
  }
  return rawName;
}

export function getThumbnailPath(userId: string, fileId: string): string {
  const userDir = path.join(THUMBS_DIR, path.basename(userId));
  return path.join(userDir, `${path.basename(fileId)}.webp`);
}

export async function generateImageThumbnail(
  sourcePath: string,
  userId: string,
  fileId: string,
): Promise<{ width: number | null; height: number | null; thumbPath: string | null }> {
  const thumbPath = getThumbnailPath(userId, fileId);
  fs.mkdirSync(path.dirname(thumbPath), { recursive: true });

  try {
    const image = sharp(sourcePath, { failOn: 'none' }).rotate();
    const meta = await image.metadata();
    await image
      .resize({ width: 520, height: 520, fit: 'inside', withoutEnlargement: true })
      .webp({ quality: 80 })
      .toFile(thumbPath);

    return {
      width: meta.width ?? null,
      height: meta.height ?? null,
      thumbPath,
    };
  } catch {
    try {
      if (fs.existsSync(thumbPath)) fs.unlinkSync(thumbPath);
    } catch {
      // ignore
    }
    return { width: null, height: null, thumbPath: null };
  }
}

export function removeThumbnail(userId: string, fileId: string): void {
  const thumbPath = getThumbnailPath(userId, fileId);
  try {
    if (fs.existsSync(thumbPath)) fs.unlinkSync(thumbPath);
  } catch {
    // ignore
  }
}

export function streamLocalFile(
  filePath: string,
  params: { mimeType: string; fileName: string; download: boolean },
  req: Request,
  res: Response,
): void {
  if (!fs.existsSync(filePath)) {
    res.status(404).json({ error: 'Stored file blob could not be found.' });
    return;
  }

  const stat = fs.statSync(filePath);
  const totalSize = stat.size;
  const rangeHeader = req.headers.range;
  let start = 0;
  let end = totalSize > 0 ? totalSize - 1 : 0;
  let statusCode = 200;

  if (rangeHeader && totalSize > 0) {
    const match = /^bytes=(\d*)-(\d*)$/.exec(rangeHeader.trim());
    if (match) {
      const startStr = match[1];
      const endStr = match[2];
      if (startStr === '' && endStr !== '') {
        start = Math.max(0, totalSize - Number(endStr));
        end = totalSize - 1;
      } else {
        start = startStr ? Number(startStr) : 0;
        end = endStr ? Math.min(Number(endStr), totalSize - 1) : totalSize - 1;
      }
      if (Number.isNaN(start) || Number.isNaN(end) || start > end || start >= totalSize) {
        res.status(416).setHeader('Content-Range', `bytes */${totalSize}`).end();
        return;
      }
      statusCode = 206;
    }
  }

  const contentLength = totalSize > 0 ? end - start + 1 : 0;
  const safeName = encodeURIComponent(params.fileName);
  const disposition = params.download ? 'attachment' : 'inline';

  res.status(statusCode);
  res.setHeader('Content-Type', params.mimeType || 'application/octet-stream');
  res.setHeader('Content-Disposition', `${disposition}; filename*=UTF-8''${safeName}`);
  res.setHeader('Accept-Ranges', 'bytes');
  res.setHeader('Content-Length', String(contentLength));
  res.setHeader('Cache-Control', 'private, max-age=3600');
  if (statusCode === 206) {
    res.setHeader('Content-Range', `bytes ${start}-${end}/${totalSize}`);
  }

  if (contentLength === 0) {
    res.end();
    return;
  }

  const stream = fs.createReadStream(filePath, { start, end });
  stream.on('error', () => {
    if (!res.headersSent) {
      res.status(500).end();
    } else {
      res.end();
    }
  });
  stream.pipe(res);
}
