import type {
  AuthConfigResponse,
  FileItem,
  FolderContentsResponse,
  FolderItem,
  GalleryResponse,
  PublicShareResponse,
  QrStartResponse,
  QrStatusResponse,
  ShareLinkItem,
  ShareTargetType,
  StorageMode,
  StorageStats,
  UserProfile,
} from '../../../shared/types';

export class ApiError extends Error {
  status: number;
  code?: string;
  needsCredentials?: boolean;

  constructor(message: string, status: number, extra?: { code?: string; needsCredentials?: boolean }) {
    super(message);
    this.status = status;
    this.code = extra?.code;
    this.needsCredentials = extra?.needsCredentials;
  }
}

async function request<T>(url: string, init?: RequestInit): Promise<T> {
  const res = await fetch(url, {
    credentials: 'include',
    ...init,
    headers: {
      ...(init?.body && !(init.body instanceof FormData) ? { 'Content-Type': 'application/json' } : {}),
      ...(init?.headers || {}),
    },
  });

  const text = await res.text();
  let data: Record<string, unknown> = {};
  if (text) {
    try {
      data = JSON.parse(text) as Record<string, unknown>;
    } catch {
      // non-JSON error
    }
  }

  if (!res.ok) {
    throw new ApiError(
      typeof data.error === 'string' ? data.error : `Request failed (${res.status})`,
      res.status,
      {
        code: typeof data.code === 'string' ? data.code : undefined,
        needsCredentials: Boolean(data.needsCredentials),
      },
    );
  }
  return data as T;
}

