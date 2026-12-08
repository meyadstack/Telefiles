export const promises = {};
export const readFileSync = () => {
  throw new Error('fs not available in browser');
};
export const existsSync = () => false;
export const statSync = () => ({ size: 0 });
export const createReadStream = () => {
  throw new Error('fs not available in browser');
};
export const createWriteStream = () => {
  throw new Error('fs not available in browser');
};
export class Socket {}
export class SocksClient {}
export class LocalStorage {}
export const connect = () => {
  throw new Error('net not available in browser');
};
export default {
  promises,
  readFileSync,
  existsSync,
  statSync,
  createReadStream,
  createWriteStream,
  Socket,
  SocksClient,
  LocalStorage,
  connect,
};
