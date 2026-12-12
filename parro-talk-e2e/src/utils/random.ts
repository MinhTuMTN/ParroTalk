const CHARS = 'abcdefghijklmnopqrstuvwxyz0123456789';
export const uid = (len = 6) =>
  Array.from({ length: len }, () => CHARS[Math.floor(Math.random() * CHARS.length)]).join('');
export const letters = (len = 6) =>
  Array.from({ length: len }, () => CHARS[Math.floor(Math.random() * 26)]).join('');