export const api = {
  auth: {
    getConfig: () => request<AuthConfigResponse>('/api/auth/config'),
    setupCredentials: (apiId: number, apiHash: string) =>
      request<{ ok: boolean; telegramConfigured: boolean; apiIdPreview: string }>(
        '/api/auth/setup-credentials',
        {
          method: 'POST',
          body: JSON.stringify({ apiId, apiHash }),
        },
      ),
    sendCode: (phoneNumber: string, mode: StorageMode) =>
      request<{
        loginToken: string;
        phoneNumber: string;
        isCodeViaApp: boolean;
        mode: StorageMode;
        sandboxHint?: string;
      }>('/api/auth/send-code', {
        method: 'POST',
        body: JSON.stringify({ phoneNumber, mode }),
      }),
    verifyCode: (loginToken: string, code: string) =>
      request<
        | { status: 'authenticated'; user: UserProfile; stats: StorageStats }
        | { status: 'password_required'; passwordHint: string | null }
      >('/api/auth/verify-code', {
        method: 'POST',
        body: JSON.stringify({ loginToken, code }),
      }),
    verifyPassword: (loginToken: string, password: string) =>
      request<{ status: 'authenticated'; user: UserProfile; stats: StorageStats }>(
        '/api/auth/verify-password',
        {
          method: 'POST',
          body: JSON.stringify({ loginToken, password }),
        },
      ),
    me: () => request<{ user: UserProfile; stats: StorageStats }>('/api/auth/me'),
    logout: () => request<{ ok: boolean }>('/api/auth/logout', { method: 'POST' }),
    qrStart: (mode: StorageMode) =>
      request<QrStartResponse>('/api/auth/qr/start', {
        method: 'POST',
        body: JSON.stringify({ mode }),
      }),
    qrStatus: (qrId: string) =>
      request<QrStatusResponse>(`/api/auth/qr/status/${encodeURIComponent(qrId)}`),
    qrSandboxApprove: (qrId: string, phoneNumber?: string) =>
      request<{ ok: boolean }>(`/api/auth/qr/sandbox-approve/${encodeURIComponent(qrId)}`, {
        method: 'POST',
        body: JSON.stringify(phoneNumber ? { phoneNumber } : {}),
      }),
  },

  shares: {
    getForTarget: (targetType: ShareTargetType, targetId: string) =>
      request<{ share: ShareLinkItem | null }>(
        `/api/shares?targetType=${encodeURIComponent(targetType)}&targetId=${encodeURIComponent(targetId)}`,
      ),
    create: (targetType: ShareTargetType, targetId: string, expiresInHours: number | null) =>
      request<{ share: ShareLinkItem }>('/api/shares', {
        method: 'POST',
        body: JSON.stringify({ targetType, targetId, expiresInHours }),
      }),
    list: () => request<{ shares: ShareLinkItem[] }>('/api/shares'),
    remove: (shareId: string) =>
      request<{ ok: boolean }>(`/api/shares/${encodeURIComponent(shareId)}`, {
        method: 'DELETE',
      }),
  },

  publicShares: {
    get: (token: string, folderId?: string | null) => {
      const qs = folderId ? `?folderId=${encodeURIComponent(folderId)}` : '';
      return request<PublicShareResponse>(`/api/public/shares/${encodeURIComponent(token)}${qs}`);
    },
    thumbnailUrl: (token: string, fileId: string) =>
      `/api/public/shares/${encodeURIComponent(token)}/files/${encodeURIComponent(fileId)}/thumbnail`,
    streamUrl: (token: string, fileId: string) =>
      `/api/public/shares/${encodeURIComponent(token)}/files/${encodeURIComponent(fileId)}/stream`,
    downloadUrl: (token: string, fileId: string) =>
      `/api/public/shares/${encodeURIComponent(token)}/files/${encodeURIComponent(fileId)}/download`,
  },

  folders: {
    tree: () => request<{ folders: FolderItem[]; stats: StorageStats }>('/api/folders/tree'),
    contents: (folderId: string | null, search = '') => {
      const params = new URLSearchParams();
      if (folderId) params.set('folderId', folderId);
      if (search.trim()) params.set('search', search.trim());
      const qs = params.toString();
      return request<FolderContentsResponse>(`/api/folders/contents${qs ? `?${qs}` : ''}`);
    },
    gallery: (folderId: string | null) => {
      const qs = folderId ? `?folderId=${encodeURIComponent(folderId)}` : '';
      return request<GalleryResponse>(`/api/folders/gallery${qs}`);
    },
    create: (name: string, parentId: string | null) =>
      request<{ folder: FolderItem; stats: StorageStats }>('/api/folders', {
        method: 'POST',
        body: JSON.stringify({ name, parentId }),
      }),
    update: (id: string, payload: { name?: string; parentId?: string | null }) =>
      request<{ folder: FolderItem }>(`/api/folders/${encodeURIComponent(id)}`, {
        method: 'PATCH',
        body: JSON.stringify(payload),
      }),
    remove: (id: string) =>
      request<{ ok: boolean; deletedFiles: number; stats: StorageStats }>(
        `/api/folders/${encodeURIComponent(id)}`,
        { method: 'DELETE' },
      ),
  },

  files: {
    uploadSingle: (
      file: File,
      folderId: string | null,
      onProgress?: (percent: number) => void,
    ): Promise<{ files: FileItem[]; stats: StorageStats }> => {
      return new Promise((resolve, reject) => {
        const xhr = new XMLHttpRequest();
        xhr.open('POST', '/api/files/upload');
        xhr.withCredentials = true;
        xhr.setRequestHeader('X-File-Size', String(file.size));

        xhr.upload.onprogress = (evt) => {
          if (evt.lengthComputable && onProgress) {
            onProgress(Math.min(99, Math.round((evt.loaded / evt.total) * 100)));
          }
        };

        xhr.onload = () => {
          try {
            const parsed = JSON.parse(xhr.responseText || '{}') as Record<string, unknown>;
            if (xhr.status >= 200 && xhr.status < 300) {
              onProgress?.(100);
              resolve(parsed as { files: FileItem[]; stats: StorageStats });
            } else {
              reject(
                new ApiError(
                  typeof parsed.error === 'string' ? parsed.error : `Upload failed (${xhr.status})`,
                  xhr.status,
                ),
              );
            }
          } catch {
            reject(new ApiError(`Upload failed (${xhr.status})`, xhr.status));
          }
        };

        xhr.onerror = () => reject(new ApiError('Network error during file upload.', 0));

        const form = new FormData();
        if (folderId) form.append('folderId', folderId);
        form.append('files', file);
        xhr.send(form);
      });
    },
    update: (id: string, payload: { name?: string; folderId?: string | null }) =>
      request<{ file: FileItem }>(`/api/files/${encodeURIComponent(id)}`, {
        method: 'PATCH',
        body: JSON.stringify(payload),
      }),
    remove: (id: string) =>
      request<{ ok: boolean; stats: StorageStats }>(`/api/files/${encodeURIComponent(id)}`, {
        method: 'DELETE',
      }),
    thumbnailUrl: (id: string) => `/api/files/${encodeURIComponent(id)}/thumbnail`,
    streamUrl: (id: string) => `/api/files/${encodeURIComponent(id)}/stream`,
    downloadUrl: (id: string) => `/api/files/${encodeURIComponent(id)}/download`,
  },
};
