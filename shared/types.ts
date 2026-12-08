export type StorageMode = 'telegram' | 'sandbox';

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
  storageMode: StorageMode;
  storageChannelTitle: string | null;
  storageChannelId: string | null;
  createdAt: string;
}

export interface StorageStats {
  totalFiles: number;
  totalFolders: number;
  totalBytes: number;
  imageCount: number;
  videoCount: number;
}

export interface FolderItem {
  id: string;
  name: string;
  parentId: string | null;
  createdAt: string;
  updatedAt: string;
  fileCount: number;
  subfolderCount: number;
  mediaCount: number;
  totalBytes: number;
  coverFileIds?: string[];
}

export interface BreadcrumbItem {
  id: string | null;
  name: string;
}

export type MediaKind = 'image' | 'video' | 'audio' | 'document' | 'archive' | 'other';

export interface FileItem {
  id: string;
  folderId: string | null;
  name: string;
  mimeType: string;
  size: number;
  mediaKind: MediaKind;
  width: number | null;
  height: number | null;
  hasThumbnail: boolean;
  storageMode: StorageMode;
  telegramMessageId: number | null;
  createdAt: string;
  updatedAt: string;
}

export interface FolderContentsResponse {
  folder: FolderItem | null;
  breadcrumbs: BreadcrumbItem[];
  folders: FolderItem[];
  files: FileItem[];
  stats: StorageStats;
}

export interface GalleryFolderSummary extends FolderItem {
  previewFiles: FileItem[];
}

export interface GalleryResponse {
  folder: FolderItem | null;
  breadcrumbs: BreadcrumbItem[];
  subfolders: GalleryFolderSummary[];
  media: FileItem[];
  allFolders: FolderItem[];
}

export interface AuthConfigResponse {
  telegramConfigured: boolean;
  apiIdPreview: string | null;
  sandboxAvailable: boolean;
  maxFileSizeStandardBytes: number;
  maxFileSizePremiumBytes: number;
}

export interface QrStartResponse {
  qrId: string;
  qrUrl: string;
  expiresAt: string;
  mode: StorageMode;
}

export interface QrStatusResponse {
  status: 'pending' | 'authenticated' | 'password_required' | 'expired';
  qrUrl?: string;
  expiresAt?: string;
  loginToken?: string;
  passwordHint?: string | null;
  user?: UserProfile;
  stats?: StorageStats;
}

export type ShareTargetType = 'file' | 'folder';

export interface ShareLinkItem {
  id: string;
  token: string;
  targetType: ShareTargetType;
  targetId: string;
  targetName: string;
  expiresAt: string | null;
  downloadCount: number;
  createdAt: string;
}

export interface PublicShareResponse {
  token: string;
  targetType: ShareTargetType;
  ownerName: string;
  expiresAt: string | null;
  downloadCount: number;
  file?: FileItem;
  folder?: FolderItem;
  breadcrumbs?: BreadcrumbItem[];
  subfolders?: FolderItem[];
  files?: FileItem[];
}

