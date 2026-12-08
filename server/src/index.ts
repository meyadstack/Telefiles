import fs from 'node:fs';
import path from 'node:path';
import express, { type NextFunction, type Request, type Response } from 'express';
import cookieParser from 'cookie-parser';
import cors from 'cors';
import multer from 'multer';
import { CLIENT_ORIGIN, PORT, ROOT_DIR } from './config.js';
import { authRouter } from './routes/auth.js';
import { foldersRouter } from './routes/folders.js';
import { filesRouter } from './routes/files.js';
import { publicSharesRouter, sharesRouter } from './routes/shares.js';
import { shutdownAllClients } from './telegram/manager.js';

const app = express();

app.use(
  cors({
    origin: CLIENT_ORIGIN,
    credentials: true,
  }),
);
app.use(cookieParser());
app.use(express.json({ limit: '2mb' }));

app.get('/api/health', (_req, res) => {
  res.json({ ok: true, service: 'telefiles' });
});

app.use('/api/auth', authRouter);
app.use('/api/folders', foldersRouter);
app.use('/api/files', filesRouter);
app.use('/api/shares', sharesRouter);
app.use('/api/public/shares', publicSharesRouter);

// Serve production frontend bundle if built
const clientDist = path.join(ROOT_DIR, 'client', 'dist');
if (fs.existsSync(clientDist)) {
  app.use(express.static(clientDist));
  app.get('*', (req, res, next) => {
    if (req.path.startsWith('/api/')) {
      next();
      return;
    }
    res.sendFile(path.join(clientDist, 'index.html'));
  });
}

// Express error handler (including multer file size errors)
app.use((err: unknown, _req: Request, res: Response, _next: NextFunction) => {
  if (err instanceof multer.MulterError) {
    if (err.code === 'LIMIT_FILE_SIZE') {
      res.status(413).json({
        error: 'File exceeds Telegram\'s maximum upload size limit (2 GB standard / 4 GB Telegram Premium).',
        code: 'FILE_TOO_LARGE',
      });
      return;
    }
    res.status(400).json({ error: err.message });
    return;
  }
  const message = err instanceof Error ? err.message : 'Internal server error';
  res.status(500).json({ error: message });
});

const server = app.listen(PORT, () => {
  console.log(`Telefiles server running on http://localhost:${PORT}`);
});

async function shutdown(signal: string) {
  console.log(`\nReceived ${signal}, closing Telefiles server...`);
  server.close(async () => {
    await shutdownAllClients();
    process.exit(0);
  });
}

process.on('SIGINT', () => void shutdown('SIGINT'));
process.on('SIGTERM', () => void shutdown('SIGTERM'));
