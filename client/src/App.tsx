import { useCallback, useEffect, useState } from 'react';
import { Loader2, Search, X } from 'lucide-react';
import { Toaster, toast } from 'sonner';
import type {
  BreadcrumbItem,
  FileItem,
  FolderItem,
  GalleryFolderSummary,
  StorageStats,
  UserProfile,
} from '../../shared/types';
import { api, ApiError } from './lib/api';
import type { UploadEntry } from './lib/folderUpload';
import { formatBytes, formatFileLimit } from './lib/format';
import { AuthScreen } from './components/AuthScreen';
import { Sidebar, type ActiveSection } from './components/Sidebar';
import { HeaderBar, type FilesLayout } from './components/HeaderBar';
import { FileBrowser } from './components/FileBrowser';
import { GalleryView } from './components/GalleryView';
import { PreviewModal } from './components/PreviewModal';
import { UploadDrawer, type UploadJob } from './components/UploadDrawer';
import { ConfirmDeleteModal, MoveModal, NamePromptModal } from './components/Modals';
import { ShareModal } from './components/ShareModal';
import { PublicSharePage } from './components/PublicSharePage';

const EMPTY_STATS: StorageStats = {
  totalFiles: 0,
  totalFolders: 0,
  totalBytes: 0,
  imageCount: 0,
  videoCount: 0,
};

type ActiveModal =
  | { type: 'create-folder'; parentId: string | null }
  | { type: 'rename-folder'; folder: FolderItem }
  | { type: 'move-folder'; folder: FolderItem }
  | { type: 'delete-folder'; folder: FolderItem }
  | { type: 'rename-file'; file: FileItem }
  | { type: 'move-file'; file: FileItem }
  | { type: 'delete-file'; file: FileItem }
  | { type: 'share'; targetType: 'file' | 'folder'; targetId: string; targetName: string }
  | null;

function getPublicShareTokenFromPath(): string | null {
  const match = /^\/s\/([A-Za-z0-9_-]+)\/?$/.exec(window.location.pathname);
  return match ? match[1]! : null;
}

export function App() {
  const publicShareToken = getPublicShareTokenFromPath();
  if (publicShareToken) {
    return <PublicSharePage token={publicShareToken} />;
  }
  return <AuthenticatedApp />;
}

