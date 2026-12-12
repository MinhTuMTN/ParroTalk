const ts = () => new Date().toISOString();
export const logger = {
  info: (m: string, ...a: unknown[]) => console.log(`[${ts()}] INFO  ${m}`, ...a),
  warn: (m: string, ...a: unknown[]) => console.warn(`[${ts()}] WARN  ${m}`, ...a),
  error: (m: string, ...a: unknown[]) => console.error(`[${ts()}] ERROR ${m}`, ...a),
};
