import { useEffect, useState } from 'react';
import { ChevronRight, Download, Folder, Loader2 } from 'lucide-react';
import type { FileItem, PublicShareResponse } from '../../../shared/types';
import { api } from '../lib/api';
import { formatBytes, formatCount, formatDate } from '../lib/format';
import { BrandMark, FileTypeIcon } from './BrandMark';

interface PublicSharePageProps {
  token: string;
}

export function PublicSharePage({ token }: PublicSharePageProps) {
  const [data, setData] = useState<PublicShareResponse | null>(null);
  const [currentFolderId, setCurrentFolderId] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [previewFile, setPreviewFile] = useState<FileItem | null>(null);

  useEffect(() => {
    setLoading(true);
    setError(null);
    api.publicShares
      .get(token, currentFolderId)
      .then((res) => setData(res))
      .catch((err) => setError(err instanceof Error ? err.message : 'Share link not available'))
      .finally(() => setLoading(false));
  }, [token, currentFolderId]);

  return (
    <div className="min-h-screen bg-slate-50 flex flex-col">
      <header className="h-14 bg-white border-b border-slate-200 px-4 sm:px-6 flex items-center justify-between">
        <a href="/" className="flex items-center gap-2.5">
          <BrandMark className="w-7 h-7" />
          <span className="text-[15px] font-semibold tracking-tight text-slate-900">Telefiles</span>
        </a>
        {data && (
          <span className="text-xs text-slate-500">
            Shared by <strong className="text-slate-800">{data.ownerName}</strong>
          </span>
        )}
      </header>

      <main className="flex-1 max-w-5xl w-full mx-auto px-4 sm:px-6 py-8">
        {loading ? (
          <div className="py-24 flex items-center justify-center gap-2 text-sm text-slate-500">
            <Loader2 className="w-4 h-4 animate-spin text-sky-600" />
            Loading shared content...
          </div>
        ) : error || !data ? (
          <div className="max-w-md mx-auto mt-16 rounded-xl border border-slate-200 bg-white p-7 text-center">
            <h1 className="text-base font-semibold text-slate-900">Share link unavailable</h1>
            <p className="mt-1.5 text-sm text-slate-500">{error || 'This link may have expired or been revoked.'}</p>
            <a
              href="/"
              className="btn-press mt-5 inline-flex items-center justify-center rounded-lg bg-sky-600 hover:bg-sky-700 px-4 py-2 text-sm font-medium text-white"
            >
              Open Telefiles
            </a>
          </div>
        ) : data.targetType === 'file' && data.file ? (
          <div className="max-w-2xl mx-auto rounded-xl border border-slate-200 bg-white overflow-hidden shadow-xs">
            <div className="p-5 border-b border-slate-200 flex items-center justify-between gap-4">
              <div className="min-w-0">
                <h1 className="text-base font-semibold text-slate-900 truncate">{data.file.name}</h1>
                <p className="text-xs text-slate-500 tabular-nums mt-0.5">
                  {formatBytes(data.file.size)} · {formatDate(data.file.createdAt)}
                </p>
              </div>
              <a
                href={api.publicShares.downloadUrl(token, data.file.id)}
                download={data.file.name}
                className="btn-press inline-flex items-center gap-1.5 rounded-lg bg-sky-600 hover:bg-sky-700 px-4 py-2 text-sm font-medium text-white shrink-0"
              >
                <Download className="w-4 h-4" />
                Download
              </a>
            </div>
            <div className="p-6 bg-slate-50 flex items-center justify-center min-h-[300px]">
              {data.file.mediaKind === 'image' ? (
                <img
                  src={api.publicShares.streamUrl(token, data.file.id)}
                  alt={data.file.name}
                  className="max-h-[65vh] max-w-full rounded-lg object-contain"
                />
              ) : data.file.mediaKind === 'video' ? (
                <video
                  src={api.publicShares.streamUrl(token, data.file.id)}
                  controls
                  className="max-h-[65vh] max-w-full rounded-lg bg-black"
                />
              ) : data.file.mediaKind === 'audio' ? (
                <audio src={api.publicShares.streamUrl(token, data.file.id)} controls className="w-full max-w-md" />
              ) : (
                <div className="text-center py-8">
                  <div className="w-14 h-14 mx-auto rounded-xl border border-slate-200 bg-white flex items-center justify-center mb-3">
                    <FileTypeIcon kind={data.file.mediaKind} className="w-7 h-7" />
                  </div>
                  <p className="text-sm text-slate-600">{data.file.mimeType}</p>
                </div>
              )}
            </div>
          </div>
        ) : (
          <div className="space-y-6">
            {/* Breadcrumbs */}
            <div className="flex items-center gap-1 flex-wrap">
              {(data.breadcrumbs || []).map((crumb, idx) => (
                <div key={crumb.id ?? idx} className="flex items-center gap-1">
                  {idx > 0 && <ChevronRight className="w-3.5 h-3.5 text-slate-400" />}
                  <button
                    type="button"
                    onClick={() => setCurrentFolderId(crumb.id)}
                    className={`rounded-md px-2 py-1 text-sm cursor-pointer ${
                      idx === (data.breadcrumbs?.length || 1) - 1
                        ? 'font-semibold text-slate-900 bg-white border border-slate-200'
                        : 'text-slate-600 hover:text-slate-900'
                    }`}
                  >
                    {crumb.name}
                  </button>
                </div>
              ))}
            </div>

            {/* Subfolders */}
            {(data.subfolders?.length || 0) > 0 && (
              <div className="grid grid-cols-1 sm:grid-cols-2 md:grid-cols-3 gap-3">
                {data.subfolders!.map((folder) => (
                  <button
                    key={folder.id}
                    type="button"
                    onClick={() => setCurrentFolderId(folder.id)}
                    className="flex items-center gap-3 rounded-xl border border-slate-200 bg-white hover:border-sky-300 px-4 py-3 text-left cursor-pointer"
                  >
                    <div className="w-9 h-9 rounded-lg bg-sky-50 text-sky-600 flex items-center justify-center shrink-0">
                      <Folder className="w-5 h-5" />
                    </div>
                    <div className="min-w-0">
                      <p className="text-sm font-medium text-slate-900 truncate">{folder.name}</p>
                      <p className="text-xs text-slate-500 tabular-nums">{formatCount(folder.fileCount, 'file')}</p>
                    </div>
                  </button>
                ))}
              </div>
            )}

            {/* Shared files */}
            <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 gap-3.5">
              {(data.files || []).map((file) => (
                <div
                  key={file.id}
                  onClick={() => setPreviewFile(file)}
                  className="rounded-xl border border-slate-200 bg-white hover:border-sky-300 overflow-hidden cursor-pointer flex flex-col"
                >
                  <div className="aspect-[4/3] bg-slate-100 flex items-center justify-center overflow-hidden">
                    {file.mediaKind === 'image' ? (
                      <img
                        src={api.publicShares.thumbnailUrl(token, file.id)}
                        alt={file.name}
                        className="w-full h-full object-cover"
                      />
                    ) : (
                      <FileTypeIcon kind={file.mediaKind} className="w-9 h-9" />
                    )}
                  </div>
                  <div className="p-3 flex items-center justify-between gap-2">
                    <div className="min-w-0">
                      <p className="text-xs font-medium text-slate-900 truncate">{file.name}</p>
                      <p className="text-[11px] text-slate-500 tabular-nums">{formatBytes(file.size)}</p>
                    </div>
                    <a
                      href={api.publicShares.downloadUrl(token, file.id)}
                      download={file.name}
                      onClick={(e) => e.stopPropagation()}
                      className="btn-press p-1.5 rounded-lg bg-slate-100 hover:bg-sky-100 text-slate-700 hover:text-sky-700 shrink-0"
                    >
                      <Download className="w-3.5 h-3.5" />
                    </a>
                  </div>
                </div>
              ))}
            </div>
          </div>
        )}
      </main>

      {/* Simple public lightbox */}
      {previewFile && (
        <div
          className="fixed inset-0 z-50 bg-slate-950/95 flex flex-col"
          onClick={() => setPreviewFile(null)}
        >
          <div
            className="h-14 px-5 flex items-center justify-between border-b border-white/10 bg-slate-950"
            onClick={(e) => e.stopPropagation()}
          >
            <p className="text-sm font-medium text-white truncate">{previewFile.name}</p>
            <div className="flex items-center gap-2">
              <a
                href={api.publicShares.downloadUrl(token, previewFile.id)}
                download={previewFile.name}
                className="btn-press inline-flex items-center gap-1.5 rounded-lg bg-sky-600 hover:bg-sky-500 px-3.5 py-1.5 text-xs font-medium text-white"
              >
                <Download className="w-3.5 h-3.5" />
                Download
              </a>
              <button
                type="button"
                onClick={() => setPreviewFile(null)}
                className="px-3 py-1.5 rounded-lg text-xs text-slate-300 hover:text-white hover:bg-white/10 cursor-pointer"
              >
                Close
              </button>
            </div>
          </div>
          <div className="flex-1 flex items-center justify-center p-6" onClick={(e) => e.stopPropagation()}>
            {previewFile.mediaKind === 'image' ? (
              <img
                src={api.publicShares.streamUrl(token, previewFile.id)}
                alt={previewFile.name}
                className="max-w-[90vw] max-h-[80vh] object-contain rounded-lg"
              />
            ) : previewFile.mediaKind === 'video' ? (
              <video
                src={api.publicShares.streamUrl(token, previewFile.id)}
                controls
                autoPlay
                className="max-w-[90vw] max-h-[80vh] rounded-lg bg-black"
              />
            ) : (
              <a
                href={api.publicShares.downloadUrl(token, previewFile.id)}
                download={previewFile.name}
                className="btn-press inline-flex items-center gap-2 rounded-lg bg-sky-600 px-4 py-2.5 text-sm font-medium text-white"
              >
                <Download className="w-4 h-4" />
                Download {previewFile.name}
              </a>
            )}
          </div>
        </div>
      )}
    </div>
  );
}
