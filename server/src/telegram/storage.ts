import { once } from 'node:events';
import type { Request, Response } from 'express';
import bigInt from 'big-integer';
import { Api, type TelegramClient } from 'telegram';
import { CustomFile } from 'telegram/client/uploads.js';
import { updateUserStorageChannel, type DbUserRow } from '../db.js';

export const DEFAULT_CHANNEL_TITLE = 'Telefiles Cloud';

export interface StorageChannelRef {
  channelId: string;
  accessHash: string;
  title: string;
  peer: Api.InputPeerChannel;
}

function buildPeer(channelId: string, accessHash: string): Api.InputPeerChannel {
  return new Api.InputPeerChannel({
    channelId: bigInt(channelId),
    accessHash: bigInt(accessHash),
  });
}

export async function ensureStorageChannel(
  client: TelegramClient,
  user: DbUserRow,
): Promise<StorageChannelRef> {
  // 1. Reuse persisted channel if available and accessible
  if (user.storage_channel_id && user.storage_channel_access_hash) {
    const peer = buildPeer(user.storage_channel_id, user.storage_channel_access_hash);
    try {
      await client.invoke(
        new Api.channels.GetChannels({
          id: [
            new Api.InputChannel({
              channelId: bigInt(user.storage_channel_id),
              accessHash: bigInt(user.storage_channel_access_hash),
            }),
          ],
        }),
      );
      return {
        channelId: user.storage_channel_id,
        accessHash: user.storage_channel_access_hash,
        title: user.storage_channel_title || DEFAULT_CHANNEL_TITLE,
        peer,
      };
    } catch {
      // Channel might have been deleted or access hash refreshed — fall through to search/create
    }
  }

  // 2. Look for an existing private "Telefiles Cloud" channel created by this user
  const dialogs = await client.getDialogs({ limit: 100 });
  for (const dialog of dialogs) {
    const entity = dialog.entity;
    if (
      entity instanceof Api.Channel &&
      entity.creator &&
      entity.broadcast &&
      entity.title === DEFAULT_CHANNEL_TITLE &&
      entity.accessHash
    ) {
      const channelId = entity.id.toString();
      const accessHash = entity.accessHash.toString();
      updateUserStorageChannel(user.id, channelId, accessHash, entity.title);
      return {
        channelId,
        accessHash,
        title: entity.title,
        peer: buildPeer(channelId, accessHash),
      };
    }
  }

  // 3. Auto-create a dedicated private channel
  const updates = await client.invoke(
    new Api.channels.CreateChannel({
      title: DEFAULT_CHANNEL_TITLE,
      about: 'Private cloud storage managed by Telefiles. Keeping this channel preserves your uploaded files.',
      broadcast: true,
    }),
  );

  let createdChannel: Api.Channel | undefined;
  if ('chats' in updates && Array.isArray(updates.chats)) {
    createdChannel = updates.chats.find((c): c is Api.Channel => c instanceof Api.Channel);
  }
  if (!createdChannel || !createdChannel.accessHash) {
    throw new Error('Failed to create private Telegram storage channel.');
  }

  const channelId = createdChannel.id.toString();
  const accessHash = createdChannel.accessHash.toString();
  const title = createdChannel.title || DEFAULT_CHANNEL_TITLE;
  updateUserStorageChannel(user.id, channelId, accessHash, title);

  return {
    channelId,
    accessHash,
    title,
    peer: buildPeer(channelId, accessHash),
  };
}

export async function uploadFileToTelegram(
  client: TelegramClient,
  user: DbUserRow,
  params: {
    tempPath: string;
    fileName: string;
    size: number;
    folderLabel: string;
    thumbPath?: string;
    onProgress?: (progress: number) => void;
  },
): Promise<{ channelId: string; messageId: number }> {
  const channel = await ensureStorageChannel(client, user);
  const customFile = new CustomFile(params.fileName, params.size, params.tempPath);

  const sentMessage = await client.sendFile(channel.peer, {
    file: customFile,
    caption: `Folder: ${params.folderLabel}\nFile: ${params.fileName}`,
    forceDocument: true,
    thumb: params.thumbPath,
    workers: 4,
    progressCallback: params.onProgress,
  });

  return {
    channelId: channel.channelId,
    messageId: sentMessage.id,
  };
}

