/**
 * What the last requests showed about the server: answering or silent. The browser's own online flag says nothing about a server that
 * is down or too slow. Nothing is stored, and nothing is asked while it answers.
 */
let silent = false;
const listeners = new Set<() => void>();

function set(next: boolean): void {
  if (silent === next) return;
  silent = next;
  listeners.forEach((listener) => listener());
}

export const reportAnswer = (): void => set(false);
export const reportSilence = (): void => set(true);
export const isServerSilent = (): boolean => silent;

export function subscribeServerSilence(listener: () => void): () => void {
  listeners.add(listener);
  return () => void listeners.delete(listener);
}
