import { useEffect, useRef, useState } from 'react';
import {
  Download,
  Film,
  Folder,
  FolderPlus,
  Image as ImageIcon,
  Images,
  Play,
  Share2,
  Upload,
} from 'lucide-react';
import type { FileItem, GalleryFolderSummary } from '../../../shared/types';
import { api } from '../lib/api';
import { entriesFromFileList, type UploadEntry } from '../lib/folderUpload';
import { formatBytes, formatCount, formatDate } from '../lib/format';
import { animateStaggerItems } from '../lib/motion';

interface GalleryViewProps {
  currentFolderName: string;
  subfolders: GalleryFolderSummary[];
  media: FileItem[];
  loading: boolean;
  onOpenFolder: (folderId: string) => void;
  onOpenLightbox: (file: FileItem, list: FileItem[]) => void;
  onShareFile: (file: FileItem) => void;
  onNewFolder: () => void;
  onEntriesSelected: (entries: UploadEntry[]) => void;
}

type MediaFilter = 'all' | 'image' | 'video';

export function GalleryView({
  currentFolderName,
  subfolders,
  media,
  loading,
  onOpenFolder,
  onOpenLightbox,
  onShareFile,
  onNewFolder,
  onEntriesSelected,
}: GalleryViewProps) {
  const [filter, setFilter] = useState<MediaFilter>('all');
  const uploadInputRef = useRef<HTMLInputElement>(null);
  const galleryContainerRef = useRef<HTMLDivElement>(null);

  const imageCount = media.filter((m) => m.mediaKind === 'image').length;
  const videoCount = media.filter((m) => m.mediaKind === 'video').length;
  const filteredMedia =
    filter === 'all' ? media : media.filter((m) => m.mediaKind === filter);

  useEffect(() => {
    if (loading) return;
    const ctx = animateStaggerItems(galleryContainerRef.current, '[data-gsap-gallery]');
    return () => {
      ctx?.revert();
    };
  }, [loading, currentFolderName, filter, subfolders.length, filteredMedia.length]);

  if (loading) {
    return (
      <div className="p-5 sm:p-6 space-y-6">
        <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-4 gap-4">
          {Array.from({ length: 4 }).map((_, i) => (
            <div key={i} className="aspect-[4/3] rounded-xl bg-slate-100 animate-pulse" />
          ))}
        </div>
        <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 xl:grid-cols-5 gap-3">
          {Array.from({ length: 8 }).map((_, i) => (
            <div key={i} className="aspect-square rounded-xl bg-slate-100 animate-pulse" />
          ))}
        </div>
      </div>
    );
  }

  const isEmpty = subfolders.length === 0 && media.length === 0;

  return (
    <div ref={galleryContainerRef} className="flex-1 overflow-y-auto p-4 sm:p-6">
      <div className="max-w-7xl mx-auto space-y-8">
        {/* Gallery folder header */}
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h1 className="text-lg font-semibold text-slate-900">{currentFolderName} Gallery</h1>
            <p className="text-xs text-slate-500 mt-0.5 tabular-nums">
              {formatCount(subfolders.length, 'folder album')} · {formatCount(media.length, 'media item')} directly in this folder
            </p>
          </div>

          {media.length > 0 && (
            <div className="inline-flex items-center rounded-lg border border-slate-200 bg-slate-50 p-0.5 text-xs font-medium">
              <button
                type="button"
                onClick={() => setFilter('all')}
                className={`px-2.5 py-1 rounded-md cursor-pointer tabular-nums ${
                  filter === 'all' ? 'bg-white text-slate-900 shadow-xs' : 'text-slate-600 hover:text-slate-900'
                }`}
              >
                All ({media.length})
              </button>
              <button
                type="button"
                onClick={() => setFilter('image')}
                className={`px-2.5 py-1 rounded-md cursor-pointer tabular-nums ${
                  filter === 'image' ? 'bg-white text-slate-900 shadow-xs' : 'text-slate-600 hover:text-slate-900'
                }`}
              >
                Photos ({imageCount})
              </button>
              <button
                type="button"
                onClick={() => setFilter('video')}
                className={`px-2.5 py-1 rounded-md cursor-pointer tabular-nums ${
                  filter === 'video' ? 'bg-white text-slate-900 shadow-xs' : 'text-slate-600 hover:text-slate-900'
                }`}
              >
                Videos ({videoCount})
              </button>
            </div>
          )}
        </div>

        {isEmpty ? (
          <div className="min-h-[340px] flex flex-col items-center justify-center text-center px-4">
            <div className="w-12 h-12 rounded-xl border border-slate-200 bg-slate-50 text-slate-400 flex items-center justify-center mb-4">
              <Images className="w-6 h-6" />
            </div>
            <h2 className="text-base font-semibold text-slate-900">No photos or videos in {currentFolderName}</h2>
            <p className="mt-1.5 text-sm text-slate-500 max-w-sm">
              Upload images or videos here, or organize albums using folders to browse your media folder-wise.
            </p>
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
                ref={uploadInputRef}
                type="file"
                accept="image/*,video/*"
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
                onClick={() => uploadInputRef.current?.click()}
                className="btn-press inline-flex items-center gap-1.5 rounded-lg bg-sky-600 hover:bg-sky-700 px-3.5 py-2 text-sm font-medium text-white cursor-pointer"
              >
                <Upload className="w-4 h-4" />
                Upload Media
              </button>
            </div>
          </div>
        ) : (
          <>
            {/* Subfolder Albums */}
            {subfolders.length > 0 && (
              <section>
                <h2 className="text-xs font-semibold text-slate-500 mb-3">
                  Folder Albums ({subfolders.length})
                </h2>
                <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4 gap-4">
                  {subfolders.map((album) => {
                    const covers = album.previewFiles;
                    return (
                      <button
                        key={album.id}
                        data-gsap-gallery
                        type="button"
                        onClick={() => onOpenFolder(album.id)}
                        className="media-tile group text-left rounded-xl border border-slate-200 bg-white hover:border-sky-300 overflow-hidden cursor-pointer transition-colors duration-150"
                      >
                        <div className="aspect-[16/10] bg-slate-100 relative overflow-hidden">
                          {covers.length === 0 ? (
                            <div className="w-full h-full flex flex-col items-center justify-center text-slate-400">
                              <Folder className="w-8 h-8 mb-1 text-slate-300" />
                              <span className="text-xs">No media yet</span>
                            </div>
                          ) : covers.length === 1 ? (
                            <AlbumTile file={covers[0]!} />
                          ) : covers.length === 2 ? (
                            <div className="grid grid-cols-2 gap-0.5 w-full h-full bg-white">
                              <AlbumTile file={covers[0]!} />
                              <AlbumTile file={covers[1]!} />
                            </div>
                          ) : covers.length === 3 ? (
                            <div className="grid grid-cols-2 grid-rows-2 gap-0.5 w-full h-full bg-white">
                              <div className="row-span-2 overflow-hidden">
                                <AlbumTile file={covers[0]!} />
                              </div>
                              <div className="overflow-hidden">
                                <AlbumTile file={covers[1]!} />
                              </div>
                              <div className="overflow-hidden">
                                <AlbumTile file={covers[2]!} />
                              </div>
                            </div>
                          ) : (
                            <div className="grid grid-cols-2 grid-rows-2 gap-0.5 w-full h-full bg-white">
                              {covers.slice(0, 4).map((preview) => (
                                <div key={preview.id} className="overflow-hidden">
                                  <AlbumTile file={preview} />
                                </div>
                              ))}
                            </div>
                          )}
                          <span className="absolute bottom-2 right-2 rounded-md bg-slate-900/75 text-white px-2 py-0.5 text-[11px] font-medium tabular-nums">
                            {formatCount(album.mediaCount, 'item')}
                          </span>
                        </div>
                        <div className="px-3.5 py-2.5 flex items-center justify-between gap-2">
                          <div className="min-w-0">
                            <p className="text-sm font-medium text-slate-900 truncate">{album.name}</p>
                            <p className="text-xs text-slate-500 tabular-nums">
                              {album.subfolderCount > 0 ? `${formatCount(album.subfolderCount, 'subfolder')} · ` : ''}
                              {formatBytes(album.totalBytes)}
                            </p>
                          </div>
                          <Folder className="w-4 h-4 text-sky-600 shrink-0" />
                        </div>
                      </button>
                    );
                  })}
                </div>
              </section>
            )}

            {/* Current folder media grid */}
            <section>
              <h2 className="text-xs font-semibold text-slate-500 mb-3">
                Media in {currentFolderName} ({filteredMedia.length})
              </h2>

              {filteredMedia.length === 0 ? (
                <div className="rounded-xl border border-dashed border-slate-200 bg-slate-50/70 py-10 text-center">
                  <p className="text-sm text-slate-500">
                    {media.length === 0
                      ? 'Open a folder album above or upload photos & videos directly into this folder.'
                      : `No ${filter === 'image' ? 'photos' : 'videos'} in this folder.`}
                  </p>
                </div>
              ) : (
                <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 xl:grid-cols-5 gap-3">
                  {filteredMedia.map((item) => (
                    <div
                      key={item.id}
                      data-gsap-gallery
                      onClick={() => onOpenLightbox(item, filteredMedia)}
                      className="media-tile group relative aspect-square rounded-xl overflow-hidden border border-slate-200 bg-slate-100 cursor-pointer"
                    >
                      {item.mediaKind === 'image' ? (
                        <img
                          src={api.files.thumbnailUrl(item.id)}
                          alt={item.name}
                          loading="lazy"
                          className="media-tile-img w-full h-full object-cover"
                        />
                      ) : (
                        <div className="w-full h-full bg-slate-900 flex flex-col items-center justify-center text-white relative">
                          <div className="w-11 h-11 rounded-full bg-white/15 border border-white/25 flex items-center justify-center">
                            <Play className="w-5 h-5 fill-white text-white ml-0.5" />
                          </div>
                          <span className="mt-2 px-2 text-xs text-slate-300 truncate max-w-full">
                            {item.name}
                          </span>
                        </div>
                      )}

                      {/* Video indicator pill */}
                      {item.mediaKind === 'video' && (
                        <span className="absolute top-2 left-2 inline-flex items-center gap-1 rounded-md bg-slate-900/75 text-white px-1.5 py-0.5 text-[10px] font-medium">
                          <Film className="w-3 h-3" />
                          Video
                        </span>
                      )}

                      {/* Quick share + download buttons */}
                      <div
                        className="absolute top-2 right-2 flex items-center gap-1 opacity-100 sm:opacity-0 sm:group-hover:opacity-100 transition-opacity duration-150"
                        onClick={(e) => e.stopPropagation()}
                      >
                        <button
                          type="button"
                          onClick={() => onShareFile(item)}
                          title={`Share ${item.name}`}
                          aria-label={`Share ${item.name}`}
                          className="btn-press p-1.5 rounded-lg bg-slate-900/75 hover:bg-sky-600 text-white cursor-pointer"
                        >
                          <Share2 className="w-3.5 h-3.5" />
                        </button>
                        <a
                          href={api.files.downloadUrl(item.id)}
                          download={item.name}
                          title={`Download ${item.name}`}
                          aria-label={`Download ${item.name}`}
                          className="btn-press p-1.5 rounded-lg bg-slate-900/75 hover:bg-sky-600 text-white"
                        >
                          <Download className="w-3.5 h-3.5" />
                        </a>
                      </div>

                      {/* Bottom filename caption on hover */}
                      <div className="absolute inset-x-0 bottom-0 bg-gradient-to-t from-slate-950/80 via-slate-950/35 to-transparent px-2.5 pt-6 pb-2 opacity-0 group-hover:opacity-100 transition-opacity duration-150 pointer-events-none">
                        <p className="text-xs font-medium text-white truncate">{item.name}</p>
                        <p className="text-[10px] text-slate-200 tabular-nums">
                          {formatBytes(item.size)} · {formatDate(item.createdAt)}
                        </p>
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </section>
          </>
        )}
      </div>
    </div>
  );
}

function AlbumTile({ file }: { file: FileItem }) {
  if (file.mediaKind === 'image') {
    return (
      <img
        src={api.files.thumbnailUrl(file.id)}
        alt=""
        loading="lazy"
        className="media-tile-img w-full h-full object-cover"
      />
    );
  }
  return (
    <div className="w-full h-full bg-slate-800 flex items-center justify-center text-slate-200">
      {file.mediaKind === 'video' ? <Play className="w-5 h-5 fill-current" /> : <ImageIcon className="w-5 h-5" />}
    </div>
  );
}
