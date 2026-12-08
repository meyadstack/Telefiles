export interface UploadEntry {
  file: File;
  relativeFolders: string[];
}

export function entriesFromFileList(files: FileList | File[]): UploadEntry[] {
  return Array.from(files)
    .filter((f) => !f.name.startsWith('.DS_Store'))
    .map((file) => {
      const rel = (file as File & { webkitRelativePath?: string }).webkitRelativePath || '';
      const parts = rel.split('/').filter(Boolean);
      const relativeFolders = parts.length > 1 ? parts.slice(0, -1) : [];
      return { file, relativeFolders };
    });
}

interface WebkitEntry {
  isFile: boolean;
  isDirectory: boolean;
  name: string;
  file?: (cb: (file: File) => void, err?: (e: unknown) => void) => void;
  createReader?: () => {
    readEntries: (cb: (entries: WebkitEntry[]) => void, err?: (e: unknown) => void) => void;
  };
}

function readAllDirectoryEntries(entry: WebkitEntry): Promise<WebkitEntry[]> {
  return new Promise((resolve) => {
    const reader = entry.createReader?.();
    if (!reader) {
      resolve([]);
      return;
    }
    const all: WebkitEntry[] = [];
    const readBatch = () => {
      reader.readEntries(
        (batch) => {
          if (batch.length === 0) {
            resolve(all);
          } else {
            all.push(...batch);
            readBatch();
          }
        },
        () => resolve(all),
      );
    };
    readBatch();
  });
}

async function walkEntry(entry: WebkitEntry, parentFolders: string[]): Promise<UploadEntry[]> {
  if (entry.name === '.DS_Store') return [];

  if (entry.isFile && entry.file) {
    return new Promise((resolve) => {
      entry.file!(
        (file) => resolve([{ file, relativeFolders: parentFolders }]),
        () => resolve([]),
      );
    });
  }

  if (entry.isDirectory) {
    const children = await readAllDirectoryEntries(entry);
    const nextFolders = [...parentFolders, entry.name];
    const nested = await Promise.all(children.map((c) => walkEntry(c, nextFolders)));
    return nested.flat();
  }

  return [];
}

export async function entriesFromDataTransfer(dt: DataTransfer): Promise<UploadEntry[]> {
  const items = Array.from(dt.items || []);
  const webkitEntries: WebkitEntry[] = [];
  for (const item of items) {
    const raw = (item as unknown as { webkitGetAsEntry?: () => WebkitEntry | null }).webkitGetAsEntry?.();
    if (raw) webkitEntries.push(raw);
  }

  if (webkitEntries.length > 0) {
    const walked = await Promise.all(webkitEntries.map((entry) => walkEntry(entry, [])));
    const flat = walked.flat();
    if (flat.length > 0) return flat;
  }

  return entriesFromFileList(dt.files);
}