export async function deleteTelegramMessages(
  client: TelegramClient,
  user: DbUserRow,
  messageIds: number[],
): Promise<void> {
  if (messageIds.length === 0) return;
  try {
    const channel = await ensureStorageChannel(client, user);
    await client.deleteMessages(channel.peer, messageIds, { revoke: true });
  } catch {
    // Best effort cleanup in Telegram; local DB record still removed cleanly
  }
}

export async function streamTelegramFile(
  client: TelegramClient,
  user: DbUserRow,
  params: {
    messageId: number;
    size: number;
    mimeType: string;
    fileName: string;
    download: boolean;
  },
  req: Request,
  res: Response,
): Promise<void> {
  const channel = await ensureStorageChannel(client, user);
  const messages = await client.getMessages(channel.peer, { ids: [params.messageId] });
  const message = messages[0];

  if (!message || !message.media) {
    res.status(404).json({ error: 'File message was not found in your Telegram storage channel.' });
    return;
  }

  const totalSize = params.size;
  const rangeHeader = req.headers.range;
  let start = 0;
  let end = totalSize > 0 ? totalSize - 1 : 0;
  let statusCode = 200;

  if (rangeHeader && totalSize > 0) {
    const match = /^bytes=(\d*)-(\d*)$/.exec(rangeHeader.trim());
    if (match) {
      const startStr = match[1];
      const endStr = match[2];
      if (startStr === '' && endStr !== '') {
        const suffix = Number(endStr);
        start = Math.max(0, totalSize - suffix);
        end = totalSize - 1;
      } else {
        start = startStr ? Number(startStr) : 0;
        end = endStr ? Math.min(Number(endStr), totalSize - 1) : totalSize - 1;
      }
      if (Number.isNaN(start) || Number.isNaN(end) || start > end || start >= totalSize) {
        res.status(416).setHeader('Content-Range', `bytes */${totalSize}`).end();
        return;
      }
      statusCode = 206;
    }
  }

  const contentLength = totalSize > 0 ? end - start + 1 : 0;
  const safeName = encodeURIComponent(params.fileName);
  const disposition = params.download ? 'attachment' : 'inline';

  res.status(statusCode);
  res.setHeader('Content-Type', params.mimeType || 'application/octet-stream');
  res.setHeader('Content-Disposition', `${disposition}; filename*=UTF-8''${safeName}`);
  res.setHeader('Accept-Ranges', 'bytes');
  res.setHeader('Content-Length', String(contentLength));
  res.setHeader('Cache-Control', 'private, max-age=3600');
  if (statusCode === 206) {
    res.setHeader('Content-Range', `bytes ${start}-${end}/${totalSize}`);
  }

  if (contentLength === 0) {
    res.end();
    return;
  }

  // Telegram MTProto upload.getFile requires 4096-byte aligned offsets
  const ALIGN = 4096;
  const alignedStart = Math.floor(start / ALIGN) * ALIGN;
  let skipBytes = start - alignedStart;
  let remaining = contentLength;
  let aborted = false;

  const onClose = () => {
    aborted = true;
  };
  req.on('close', onClose);

  try {
    const iter = client.iterDownload({
      file: message.media,
      offset: bigInt(alignedStart),
      requestSize: 512 * 1024,
    });

    for await (const rawChunk of iter) {
      if (aborted || remaining <= 0) break;
      let chunk = Buffer.isBuffer(rawChunk) ? rawChunk : Buffer.from(rawChunk);

      if (skipBytes > 0) {
        if (chunk.length <= skipBytes) {
          skipBytes -= chunk.length;
          continue;
        }
        chunk = chunk.subarray(skipBytes);
        skipBytes = 0;
      }

      if (chunk.length > remaining) {
        chunk = chunk.subarray(0, remaining);
      }

      remaining -= chunk.length;
      if (!res.write(chunk)) {
        await once(res, 'drain');
      }
      if (remaining <= 0) break;
    }
  } finally {
    req.off('close', onClose);
    if (!res.writableEnded) {
      res.end();
    }
  }
}
