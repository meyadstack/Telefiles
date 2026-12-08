import { useEffect, useRef, useState } from 'react';
import {
  Download,
  Eye,
  Folder,
  FolderInput,
  FolderPlus,
  Images,
  MoreHorizontal,
  Pencil,
  Share2,
  Trash2,
  Upload,
} from 'lucide-react';
import type { FileItem, FolderItem } from '../../../shared/types';
import { api } from '../lib/api';
import { entriesFromDataTransfer, entriesFromFileList, type UploadEntry } from '../lib/folderUpload';
import { formatBytes, formatCount, formatDate, formatFileLimit } from '../lib/format';
import { animateStaggerItems } from '../lib/motion';
import { FileTypeIcon } from './BrandMark';
import type { FilesLayout } from './HeaderBar';

interface FileBrowserProps {
  folders: FolderItem[];
  files: FileItem[];
  layout: FilesLayout;
  loading: boolean;
  isSearching: boolean;
  searchQuery: string;
  currentFolderName: string;
  maxFileSizeBytes: number;
  onOpenFolder: (folderId: string) => void;
  onOpenFolderGallery: (folderId: string) => void;
  onPreviewFile: (file: FileItem) => void;
  onRenameFolder: (folder: FolderItem) => void;
  onMoveFolder: (folder: FolderItem) => void;
  onShareFolder: (folder: FolderItem) => void;
  onDeleteFolder: (folder: FolderItem) => void;
  onRenameFile: (file: FileItem) => void;
  onMoveFile: (file: FileItem) => void;
  onShareFile: (file: FileItem) => void;
  onDeleteFile: (file: FileItem) => void;
  onNewFolder: () => void;
  onEntriesSelected: (entries: UploadEntry[]) => void;
}

interface MenuState {
  type: 'folder' | 'file';
  folder?: FolderItem;
  file?: FileItem;
  x: number;
  y: number;
}

