import { useQueryClient, type QueryClient } from '@tanstack/react-query';
import { useEffect, useRef, useState } from 'react';

/**
 * The only state that outlives an unverified session: operations a responsibility screen had prepared (draft, decision,
 * version or idempotency key). It lives in the memory of this tab, never in browser storage, under keys that name the
 * account, the operation and the request.
 */
interface Store {
  keepers: Map<string, () => unknown>;
  kept: Map<string, unknown>;
  replaced: boolean;
}

const stores = new WeakMap<QueryClient, Store>();

function storeOf(client: QueryClient): Store {
  let store = stores.get(client);
  if (!store) {
    store = { keepers: new Map(), kept: new Map(), replaced: false };
    stores.set(client, store);
  }
  return store;
}

/** Asks every mounted screen for what it must not lose. True when there is something to preserve. */
export function captureRetained(client: QueryClient): boolean {
  const { keepers, kept } = storeOf(client);
  keepers.forEach((capture, key) => {
    const value = capture();
    if (value !== null) kept.set(key, value);
  });
  return kept.size > 0;
}

export function discardRetained(client: QueryClient): void {
  const store = storeOf(client);
  store.kept.clear();
  store.replaced = false;
}

/** Another account took over the session: what was preserved is dropped, and the next screen can say so. */
export function replaceRetained(client: QueryClient): void {
  const dropped = storeOf(client).kept.size > 0;
  discardRetained(client);
  storeOf(client).replaced = dropped;
}

/** Declares what the mounted screen must not lose; `capture` returns null when there is nothing. */
export function useRetention<T>(key: string | null, capture: () => T | null): void {
  const client = useQueryClient();
  const latest = useRef(capture);
  useEffect(() => {
    latest.current = capture;
  });
  useEffect(() => {
    if (!key) return;
    const { keepers } = storeOf(client);
    const keeper = () => latest.current();
    keepers.set(key, keeper);
    return () => {
      if (keepers.get(key) === keeper) keepers.delete(key);
    };
  }, [client, key]);
}

/** What was preserved under `key`, handed over once to the screen that mounts again. */
export function useRetained<T>(key: string | null): T | null {
  const client = useQueryClient();
  const [value] = useState(() => (key ? ((storeOf(client).kept.get(key) as T | undefined) ?? null) : null));
  useEffect(() => {
    if (key) storeOf(client).kept.delete(key);
  }, [client, key]);
  return value;
}

/** Drops what was preserved under `key` once access is definitely gone. True when there was something to drop. */
export function useRevokedRetention(key: string, revoked: boolean): boolean {
  const client = useQueryClient();
  const [held] = useState(() => storeOf(client).kept.has(key));
  useEffect(() => {
    if (revoked) storeOf(client).kept.delete(key);
  }, [client, key, revoked]);
  return held && revoked;
}

/** True when the account was replaced while something was preserved; reported to one screen. */
export function useReplacedRetention(): boolean {
  const client = useQueryClient();
  const [replaced] = useState(() => storeOf(client).replaced);
  useEffect(() => {
    storeOf(client).replaced = false;
  }, [client]);
  return replaced;
}

/** Preserved state belongs to the screen where the doubt began: leaving it drops whatever was not taken back. */
export function useDiscardOnNavigation(doubted: boolean, pathname: string): void {
  const client = useQueryClient();
  const origin = useRef<string | null>(null);
  useEffect(() => {
    if (doubted) {
      origin.current ??= pathname;
    } else if (origin.current !== null && origin.current !== pathname) {
      origin.current = null;
      discardRetained(client);
    }
  }, [client, doubted, pathname]);
}