function AuthenticatedApp() {
  const [authChecking, setAuthChecking] = useState(true);
  const [user, setUser] = useState<UserProfile | null>(null);
  const [stats, setStats] = useState<StorageStats>(EMPTY_STATS);

  const [activeSection, setActiveSection] = useState<ActiveSection>('files');
  const [filesLayout, setFilesLayout] = useState<FilesLayout>('list');
  const [currentFolderId, setCurrentFolderId] = useState<string | null>(null);
  const [searchQuery, setSearchQuery] = useState('');
  const [debouncedSearch, setDebouncedSearch] = useState('');
  const [mobileSidebarOpen, setMobileSidebarOpen] = useState(false);

  // Loaded data
  const [allFolders, setAllFolders] = useState<FolderItem[]>([]);
  const [breadcrumbs, setBreadcrumbs] = useState<BreadcrumbItem[]>([{ id: null, name: 'My Drive' }]);
  const [folders, setFolders] = useState<FolderItem[]>([]);
  const [files, setFiles] = useState<FileItem[]>([]);
  const [gallerySubfolders, setGallerySubfolders] = useState<GalleryFolderSummary[]>([]);
  const [galleryMedia, setGalleryMedia] = useState<FileItem[]>([]);
  const [viewLoading, setViewLoading] = useState(false);

  // Overlays & jobs
  const [modal, setModal] = useState<ActiveModal>(null);
  const [previewState, setPreviewState] = useState<{ file: FileItem; list: FileItem[] } | null>(null);
  const [uploadJobs, setUploadJobs] = useState<UploadJob[]>([]);

  // Initial session check
  useEffect(() => {
    api.auth
      .me()
      .then((res) => {
        setUser(res.user);
        setStats(res.stats);
      })
      .catch(() => {
        setUser(null);
      })
      .finally(() => setAuthChecking(false));
  }, []);

  // Debounce search input
  useEffect(() => {
    const t = setTimeout(() => setDebouncedSearch(searchQuery.trim()), 200);
    return () => clearTimeout(t);
  }, [searchQuery]);

  const handleApiError = useCallback((err: unknown, fallback: string) => {
    if (err instanceof ApiError && err.status === 401) {
      setUser(null);
      toast.error('Session expired. Please sign in again.');
      return;
    }
    toast.error(err instanceof Error ? err.message : fallback);
  }, []);

  const refreshTree = useCallback(async () => {
    try {
      const res = await api.folders.tree();
      setAllFolders(res.folders);
      setStats(res.stats);
    } catch (err) {
      handleApiError(err, 'Failed to load folder tree');
    }
  }, [handleApiError]);

  const refreshCurrentView = useCallback(async () => {
    if (!user) return;
    setViewLoading(true);
    try {
      if (activeSection === 'files') {
        const res = await api.folders.contents(currentFolderId, debouncedSearch);
        setBreadcrumbs(res.breadcrumbs);
        setFolders(res.folders);
        setFiles(res.files);
        setStats(res.stats);
      } else {
        const res = await api.folders.gallery(currentFolderId);
        setBreadcrumbs(res.breadcrumbs);
        setGallerySubfolders(res.subfolders);
        setGalleryMedia(res.media);
        setAllFolders(res.allFolders);
      }
    } catch (err) {
      if (err instanceof ApiError && err.status === 404 && currentFolderId !== null) {
        setCurrentFolderId(null);
        return;
      }
      handleApiError(err, 'Failed to load folder contents');
    } finally {
      setViewLoading(false);
    }
  }, [user, activeSection, currentFolderId, debouncedSearch, handleApiError]);

  useEffect(() => {
    if (!user) return;
    void refreshTree();
  }, [user, refreshTree]);

  useEffect(() => {
    if (!user) return;
    void refreshCurrentView();
  }, [user, refreshCurrentView]);

  async function refreshAll() {
    await Promise.all([refreshTree(), refreshCurrentView()]);
  }

  async function handleLogout() {
    try {
      await api.auth.logout();
    } catch {
      // clear client state regardless
    }
    setUser(null);
    setStats(EMPTY_STATS);
    setAllFolders([]);
    setFolders([]);
    setFiles([]);
    setGallerySubfolders([]);
    setGalleryMedia([]);
    setCurrentFolderId(null);
    setSearchQuery('');
    setUploadJobs([]);
    toast.success('Signed out');
  }

  async function ensureNestedFolderPath(
    baseFolderId: string | null,
    segments: string[],
    cache: Map<string, string>,
    knownFolders: FolderItem[],
  ): Promise<string | null> {
    let parentId = baseFolderId;
    let pathKey = baseFolderId ?? '__root__';

    for (const seg of segments) {
      const cleanName = seg.trim();
      if (!cleanName) continue;
      pathKey = `${pathKey}/${cleanName.toLowerCase()}`;

      const cached = cache.get(pathKey);
      if (cached) {
        parentId = cached;
        continue;
      }

      const existing = knownFolders.find(
        (f) => f.parentId === parentId && f.name.toLowerCase() === cleanName.toLowerCase(),
      );
      if (existing) {
        cache.set(pathKey, existing.id);
        parentId = existing.id;
        continue;
      }

      try {
        const created = await api.folders.create(cleanName, parentId);
        knownFolders.push(created.folder);
        cache.set(pathKey, created.folder.id);
        parentId = created.folder.id;
      } catch (err) {
        // Handle race/existing folder by re-fetching tree once
        if (err instanceof ApiError && err.status === 409) {
          const tree = await api.folders.tree();
          const found = tree.folders.find(
            (f) => f.parentId === parentId && f.name.toLowerCase() === cleanName.toLowerCase(),
          );
          if (found) {
            knownFolders.push(found);
            cache.set(pathKey, found.id);
            parentId = found.id;
            continue;
          }
        }
        throw err;
      }
    }

    return parentId;
  }

  async function handleEntriesSelected(entries: UploadEntry[]) {
    if (entries.length === 0 || !user) return;

    const baseFolderId = currentFolderId;
    const baseFolderName = breadcrumbs[breadcrumbs.length - 1]?.name || 'My Drive';
    const maxBytes = user.maxFileSizeBytes;
    const limitLabel = formatFileLimit(maxBytes);

    const validEntries: UploadEntry[] = [];
    const newJobs: UploadJob[] = [];

    for (const entry of entries) {
      const displayFolder =
        entry.relativeFolders.length > 0
          ? `${baseFolderName} / ${entry.relativeFolders.join(' / ')}`
          : baseFolderName;

      if (entry.file.size > maxBytes) {
        const upgradeNote = user.isPremium ? '' : ' (4 GB with Telegram Premium)';
        const reason = `Exceeds Telegram's ${limitLabel} per-file limit (${formatBytes(entry.file.size)})${upgradeNote}`;
        newJobs.push({
          id: `${Date.now()}-${Math.random().toString(36).slice(2)}`,
          fileName: entry.file.name,
          size: entry.file.size,
          folderName: displayFolder,
          progress: 0,
          status: 'error',
          error: reason,
        });
        toast.error(`"${entry.file.name}" is too large — ${reason}`);
      } else {
        validEntries.push(entry);
        newJobs.push({
          id: `${Date.now()}-${Math.random().toString(36).slice(2)}`,
          fileName: entry.file.name,
          size: entry.file.size,
          folderName: displayFolder,
          progress: 0,
          status: 'uploading',
        });
      }
    }

    setUploadJobs((prev) => [...newJobs, ...prev]);
    if (validEntries.length === 0) return;

    const folderCache = new Map<string, string>();
    const knownFolders = [...allFolders];
    const uploadableJobs = newJobs.filter((j) => j.status === 'uploading');
    let succeeded = 0;

    for (let i = 0; i < validEntries.length; i++) {
      const entry = validEntries[i]!;
      const job = uploadableJobs[i]!;
      try {
        const targetFolderId =
          entry.relativeFolders.length > 0
            ? await ensureNestedFolderPath(baseFolderId, entry.relativeFolders, folderCache, knownFolders)
            : baseFolderId;

        const res = await api.files.uploadSingle(entry.file, targetFolderId, (pct) => {
          setUploadJobs((prev) =>
            prev.map((j) => (j.id === job.id ? { ...j, progress: pct } : j)),
          );
        });
        setStats(res.stats);
        succeeded += 1;
        setUploadJobs((prev) =>
          prev.map((j) => (j.id === job.id ? { ...j, progress: 100, status: 'done' } : j)),
        );
      } catch (err) {
        const msg = err instanceof Error ? err.message : 'Upload failed';
        setUploadJobs((prev) =>
          prev.map((j) => (j.id === job.id ? { ...j, status: 'error', error: msg } : j)),
        );
        toast.error(`Failed to upload ${entry.file.name}: ${msg}`);
      }
    }

    if (succeeded > 0) {
      toast.success(
        succeeded === 1
          ? `Uploaded ${validEntries[0]?.file.name} to ${baseFolderName}`
          : `Uploaded ${succeeded} files${folderCache.size > 0 ? ' with folders' : ''} to ${baseFolderName}`,
      );
      await refreshAll();
    }
  }

  if (authChecking) {
    return (
      <div className="min-h-screen bg-white flex items-center justify-center">
        <div className="flex items-center gap-2.5 text-sm text-slate-500">
          <Loader2 className="w-4 h-4 animate-spin text-sky-600" />
          Loading Telefiles...
        </div>
      </div>
    );
  }

  if (!user) {
    return (
      <>
        <Toaster position="bottom-center" richColors />
        <AuthScreen
          onAuthenticated={(loggedInUser, initialStats) => {
            setUser(loggedInUser);
            setStats(initialStats);
            setCurrentFolderId(null);
            setActiveSection('files');
          }}
        />
      </>
    );
  }

  const currentFolderName = breadcrumbs[breadcrumbs.length - 1]?.name || 'My Drive';

  return (
    <div className="h-screen w-screen overflow-hidden flex bg-white text-slate-900">
      <Toaster position="bottom-center" richColors />

      <Sidebar
        user={user}
        stats={stats}
        allFolders={allFolders}
        activeSection={activeSection}
        currentFolderId={currentFolderId}
        mobileOpen={mobileSidebarOpen}
        onCloseMobile={() => setMobileSidebarOpen(false)}
        onSelectSection={(section) => {
          setActiveSection(section);
          setSearchQuery('');
        }}
        onSelectFolder={(folderId) => {
          setCurrentFolderId(folderId);
          setSearchQuery('');
        }}
        onCreateRootFolder={() => setModal({ type: 'create-folder', parentId: null })}
        onLogout={handleLogout}
      />

      <div className="flex-1 min-w-0 flex flex-col h-full bg-white">
        <HeaderBar
          breadcrumbs={breadcrumbs}
          activeSection={activeSection}
          filesLayout={filesLayout}
          searchQuery={searchQuery}
          onOpenMobileSidebar={() => setMobileSidebarOpen(true)}
          onNavigateFolder={(folderId) => {
            setCurrentFolderId(folderId);
            setSearchQuery('');
          }}
          onChangeSection={(section) => {
            setActiveSection(section);
            setSearchQuery('');
          }}
          onChangeLayout={setFilesLayout}
          onSearchChange={setSearchQuery}
          onNewFolder={() => setModal({ type: 'create-folder', parentId: currentFolderId })}
          onEntriesSelected={handleEntriesSelected}
        />

        {/* Mobile search input */}
        {activeSection === 'files' && (
          <div className="md:hidden px-3 py-2 border-b border-slate-100 bg-slate-50/70">
            <div className="relative">
              <Search className="w-4 h-4 text-slate-400 absolute left-2.5 top-1/2 -translate-y-1/2 pointer-events-none" />
              <input
                type="text"
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                placeholder="Search files & folders..."
                className="w-full rounded-lg border border-slate-200 bg-white pl-8 pr-7 py-1.5 text-sm text-slate-900 placeholder:text-slate-400 focus:border-sky-600 focus:outline-none"
              />
              {searchQuery && (
                <button
                  type="button"
                  onClick={() => setSearchQuery('')}
                  aria-label="Clear search"
                  className="absolute right-2 top-1/2 -translate-y-1/2 text-slate-400"
                >
                  <X className="w-3.5 h-3.5" />
                </button>
              )}
            </div>
          </div>
        )}

        {activeSection === 'files' ? (
          <FileBrowser
            folders={folders}
            files={files}
            layout={filesLayout}
            loading={viewLoading}
            isSearching={Boolean(debouncedSearch)}
            searchQuery={debouncedSearch}
            currentFolderName={currentFolderName}
            maxFileSizeBytes={user.maxFileSizeBytes}
            onOpenFolder={(folderId) => {
              setCurrentFolderId(folderId);
              setSearchQuery('');
            }}
            onOpenFolderGallery={(folderId) => {
              setCurrentFolderId(folderId);
              setSearchQuery('');
              setActiveSection('gallery');
            }}
            onPreviewFile={(file) => setPreviewState({ file, list: files })}
            onRenameFolder={(folder) => setModal({ type: 'rename-folder', folder })}
            onMoveFolder={(folder) => setModal({ type: 'move-folder', folder })}
            onShareFolder={(folder) =>
              setModal({ type: 'share', targetType: 'folder', targetId: folder.id, targetName: folder.name })
            }
            onDeleteFolder={(folder) => setModal({ type: 'delete-folder', folder })}
            onRenameFile={(file) => setModal({ type: 'rename-file', file })}
            onMoveFile={(file) => setModal({ type: 'move-file', file })}
            onShareFile={(file) =>
              setModal({ type: 'share', targetType: 'file', targetId: file.id, targetName: file.name })
            }
            onDeleteFile={(file) => setModal({ type: 'delete-file', file })}
            onNewFolder={() => setModal({ type: 'create-folder', parentId: currentFolderId })}
            onEntriesSelected={handleEntriesSelected}
          />
        ) : (
          <GalleryView
            currentFolderName={currentFolderName}
            subfolders={gallerySubfolders}
            media={galleryMedia}
            loading={viewLoading}
            onOpenFolder={(folderId) => setCurrentFolderId(folderId)}
            onOpenLightbox={(file, list) => setPreviewState({ file, list })}
            onShareFile={(file) =>
              setModal({ type: 'share', targetType: 'file', targetId: file.id, targetName: file.name })
            }
            onNewFolder={() => setModal({ type: 'create-folder', parentId: currentFolderId })}
            onEntriesSelected={handleEntriesSelected}
          />
        )}
      </div>

      {/* Preview / Lightbox Modal */}
      <PreviewModal
        file={previewState?.file ?? null}
        items={previewState?.list ?? []}
        onClose={() => setPreviewState(null)}
        onSelectFile={(nextFile) =>
          setPreviewState((prev) => (prev ? { ...prev, file: nextFile } : null))
        }
        onShareFile={(file) =>
          setModal({ type: 'share', targetType: 'file', targetId: file.id, targetName: file.name })
        }
      />

      {/* Upload Queue Drawer */}
      <UploadDrawer
        jobs={uploadJobs}
        onClearDone={() => setUploadJobs((prev) => prev.filter((j) => j.status === 'uploading'))}
      />

      {/* Action Modals */}
      {modal?.type === 'create-folder' && (
        <NamePromptModal
          title="New folder"
          label="Folder name"
          placeholder="e.g. Photos 2026, Receipts, Projects"
          submitLabel="Create folder"
          onClose={() => setModal(null)}
          onSubmit={async (name) => {
            await api.folders.create(name, modal.parentId);
            toast.success(`Folder "${name}" created`);
            await refreshAll();
          }}
        />
      )}

      {modal?.type === 'rename-folder' && (
        <NamePromptModal
          title="Rename folder"
          label="New folder name"
          initialValue={modal.folder.name}
          submitLabel="Save name"
          onClose={() => setModal(null)}
          onSubmit={async (name) => {
            await api.folders.update(modal.folder.id, { name });
            toast.success(`Renamed to "${name}"`);
            await refreshAll();
          }}
        />
      )}

      {modal?.type === 'move-folder' && (
        <MoveModal
          itemName={modal.folder.name}
          currentParentId={modal.folder.parentId}
          excludeFolderId={modal.folder.id}
          allFolders={allFolders}
          onClose={() => setModal(null)}
          onMove={async (targetParentId) => {
            await api.folders.update(modal.folder.id, { parentId: targetParentId });
            toast.success(`Moved "${modal.folder.name}"`);
            await refreshAll();
          }}
        />
      )}

      {modal?.type === 'delete-folder' && (
        <ConfirmDeleteModal
          title={`Delete "${modal.folder.name}"?`}
          description={
            modal.folder.fileCount > 0
              ? `This will permanently delete "${modal.folder.name}" along with ${modal.folder.fileCount} file${modal.folder.fileCount === 1 ? '' : 's'} inside it (including their copies in your Telegram storage channel).`
              : `This will permanently delete the empty folder "${modal.folder.name}".`
          }
          onClose={() => setModal(null)}
          onConfirm={async () => {
            try {
              await api.folders.remove(modal.folder.id);
              toast.success(`Deleted "${modal.folder.name}"`);
              if (currentFolderId === modal.folder.id) {
                setCurrentFolderId(modal.folder.parentId);
              }
              await refreshAll();
            } catch (err) {
              handleApiError(err, 'Failed to delete folder');
            }
          }}
        />
      )}

      {modal?.type === 'rename-file' && (
        <NamePromptModal
          title="Rename file"
          label="File name"
          initialValue={modal.file.name}
          submitLabel="Save name"
          onClose={() => setModal(null)}
          onSubmit={async (name) => {
            await api.files.update(modal.file.id, { name });
            toast.success(`Renamed to "${name}"`);
            await refreshAll();
          }}
        />
      )}

      {modal?.type === 'move-file' && (
        <MoveModal
          itemName={modal.file.name}
          currentParentId={modal.file.folderId}
          allFolders={allFolders}
          onClose={() => setModal(null)}
          onMove={async (targetFolderId) => {
            await api.files.update(modal.file.id, { folderId: targetFolderId });
            toast.success(`Moved "${modal.file.name}"`);
            await refreshAll();
          }}
        />
      )}

      {modal?.type === 'share' && (
        <ShareModal
          targetType={modal.targetType}
          targetId={modal.targetId}
          targetName={modal.targetName}
          onClose={() => setModal(null)}
        />
      )}

      {modal?.type === 'delete-file' && (
        <ConfirmDeleteModal
          title={`Delete "${modal.file.name}"?`}
          description="This will remove the file from your drive and delete its message from your Telegram storage channel."
          onClose={() => setModal(null)}
          onConfirm={async () => {
            try {
              await api.files.remove(modal.file.id);
              toast.success(`Deleted "${modal.file.name}"`);
              await refreshAll();
            } catch (err) {
              handleApiError(err, 'Failed to delete file');
            }
          }}
        />
      )}
    </div>
  );
}