export function FileBrowser({
  folders,
  files,
  layout,
  loading,
  isSearching,
  searchQuery,
  currentFolderName,
  maxFileSizeBytes,
  onOpenFolder,
  onOpenFolderGallery,
  onPreviewFile,
  onRenameFolder,
  onMoveFolder,
  onShareFolder,
  onDeleteFolder,
  onRenameFile,
  onMoveFile,
  onShareFile,
  onDeleteFile,
  onNewFolder,
  onEntriesSelected,
}: FileBrowserProps) {
  const [menu, setMenu] = useState<MenuState | null>(null);
  const [dragActive, setDragActive] = useState(false);
  const dragDepthRef = useRef(0);
  const emptyUploadRef = useRef<HTMLInputElement>(null);
  const containerRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (loading) return;
    const ctx = animateStaggerItems(containerRef.current, '[data-gsap-item]');
    return () => {
      ctx?.revert();
    };
  }, [loading, currentFolderName, layout, folders.length, files.length, searchQuery]);

  useEffect(() => {
    if (!menu) return;
    const close = () => setMenu(null);
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setMenu(null);
    };
    window.addEventListener('click', close);
    window.addEventListener('scroll', close, true);
    window.addEventListener('keydown', onKey);
    return () => {
      window.removeEventListener('click', close);
      window.removeEventListener('scroll', close, true);
      window.removeEventListener('keydown', onKey);
    };
  }, [menu]);

  function openContextMenu(
    e: React.MouseEvent,
    payload: { type: 'folder'; folder: FolderItem } | { type: 'file'; file: FileItem },
  ) {
    e.stopPropagation();
    const rect = (e.currentTarget as HTMLElement).getBoundingClientRect();
    const menuWidth = 188;
    const menuHeight = 200;
    const x = Math.min(rect.right - menuWidth, window.innerWidth - menuWidth - 12);
    const y =
      rect.bottom + menuHeight > window.innerHeight
        ? Math.max(12, rect.top - menuHeight)
        : rect.bottom + 6;
    setMenu({ ...payload, x: Math.max(12, x), y });
  }

  function handleDragEnter(e: React.DragEvent) {
    e.preventDefault();
    if (!e.dataTransfer.types.includes('Files')) return;
    dragDepthRef.current += 1;
    setDragActive(true);
  }

  function handleDragLeave(e: React.DragEvent) {
    e.preventDefault();
    dragDepthRef.current = Math.max(0, dragDepthRef.current - 1);
    if (dragDepthRef.current === 0) setDragActive(false);
  }

  function handleDragOver(e: React.DragEvent) {
    e.preventDefault();
  }

  async function handleDrop(e: React.DragEvent) {
    e.preventDefault();
    dragDepthRef.current = 0;
    setDragActive(false);
    const entries = await entriesFromDataTransfer(e.dataTransfer);
    if (entries.length > 0) {
      onEntriesSelected(entries);
    }
  }

  if (loading) {
    return (
      <div className="p-5 sm:p-6 space-y-6">
        <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-4 gap-3">
          {Array.from({ length: 4 }).map((_, i) => (
            <div key={i} className="h-16 rounded-xl border border-slate-200 bg-slate-50 animate-pulse" />
          ))}
        </div>
        <div className="space-y-2">
          {Array.from({ length: 5 }).map((_, i) => (
            <div key={i} className="h-12 rounded-lg bg-slate-50 animate-pulse" />
          ))}
        </div>
      </div>
    );
  }

  const isEmpty = folders.length === 0 && files.length === 0;

  return (
    <div
      ref={containerRef}
      className="relative flex-1 overflow-y-auto p-4 sm:p-6"
      onDragEnter={handleDragEnter}
      onDragLeave={handleDragLeave}
      onDragOver={handleDragOver}
      onDrop={handleDrop}
    >
      {/* Drag-and-drop overlay */}
      {dragActive && (
        <div className="fixed inset-0 lg:left-64 top-14 z-30 bg-sky-50/90 backdrop-blur-[2px] border-2 border-dashed border-sky-500 m-3 rounded-2xl flex flex-col items-center justify-center pointer-events-none">
          <div className="w-12 h-12 rounded-xl bg-sky-100 text-sky-700 flex items-center justify-center mb-3">
            <Upload className="w-6 h-6" />
          </div>
          <p className="text-base font-semibold text-slate-900">Drop files to upload</p>
          <p className="text-sm text-slate-600 mt-0.5">
            Uploading into {currentFolderName} · Max {formatFileLimit(maxFileSizeBytes)} per file
          </p>
        </div>
      )}

      {isSearching && (
        <div className="mb-4 flex items-center justify-between text-xs text-slate-500">
          <span>
            Search results for <strong className="text-slate-800">"{searchQuery}"</strong> —{' '}
            {formatCount(folders.length, 'folder')}, {formatCount(files.length, 'file')}
          </span>
        </div>
      )}

      {isEmpty ? (
        <div className="h-full min-h-[360px] flex flex-col items-center justify-center text-center px-4">
          <div className="w-12 h-12 rounded-xl border border-slate-200 bg-slate-50 text-slate-400 flex items-center justify-center mb-4">
            <Folder className="w-6 h-6" />
          </div>
          <h2 className="text-base font-semibold text-slate-900">
            {isSearching ? 'No matching files or folders' : `${currentFolderName} is empty`}
          </h2>
          <p className="mt-1.5 text-sm text-slate-500 max-w-sm">
            {isSearching
              ? 'Try another file name or clear your search query.'
              : `Drag and drop files anywhere here (up to ${formatFileLimit(maxFileSizeBytes)} per file), upload from your device, or create a folder.`}
          </p>
          {!isSearching && (
            <div className="mt-5 flex items-center gap-2.5">
              <button
                type="button"
                onClick={onNewFolder}
                className="btn-press inline-flex items-center gap-1.5 rounded-lg border border-slate-200 bg-white hover:bg-slate-50 px-3.5 py-2 text-sm font-medium text-slate-700 cursor-pointer"
              >
                <FolderPlus className="w-4 h-4 text-slate-500" />
                New Folder
              </button>
              <input
                ref={emptyUploadRef}
                type="file"
                multiple
                className="hidden"
                onChange={(e) => {
                  if (e.target.files && e.target.files.length > 0) {
                    onEntriesSelected(entriesFromFileList(e.target.files));
                    e.target.value = '';
                  }
                }}
              />
              <button
                type="button"
                onClick={() => emptyUploadRef.current?.click()}
                className="btn-press inline-flex items-center gap-1.5 rounded-lg bg-sky-600 hover:bg-sky-700 px-3.5 py-2 text-sm font-medium text-white cursor-pointer"
              >
                <Upload className="w-4 h-4" />
                Upload Files
              </button>
            </div>
          )}
        </div>
      ) : (
        <div className="space-y-7 max-w-7xl mx-auto">
          {/* Folders section */}
          {folders.length > 0 && (
            <section>
              <h2 className="text-xs font-semibold text-slate-500 mb-3">
                Folders ({folders.length})
              </h2>
              <div className="grid grid-cols-1 sm:grid-cols-2 md:grid-cols-3 xl:grid-cols-4 gap-3">
                {folders.map((folder) => (
                  <div
                    key={folder.id}
                    data-gsap-item
                    onClick={() => onOpenFolder(folder.id)}
                    className="group relative flex items-center justify-between gap-2 rounded-xl border border-slate-200 bg-white hover:border-sky-300 hover:bg-slate-50/60 px-3.5 py-3 cursor-pointer transition-colors duration-150"
                  >
                    <div className="flex items-center gap-3 min-w-0 flex-1">
                      <div className="w-9 h-9 rounded-lg bg-sky-50 text-sky-600 flex items-center justify-center shrink-0">
                        <Folder className="w-5 h-5" />
                      </div>
                      <div className="min-w-0">
                        <p className="text-sm font-medium text-slate-900 truncate">{folder.name}</p>
                        <p className="text-xs text-slate-500 tabular-nums truncate">
                          {formatCount(folder.fileCount, 'file')}
                          {folder.totalBytes > 0 ? ` · ${formatBytes(folder.totalBytes)}` : ''}
                        </p>
                      </div>
                    </div>

                    <div className="flex items-center gap-1 shrink-0">
                      {folder.mediaCount > 0 && (
                        <button
                          type="button"
                          title={`View ${folder.mediaCount} media items in Gallery`}
                          onClick={(e) => {
                            e.stopPropagation();
                            onOpenFolderGallery(folder.id);
                          }}
                          className="btn-press inline-flex items-center gap-1 rounded-md bg-slate-100 hover:bg-sky-100 hover:text-sky-700 px-2 py-1 text-[11px] font-medium text-slate-600 tabular-nums cursor-pointer"
                        >
                          <Images className="w-3 h-3" />
                          {folder.mediaCount}
                        </button>
                      )}
                      <button
                        type="button"
                        aria-label={`Actions for ${folder.name}`}
                        onClick={(e) => openContextMenu(e, { type: 'folder', folder })}
                        className="p-1.5 rounded-md text-slate-400 hover:text-slate-700 hover:bg-slate-200/70 cursor-pointer"
                      >
                        <MoreHorizontal className="w-4 h-4" />
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            </section>
          )}

          {/* Files section */}
          {files.length > 0 && (
            <section>
              <h2 className="text-xs font-semibold text-slate-500 mb-3">
                Files ({files.length})
              </h2>

              {layout === 'list' ? (
                <div className="rounded-xl border border-slate-200 bg-white overflow-hidden">
                  <div className="overflow-x-auto">
                    <table className="w-full text-left border-collapse">
                      <thead>
                        <tr className="border-b border-slate-200 bg-slate-50/80 text-xs font-medium text-slate-500">
                          <th className="py-2.5 pl-4 pr-3">Name</th>
                          <th className="py-2.5 px-3 hidden sm:table-cell w-28">Type</th>
                          <th className="py-2.5 px-3 w-28">Size</th>
                          <th className="py-2.5 px-3 hidden md:table-cell w-36">Uploaded</th>
                          <th className="py-2.5 pl-3 pr-4 text-right w-32">Actions</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-slate-100 text-sm">
                        {files.map((file) => (
                          <tr
                            key={file.id}
                            data-gsap-item
                            onClick={() => onPreviewFile(file)}
                            className="group hover:bg-slate-50/90 cursor-pointer transition-colors duration-100"
                          >
                            <td className="py-2.5 pl-4 pr-3">
                              <div className="flex items-center gap-3 min-w-0">
                                {file.mediaKind === 'image' ? (
                                  <img
                                    src={api.files.thumbnailUrl(file.id)}
                                    alt=""
                                    loading="lazy"
                                    className="w-9 h-9 rounded-md object-cover border border-slate-200 bg-slate-100 shrink-0"
                                  />
                                ) : (
                                  <div className="w-9 h-9 rounded-md border border-slate-200 bg-slate-50 flex items-center justify-center shrink-0">
                                    <FileTypeIcon kind={file.mediaKind} className="w-4 h-4" />
                                  </div>
                                )}
                                <span className="font-medium text-slate-900 truncate max-w-[240px] sm:max-w-[360px]">
                                  {file.name}
                                </span>
                              </div>
                            </td>
                            <td className="py-2.5 px-3 hidden sm:table-cell text-xs text-slate-500 capitalize">
                              {file.mediaKind}
                            </td>
                            <td className="py-2.5 px-3 text-xs text-slate-600 tabular-nums whitespace-nowrap">
                              {formatBytes(file.size)}
                            </td>
                            <td className="py-2.5 px-3 hidden md:table-cell text-xs text-slate-500 tabular-nums whitespace-nowrap">
                              {formatDate(file.createdAt)}
                            </td>
                            <td
                              className="py-2.5 pl-3 pr-4 text-right"
                              onClick={(e) => e.stopPropagation()}
                            >
                              <div className="inline-flex items-center gap-1">
                                <button
                                  type="button"
                                  title="Preview"
                                  aria-label={`Preview ${file.name}`}
                                  onClick={() => onPreviewFile(file)}
                                  className="btn-press p-1.5 rounded-md text-slate-500 hover:text-slate-900 hover:bg-slate-200/70 cursor-pointer"
                                >
                                  <Eye className="w-4 h-4" />
                                </button>
                                <button
                                  type="button"
                                  title="Share link"
                                  aria-label={`Share ${file.name}`}
                                  onClick={() => onShareFile(file)}
                                  className="btn-press p-1.5 rounded-md text-slate-500 hover:text-sky-700 hover:bg-sky-50 cursor-pointer"
                                >
                                  <Share2 className="w-4 h-4" />
                                </button>
                                <a
                                  href={api.files.downloadUrl(file.id)}
                                  download={file.name}
                                  title="Download original"
                                  aria-label={`Download ${file.name}`}
                                  className="btn-press p-1.5 rounded-md text-slate-500 hover:text-sky-700 hover:bg-sky-50 cursor-pointer"
                                >
                                  <Download className="w-4 h-4" />
                                </a>
                                <button
                                  type="button"
                                  aria-label={`More actions for ${file.name}`}
                                  onClick={(e) => openContextMenu(e, { type: 'file', file })}
                                  className="p-1.5 rounded-md text-slate-400 hover:text-slate-800 hover:bg-slate-200/70 cursor-pointer"
                                >
                                  <MoreHorizontal className="w-4 h-4" />
                                </button>
                              </div>
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                </div>
              ) : (
                <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 xl:grid-cols-5 gap-3.5">
                  {files.map((file) => (
                    <div
                      key={file.id}
                      data-gsap-item
                      onClick={() => onPreviewFile(file)}
                      className="media-tile group rounded-xl border border-slate-200 bg-white hover:border-sky-300 overflow-hidden cursor-pointer flex flex-col transition-colors duration-150"
                    >
                      <div className="aspect-[4/3] bg-slate-100 relative overflow-hidden flex items-center justify-center">
                        {file.mediaKind === 'image' ? (
                          <img
                            src={api.files.thumbnailUrl(file.id)}
                            alt={file.name}
                            loading="lazy"
                            className="media-tile-img w-full h-full object-cover"
                          />
                        ) : (
                          <FileTypeIcon kind={file.mediaKind} className="w-9 h-9" />
                        )}
                        <div
                          className="absolute top-2 right-2 flex items-center gap-1 opacity-100 sm:opacity-0 sm:group-hover:opacity-100 transition-opacity duration-150"
                          onClick={(e) => e.stopPropagation()}
                        >
                          <button
                            type="button"
                            title="Share link"
                            aria-label={`Share ${file.name}`}
                            onClick={() => onShareFile(file)}
                            className="btn-press p-1.5 rounded-lg bg-white/95 text-slate-700 hover:text-sky-700 shadow-xs border border-slate-200/80 cursor-pointer"
                          >
                            <Share2 className="w-3.5 h-3.5" />
                          </button>
                          <a
                            href={api.files.downloadUrl(file.id)}
                            download={file.name}
                            title="Download"
                            aria-label={`Download ${file.name}`}
                            className="btn-press p-1.5 rounded-lg bg-white/95 text-slate-700 hover:text-sky-700 shadow-xs border border-slate-200/80"
                          >
                            <Download className="w-3.5 h-3.5" />
                          </a>
                          <button
                            type="button"
                            aria-label={`More actions for ${file.name}`}
                            onClick={(e) => openContextMenu(e, { type: 'file', file })}
                            className="p-1.5 rounded-lg bg-white/95 text-slate-700 hover:text-slate-900 shadow-xs border border-slate-200/80 cursor-pointer"
                          >
                            <MoreHorizontal className="w-3.5 h-3.5" />
                          </button>
                        </div>
                      </div>
                      <div className="p-2.5 flex-1 flex flex-col justify-between">
                        <p className="text-xs font-medium text-slate-900 truncate" title={file.name}>
                          {file.name}
                        </p>
                        <p className="mt-1 text-[11px] text-slate-500 tabular-nums">
                          {formatBytes(file.size)} · {formatDate(file.createdAt)}
                        </p>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </section>
          )}
        </div>
      )}

      {/* Fixed-position popover menu so overflow containers never clip it */}
      {menu && (
        <div
          className="popover-enter fixed z-50 w-48 rounded-xl border border-slate-200 bg-white shadow-[0_10px_30px_rgba(15,23,42,0.12)] py-1.5 text-sm"
          style={{ left: `${menu.x}px`, top: `${menu.y}px` }}
          onClick={(e) => e.stopPropagation()}
        >
          {menu.type === 'folder' && menu.folder && (
            <>
              <button
                type="button"
                onClick={() => {
                  const target = menu.folder!;
                  setMenu(null);
                  onOpenFolderGallery(target.id);
                }}
                className="w-full flex items-center gap-2.5 px-3 py-1.5 text-slate-700 hover:bg-slate-100 cursor-pointer"
              >
                <Images className="w-4 h-4 text-sky-600" />
                Open in Gallery
              </button>
              <button
                type="button"
                onClick={() => {
                  const target = menu.folder!;
                  setMenu(null);
                  onShareFolder(target);
                }}
                className="w-full flex items-center gap-2.5 px-3 py-1.5 text-slate-700 hover:bg-slate-100 cursor-pointer"
              >
                <Share2 className="w-4 h-4 text-sky-600" />
                Share folder
              </button>
              <button
                type="button"
                onClick={() => {
                  const target = menu.folder!;
                  setMenu(null);
                  onRenameFolder(target);
                }}
                className="w-full flex items-center gap-2.5 px-3 py-1.5 text-slate-700 hover:bg-slate-100 cursor-pointer"
              >
                <Pencil className="w-4 h-4 text-slate-400" />
                Rename
              </button>
              <button
                type="button"
                onClick={() => {
                  const target = menu.folder!;
                  setMenu(null);
                  onMoveFolder(target);
                }}
                className="w-full flex items-center gap-2.5 px-3 py-1.5 text-slate-700 hover:bg-slate-100 cursor-pointer"
              >
                <FolderInput className="w-4 h-4 text-slate-400" />
                Move to folder
              </button>
              <div className="my-1 border-t border-slate-100" />
              <button
                type="button"
                onClick={() => {
                  const target = menu.folder!;
                  setMenu(null);
                  onDeleteFolder(target);
                }}
                className="w-full flex items-center gap-2.5 px-3 py-1.5 text-red-600 hover:bg-red-50 cursor-pointer"
              >
                <Trash2 className="w-4 h-4" />
                Delete folder
              </button>
            </>
          )}

          {menu.type === 'file' && menu.file && (
            <>
              <button
                type="button"
                onClick={() => {
                  const target = menu.file!;
                  setMenu(null);
                  onPreviewFile(target);
                }}
                className="w-full flex items-center gap-2.5 px-3 py-1.5 text-slate-700 hover:bg-slate-100 cursor-pointer"
              >
                <Eye className="w-4 h-4 text-slate-400" />
                Preview
              </button>
              <a
                href={api.files.downloadUrl(menu.file.id)}
                download={menu.file.name}
                onClick={() => setMenu(null)}
                className="w-full flex items-center gap-2.5 px-3 py-1.5 text-slate-700 hover:bg-slate-100 cursor-pointer"
              >
                <Download className="w-4 h-4 text-sky-600" />
                Download
              </a>
              <button
                type="button"
                onClick={() => {
                  const target = menu.file!;
                  setMenu(null);
                  onShareFile(target);
                }}
                className="w-full flex items-center gap-2.5 px-3 py-1.5 text-slate-700 hover:bg-slate-100 cursor-pointer"
              >
                <Share2 className="w-4 h-4 text-sky-600" />
                Share link
              </button>
              <button
                type="button"
                onClick={() => {
                  const target = menu.file!;
                  setMenu(null);
                  onRenameFile(target);
                }}
                className="w-full flex items-center gap-2.5 px-3 py-1.5 text-slate-700 hover:bg-slate-100 cursor-pointer"
              >
                <Pencil className="w-4 h-4 text-slate-400" />
                Rename
              </button>
              <button
                type="button"
                onClick={() => {
                  const target = menu.file!;
                  setMenu(null);
                  onMoveFile(target);
                }}
                className="w-full flex items-center gap-2.5 px-3 py-1.5 text-slate-700 hover:bg-slate-100 cursor-pointer"
              >
                <FolderInput className="w-4 h-4 text-slate-400" />
                Move to folder
              </button>
              <div className="my-1 border-t border-slate-100" />
              <button
                type="button"
                onClick={() => {
                  const target = menu.file!;
                  setMenu(null);
                  onDeleteFile(target);
                }}
                className="w-full flex items-center gap-2.5 px-3 py-1.5 text-red-600 hover:bg-red-50 cursor-pointer"
              >
                <Trash2 className="w-4 h-4" />
                Delete file
              </button>
            </>
          )}
        </div>
      )}
    </div>
  );
}
