// Official Telegram MTProto per-file upload limits:
// Standard accounts: 2,000 MiB (~2.09 GB); Telegram Premium: 4,000 MiB (~4.19 GB)
export const TELEGRAM_MAX_FILE_SIZE_STANDARD = 2000 * 1024 * 1024;
export const TELEGRAM_MAX_FILE_SIZE_PREMIUM = 4000 * 1024 * 1024;

export interface UserProfile {
  id: string;
  phone: string;
  firstName: string;
  lastName: string | null;
  username: string | null;
  telegramUserId: string;
  isPremium: boolean;
  maxFileSizeBytes: number;
  storageChannelTitle: string;
  storageChannelId: string;
}

export interface StorageStats {
  totalFiles: number;
  totalFolders: number;
  totalBytes: number;
  imageCount: number;
  videoCount: number;
}

export type MediaKind = 'image' | 'video' | 'audio' | 'document' | 'archive' | 'other';

// Stored in pinned telefiles-index.json inside the user's private Telegram channel
export interface StoredFolderRecord {
  id: string;
  name: string;
  parentId: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface StoredFileRecord {
  id: string;
  folderId: string | null;
  name: string;
  mimeType: string;
  size: number;
  mediaKind: MediaKind;
  width: number | null;
  height: number | null;
  telegramMessageId: number; // Canonical unshifted Telegram server message ID (shared between Web GramJS & Android TDLib)
  createdAt: string;
  updatedAt: string;
}

export interface CloudIndexManifest {
  version: number;
  updatedAt: string;
  folders: StoredFolderRecord[];
  files: StoredFileRecord[];
}

export interface FolderItem extends StoredFolderRecord {
  fileCount: number;
  subfolderCount: number;
  mediaCount: number;
  totalBytes: number;
}

export interface BreadcrumbItem {
  id: string | null;
  name: string;
}

export interface FileItem extends StoredFileRecord {
  hasThumbnail: boolean;
}

export interface GalleryFolderSummary extends FolderItem {
  previewFiles: FileItem[];
}

export interface TelegramChatTarget {
  id: string;
  title: string;
  subtitle: string;
  isSavedMessages?: boolean;
}
