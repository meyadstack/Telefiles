import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import { fileURLToPath } from 'node:url';
import dotenv from 'dotenv';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

function findWorkspaceRoot(startDir: string): string {
  let dir = startDir;
  for (let i = 0; i < 6; i++) {
    if (fs.existsSync(path.join(dir, 'pnpm-workspace.yaml'))) {
      return dir;
    }
    const parent = path.dirname(dir);
    if (parent === dir) break;
    dir = parent;
  }
  return path.resolve(startDir, '../..');
}

export const ROOT_DIR = findWorkspaceRoot(__dirname);
const ENV_PATH = path.join(ROOT_DIR, '.env');

dotenv.config({ path: ENV_PATH });

export const PORT = Number(process.env.PORT || 3001);
export const CLIENT_ORIGIN = process.env.CLIENT_ORIGIN || 'http://localhost:5173';
export const DATA_DIR = path.resolve(ROOT_DIR, process.env.DATA_DIR || '.data');
export const UPLOADS_TMP_DIR = path.join(DATA_DIR, 'tmp_uploads');
export const THUMBS_DIR = path.join(DATA_DIR, 'thumbs');
export const SANDBOX_BLOBS_DIR = path.join(DATA_DIR, 'sandbox_blobs');
export const DB_PATH = path.join(DATA_DIR, 'telefiles.sqlite');

for (const dir of [DATA_DIR, UPLOADS_TMP_DIR, THUMBS_DIR, SANDBOX_BLOBS_DIR]) {
  fs.mkdirSync(dir, { recursive: true });
}

function resolveAppSecret(): string {
  if (process.env.APP_SECRET && process.env.APP_SECRET.length >= 16) {
    return process.env.APP_SECRET;
  }
  const secretFile = path.join(DATA_DIR, 'app.secret');
  if (fs.existsSync(secretFile)) {
    const existing = fs.readFileSync(secretFile, 'utf8').trim();
    if (existing.length >= 32) return existing;
  }
  const generated = crypto.randomBytes(32).toString('hex');
  fs.writeFileSync(secretFile, generated, { mode: 0o600 });
  return generated;
}

export const APP_SECRET = resolveAppSecret();

let runtimeApiId: number | null = parseApiId(process.env.TELEGRAM_API_ID);
let runtimeApiHash: string | null = process.env.TELEGRAM_API_HASH?.trim() || null;

function parseApiId(val: string | undefined): number | null {
  if (!val) return null;
  const num = Number(val.trim());
  return Number.isInteger(num) && num > 0 ? num : null;
}

export function getTelegramCredentials(): { apiId: number; apiHash: string } | null {
  if (runtimeApiId && runtimeApiHash && runtimeApiHash.length >= 16) {
    return { apiId: runtimeApiId, apiHash: runtimeApiHash };
  }
  return null;
}

export function saveTelegramCredentials(apiId: number, apiHash: string): void {
  const cleanHash = apiHash.trim();
  if (!Number.isInteger(apiId) || apiId <= 0) {
    throw new Error('Telegram API ID must be a positive integer.');
  }
  if (!/^[a-fA-F0-9]{16,64}$/.test(cleanHash)) {
    throw new Error('Telegram API Hash must be a valid hex string from my.telegram.org.');
  }

  runtimeApiId = apiId;
  runtimeApiHash = cleanHash;

  // Persist to root .env while preserving any other settings
  let lines: string[] = [];
  if (fs.existsSync(ENV_PATH)) {
    lines = fs.readFileSync(ENV_PATH, 'utf8').split(/\r?\n/);
  }
  const upsert = (key: string, value: string) => {
    const idx = lines.findIndex((l) => l.startsWith(`${key}=`));
    if (idx >= 0) {
      lines[idx] = `${key}=${value}`;
    } else {
      lines.push(`${key}=${value}`);
    }
  };
  upsert('TELEGRAM_API_ID', String(apiId));
  upsert('TELEGRAM_API_HASH', cleanHash);
  const content = lines.filter((l, i, arr) => !(i === arr.length - 1 && l === '')).join('\n') + '\n';
  fs.writeFileSync(ENV_PATH, content, { mode: 0o600 });
}
