import { act } from '@testing-library/react';
import { focusManager, type QueryClient } from '@tanstack/react-query';
import { AxiosError, type AxiosAdapter, type InternalAxiosRequestConfig } from 'axios';
import { http } from '@/lib/http';
import { createBackend, family } from './render';

/**
 * Thin layer over the fake backend for scenarios it cannot express: rules that change over time, a response held until
 * the test releases it, network failures and a second account. Derived from the independent probes of U21-bis/C4 T3.
 */
export type Reply = { status: number; body?: unknown } | 'network';
export type Entry = { method: string; url: string; body: unknown; headers: Record<string, unknown>; signal: unknown };

export const ok = (body: unknown): Reply => ({ status: 200, body });
export const fail = (status: number, codigo?: string): Reply => ({ status, body: codigo ? { codigo, mensaje: 'x' } : {} });

export function harness() {
  const backend = createBackend().habilitarSolicitudesFamilia();
  backend.addPortalFamily('familia-2', 'Familia Otra');
  backend.addUser({ ...family, id: 'u-family-b', email: 'b-family@example.com', familiaId: 'familia-2' });
  const inner = http.defaults.adapter as AxiosAdapter;
  const rules: { method: string; url: string; reply: () => Reply }[] = [];
  const gates: { method: string; url: string; reply: Reply; resolve?: () => void }[] = [];
  const log: Entry[] = [];

  function respond(config: InternalAxiosRequestConfig, reply: Reply) {
    if (reply === 'network') return Promise.reject(new AxiosError('Network Error', 'ERR_NETWORK', config));
    const response = { data: reply.body, status: reply.status, statusText: String(reply.status), headers: {}, config };
    if (reply.status >= 400) return Promise.reject(new AxiosError('failed', 'ERR_BAD_RESPONSE', config, {}, response));
    return Promise.resolve(response);
  }
  http.defaults.adapter = (config) => {
    const method = (config.method ?? 'get').toLowerCase();
    const url = config.url ?? '';
    const body: unknown = typeof config.data === 'string' ? JSON.parse(config.data) : config.data;
    log.push({ method, url, body, headers: { ...config.headers.toJSON() }, signal: config.signal });
    const gate = gates.find((g) => g.method === method && g.url === url && !g.resolve);
    if (gate) return new Promise<void>((resolve) => { gate.resolve = resolve; }).then(() => respond(config, gate.reply));
    const rule = [...rules].reverse().find((r) => r.method === method && r.url === url);
    return rule ? respond(config, rule.reply()) : inner(config);
  };

  return {
    backend,
    on(method: string, url: string, reply: Reply | (() => Reply)) {
      rules.push({ method, url, reply: typeof reply === 'function' ? reply : () => reply });
    },
    /** Holds the next matching request until `release()`. */
    gate(method: string, url: string, reply: Reply) {
      const gate: (typeof gates)[number] = { method, url, reply };
      gates.push(gate);
      return {
        reached: () => Boolean(gate.resolve),
        release: () => act(async () => { gate.resolve?.(); await new Promise((r) => setTimeout(r, 40)); }),
      };
    },
    find: (method: string, url: string) => log.filter((e) => e.method === method && e.url === url),
    writes: () => log.filter((e) => ['post', 'put', 'delete'].includes(e.method) && !e.url.startsWith('/auth/')),
  };
}

export const settle = (ms = 60) => act(() => new Promise<void>((r) => setTimeout(r, ms)));

export async function refocus() {
  await act(async () => {
    focusManager.setFocused(false);
    focusManager.setFocused(true);
    await new Promise((r) => setTimeout(r, 30));
  });
}

export async function recheckSession(client: QueryClient) {
  await act(async () => {
    await client.invalidateQueries({ queryKey: ['session'] });
    await new Promise((r) => setTimeout(r, 40));
  });
}
