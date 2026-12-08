import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import tailwindcss from '@tailwindcss/vite';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const emptyShim = path.resolve(__dirname, 'src/emptyShim.ts');

export default defineConfig({
  plugins: [react(), tailwindcss()],
  define: {
    global: 'globalThis',
  },
  resolve: {
    alias: [
      { find: /^buffer$/, replacement: 'buffer' },
      { find: /^events$/, replacement: 'events' },
      { find: /^os$/, replacement: 'os-browserify/browser' },
      { find: /^path$/, replacement: 'path-browserify' },
      { find: /^process$/, replacement: 'process/browser' },
      { find: /^stream$/, replacement: 'stream-browserify' },
      { find: /^util$/, replacement: 'util' },
      { find: /^crypto$/, replacement: 'crypto-browserify' },
      { find: /^fs(\/promises)?$/, replacement: emptyShim },
      { find: /^net$/, replacement: emptyShim },
      { find: /^tls$/, replacement: emptyShim },
      { find: /^socks$/, replacement: emptyShim },
      { find: /^node-localstorage$/, replacement: emptyShim },
      { find: /^constants$/, replacement: emptyShim },
    ],
  },
  server: {
    port: 5173,
  },
  optimizeDeps: {
    include: ['telegram', 'big-integer', 'buffer', 'events'],
  },
});
