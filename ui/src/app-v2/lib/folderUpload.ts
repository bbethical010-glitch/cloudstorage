/**
 * Whole-folder uploads. A folder picked with the folder picker already gives each file its place inside the folder
 * (`webkitRelativePath`, e.g. "Trip/day1/a.jpg"); a dragged folder does not, so it is walked here and each file is
 * given the same path. The upload then sends every file to that place under the current folder, and the phone makes
 * the missing folders as it saves them. A folder with nothing in it has nothing to send, so it is not created.
 */

/** Gives [file] its place inside an uploaded folder, as the folder picker does. */
export function withFolderPath(file: File, relativePath: string): File {
  Object.defineProperty(file, 'webkitRelativePath', { value: relativePath, configurable: true });
  return file;
}

/** "Trip/day1/a.jpg" for a file from a folder, or "" for a single file. */
export function folderPathOf(file: File): string {
  return typeof file.webkitRelativePath === 'string' ? file.webkitRelativePath : '';
}

/** More files than this in one drop are refused before anything is sent. */
export const MAX_FOLDER_FILES = 10_000;

type Entry = FileSystemEntry;

function readAllEntries(directory: FileSystemDirectoryEntry): Promise<Entry[]> {
  const reader = directory.createReader();
  const all: Entry[] = [];
  // readEntries answers in pages (100 in Chrome) until it returns an empty one.
  return new Promise((resolve, reject) => {
    const next = () => reader.readEntries(page => {
      if (page.length === 0) resolve(all);
      else { all.push(...page); next(); }
    }, reject);
    next();
  });
}

function fileOf(entry: FileSystemFileEntry): Promise<File> {
  return new Promise((resolve, reject) => entry.file(resolve, reject));
}

async function walk(entry: Entry, prefix: string, out: File[]): Promise<void> {
  if (out.length > MAX_FOLDER_FILES) return;
  if (entry.isFile) {
    const file = await fileOf(entry as FileSystemFileEntry);
    out.push(prefix ? withFolderPath(file, `${prefix}/${file.name}`) : file);
    return;
  }
  if (entry.isDirectory) {
    const path = prefix ? `${prefix}/${entry.name}` : entry.name;
    for (const child of await readAllEntries(entry as FileSystemDirectoryEntry)) await walk(child, path, out);
  }
}

/**
 * Everything dropped: single files as they are, folders walked to every file inside them. Falls back to the plain file
 * list when the browser does not offer folder entries.
 */
export async function filesFromDrop(data: DataTransfer): Promise<File[]> {
  const entries = Array.from(data.items ?? [])
    .filter(item => item.kind === 'file')
    .map(item => (typeof item.webkitGetAsEntry === 'function' ? item.webkitGetAsEntry() : null));
  if (entries.length === 0 || entries.some(entry => !entry)) return Array.from(data.files ?? []);
  const out: File[] = [];
  for (const entry of entries) await walk(entry!, '', out);
  if (out.length > MAX_FOLDER_FILES) throw new Error(`That's more than ${MAX_FOLDER_FILES.toLocaleString()} files. Send the folder in smaller parts. Nothing was sent.`);
  return out;
}
