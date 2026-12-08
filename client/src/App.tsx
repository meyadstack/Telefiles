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
import { telegramDrive } from './lib/telegramDrive';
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
import { LinkMobileModal } from './components/LinkMobileModal';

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
  | { type: 'share'; targetType: 'file' | 'folder'; targetId: string; targetName: string; singleFile?: FileItem }
  | { type: 'link-mobile' }
  | null;

export function App() {
  const [authChecking, setAuthChecking] = useState(() => telegramDrive.hasSavedSession());
  const [user, setUser] = useState<UserProfile | null>(null);
  const [stats, setStats] = useState<StorageStats>(EMPTY_STATS);

  const [activeSection, setActiveSection] = useState<ActiveSection>('files');
  const [filesLayout, setFilesLayout] = useState<FilesLayout>('list');
  const [currentFolderId, setCurrentFolderId] = useState<string | null>(null);
  const [searchQuery, setSearchQuery] = useState('');
  const [debouncedSearch, setDebouncedSearch] = useState('');
  const [mobileSidebarOpen, setMobileSidebarOpen] = useState(false);

  const [allFolders, setAllFolders] = useState<FolderItem[]>([]);
  const [breadcrumbs, setBreadcrumbs] = useState<BreadcrumbItem[]>([{ id: null, name: 'My Drive' }]);
  const [folders, setFolders] = useState<FolderItem[]>([]);
  const [files, setFiles] = useState<FileItem[]>([]);
  const [gallerySubfolders, setGallerySubfolders] = useState<GalleryFolderSummary[]>([]);
  const [galleryMedia, setGalleryMedia] = useState<FileItem[]>([]);
  const [syncing, setSyncing] = useState(false);

  const [modal, setModal] = useState<ActiveModal>(null);
  const [previewState, setPreviewState] = useState<{ file: FileItem; list: FileItem[] } | null>(null);
  const [uploadJobs, setUploadJobs] = useState<UploadJob[]>([]);

  useEffect(() => {
    if (!telegramDrive.hasSavedSession()) {
      setAuthChecking(false);
      return;
    }
    telegramDrive
      .restoreSession()
      .then((res) => {
        if (res) {
          setUser(res.user);
          setStats(res.stats);
        }
      })
      .finally(() => setAuthChecking(false));
  }, []);

  useEffect(() => {
    const t = setTimeout(() => setDebouncedSearch(searchQuery.trim()), 150);
    return () => clearTimeout(t);
  }, [searchQuery]);

  const syncLocalView = useCallback(() => {
    if (!user) return;
    setAllFolders(telegramDrive.getAllFolders());
    setStats(telegramDrive.getStats());

    if (activeSection === 'files') {
      const res = telegramDrive.getFolderContents(currentFolderId, debouncedSearch);
      setBreadcrumbs(res.breadcrumbs);
      setFolders(res.folders);
      setFiles(res.files);
    } else {
      const res = telegramDrive.getGallery(currentFolderId);
      setBreadcrumbs(res.breadcrumbs);
      setGallerySubfolders(res.subfolders);
      setGalleryMedia(res.media);
    }
  }, [user, activeSection, currentFolderId, debouncedSearch]);

  useEffect(() => {
    syncLocalView();
  }, [syncLocalView]);

  async function handleSyncFromTelegram() {
    setSyncing(true);
    try {
      await telegramDrive.refreshCloudIndex();
      syncLocalView();
      toast.success('Synced with Telegram Cloud');
    } catch (err) {
      toast.error(err instanceof Error ? err.message : 'Sync failed');
    } finally {
      setSyncing(false);
    }
  }

  async function handleLogout() {
    await telegramDrive.logout();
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
    toast.success('Signed out from Telegram');
  }

  async function handleDownloadFile(file: FileItem) {
    const toastId = toast.loading(`Downloading ${file.name} from Telegram...`);
    try {
      await telegramDrive.triggerBrowserDownload(file);
      toast.success(`Downloaded ${file.name}`, { id: toastId });
    } catch (err) {
      toast.error(err instanceof Error ? err.message : 'Download failed', { id: toastId });
    }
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

    const uploadableJobs = newJobs.filter((j) => j.status === 'uploading');
    let succeeded = 0;

    for (let i = 0; i < validEntries.length; i++) {
      const entry = validEntries[i]!;
      const job = uploadableJobs[i]!;
      try {
        const destFolderId =
          entry.relativeFolders.length > 0
            ? telegramDrive.ensureFolderPathInMemory(baseFolderId, entry.relativeFolders)
            : baseFolderId;

        await telegramDrive.uploadFile(
          entry.file,
          destFolderId,
          (pct) => {
            setUploadJobs((prev) =>
              prev.map((j) => (j.id === job.id ? { ...j, progress: pct } : j)),
            );
          },
          false, // batch save index once after all files finish
        );
        succeeded += 1;
        setUploadJobs((prev) =>
          prev.map((j) => (j.id === job.id ? { ...j, progress: 100, status: 'done' } : j)),
        );
        syncLocalView();
      } catch (err) {
        const msg = err instanceof Error ? err.message : 'Upload failed';
        setUploadJobs((prev) =>
          prev.map((j) => (j.id === job.id ? { ...j, status: 'error', error: msg } : j)),
        );
        toast.error(`Failed to upload ${entry.file.name}: ${msg}`);
      }
    }

    if (succeeded > 0) {
      await telegramDrive.flushIndex();
      syncLocalView();
      toast.success(
        succeeded === 1
          ? `Uploaded ${validEntries[0]?.file.name} to Telegram Cloud`
          : `Uploaded ${succeeded} files to Telegram Cloud`,
      );
    }
  }

  if (authChecking) {
    return (
      <div className="min-h-screen bg-white flex items-center justify-center">
        <div className="flex items-center gap-2.5 text-sm text-slate-500">
          <Loader2 className="w-4 h-4 animate-spin text-sky-600" />
          Connecting directly to Telegram...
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
        onLinkMobile={() => setModal({ type: 'link-mobile' })}
        onSyncCloud={() => void handleSyncFromTelegram()}
        onLogout={() => void handleLogout()}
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
            loading={syncing}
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
            onDownloadFile={(file) => void handleDownloadFile(file)}
            onRenameFolder={(folder) => setModal({ type: 'rename-folder', folder })}
            onMoveFolder={(folder) => setModal({ type: 'move-folder', folder })}
            onShareFolder={(folder) =>
              setModal({ type: 'share', targetType: 'folder', targetId: folder.id, targetName: folder.name })
            }
            onDeleteFolder={(folder) => setModal({ type: 'delete-folder', folder })}
            onRenameFile={(file) => setModal({ type: 'rename-file', file })}
            onMoveFile={(file) => setModal({ type: 'move-file', file })}
            onShareFile={(file) =>
              setModal({
                type: 'share',
                targetType: 'file',
                targetId: file.id,
                targetName: file.name,
                singleFile: file,
              })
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
            loading={syncing}
            onOpenFolder={(folderId) => setCurrentFolderId(folderId)}
            onOpenLightbox={(file, list) => setPreviewState({ file, list })}
            onDownloadFile={(file) => void handleDownloadFile(file)}
            onShareFile={(file) =>
              setModal({
                type: 'share',
                targetType: 'file',
                targetId: file.id,
                targetName: file.name,
                singleFile: file,
              })
            }
            onNewFolder={() => setModal({ type: 'create-folder', parentId: currentFolderId })}
            onEntriesSelected={handleEntriesSelected}
          />
        )}
      </div>

      <PreviewModal
        file={previewState?.file ?? null}
        items={previewState?.list ?? []}
        onClose={() => setPreviewState(null)}
        onSelectFile={(nextFile) =>
          setPreviewState((prev) => (prev ? { ...prev, file: nextFile } : null))
        }
        onDownloadFile={(file) => void handleDownloadFile(file)}
        onShareFile={(file) =>
          setModal({
            type: 'share',
            targetType: 'file',
            targetId: file.id,
            targetName: file.name,
            singleFile: file,
          })
        }
      />

      <UploadDrawer
        jobs={uploadJobs}
        onClearDone={() => setUploadJobs((prev) => prev.filter((j) => j.status === 'uploading'))}
      />

      {modal?.type === 'link-mobile' && <LinkMobileModal onClose={() => setModal(null)} />}

      {modal?.type === 'create-folder' && (
        <NamePromptModal
          title="New folder"
          label="Folder name"
          placeholder="e.g. Photos 2026, Receipts, Projects"
          submitLabel="Create folder"
          onClose={() => setModal(null)}
          onSubmit={async (name) => {
            await telegramDrive.createFolder(name, modal.parentId);
            toast.success(`Folder "${name}" created`);
            syncLocalView();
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
            await telegramDrive.renameFolder(modal.folder.id, name);
            toast.success(`Renamed to "${name}"`);
            syncLocalView();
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
            await telegramDrive.moveFolder(modal.folder.id, targetParentId);
            toast.success(`Moved "${modal.folder.name}"`);
            syncLocalView();
          }}
        />
      )}

      {modal?.type === 'delete-folder' && (
        <ConfirmDeleteModal
          title={`Delete "${modal.folder.name}"?`}
          description={
            modal.folder.fileCount > 0
              ? `This permanently deletes "${modal.folder.name}" and ${modal.folder.fileCount} file${modal.folder.fileCount === 1 ? '' : 's'} from your Telegram Cloud channel.`
              : `This permanently deletes the empty folder "${modal.folder.name}".`
          }
          onClose={() => setModal(null)}
          onConfirm={async () => {
            await telegramDrive.deleteFolder(modal.folder.id);
            toast.success(`Deleted "${modal.folder.name}"`);
            if (currentFolderId === modal.folder.id) {
              setCurrentFolderId(modal.folder.parentId);
            }
            syncLocalView();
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
            await telegramDrive.renameFile(modal.file.id, name);
            toast.success(`Renamed to "${name}"`);
            syncLocalView();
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
            await telegramDrive.moveFile(modal.file.id, targetFolderId);
            toast.success(`Moved "${modal.file.name}"`);
            syncLocalView();
          }}
        />
      )}

      {modal?.type === 'share' && (
        <ShareModal
          targetType={modal.targetType}
          targetId={modal.targetId}
          targetName={modal.targetName}
          singleFile={modal.singleFile}
          onClose={() => setModal(null)}
        />
      )}

      {modal?.type === 'delete-file' && (
        <ConfirmDeleteModal
          title={`Delete "${modal.file.name}"?`}
          description="This deletes the file from your drive and removes its message from your Telegram storage channel."
          onClose={() => setModal(null)}
          onConfirm={async () => {
            await telegramDrive.deleteFile(modal.file.id);
            toast.success(`Deleted "${modal.file.name}"`);
            syncLocalView();
          }}
        />
      )}
    </div>
  );
}
