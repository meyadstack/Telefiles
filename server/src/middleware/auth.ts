import type { NextFunction, Request, Response } from 'express';
import { getUserBySessionHash, type DbUserRow } from '../db.js';
import { hashToken } from '../crypto.js';

export const SESSION_COOKIE_NAME = 'telefiles_session';

declare global {
  namespace Express {
    interface Request {
      user?: DbUserRow;
      sessionTokenHash?: string;
    }
  }
}

export function attachOptionalUser(req: Request, _res: Response, next: NextFunction): void {
  const token = req.cookies?.[SESSION_COOKIE_NAME] as string | undefined;
  if (token) {
    const tokenHash = hashToken(token);
    const user = getUserBySessionHash(tokenHash);
    if (user) {
      req.user = user;
      req.sessionTokenHash = tokenHash;
    }
  }
  next();
}

export function requireAuth(req: Request, res: Response, next: NextFunction): void {
  const token = req.cookies?.[SESSION_COOKIE_NAME] as string | undefined;
  if (!token) {
    res.status(401).json({ error: 'Authentication required. Please sign in with Telegram.' });
    return;
  }
  const tokenHash = hashToken(token);
  const user = getUserBySessionHash(tokenHash);
  if (!user) {
    res.clearCookie(SESSION_COOKIE_NAME, { path: '/' });
    res.status(401).json({ error: 'Session expired. Please sign in again.' });
    return;
  }
  req.user = user;
  req.sessionTokenHash = tokenHash;
  next();
}
