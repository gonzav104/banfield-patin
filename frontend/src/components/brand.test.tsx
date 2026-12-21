import { render, screen } from '@testing-library/react';
import { readFileSync, existsSync } from 'node:fs';
import { resolve } from 'node:path';
import { runInNewContext } from 'node:vm';
import { THEME_STORAGE_KEY } from '@/lib/theme';
import { describe, expect, it } from 'vitest';
import { BrandMark, BrandName } from './brand';

// vitest runs from the frontend/ folder
const publicFile = (path: string) => resolve(process.cwd(), 'public', path);
const html = readFileSync(resolve(process.cwd(), 'index.html'), 'utf8');

describe('brand identity', () => {
  it('shows the official shield as a decorative image, never the provisional BP mark', () => {
    const { container } = render(<><BrandMark size={40} /><BrandName /></>);
    const image = container.querySelector('img');
    expect(image).toHaveAttribute('src', '/brand/logo-64.webp');
    expect(image).toHaveAttribute('srcset', '/brand/logo-64.webp 1x, /brand/logo-128.webp 2x');
    expect(image).toHaveAttribute('alt', '');
    expect(image).toHaveAttribute('width', '40');
    expect(container.querySelector('svg')).toBeNull();
    expect(screen.getByText('Banfield San Pedro')).toBeInTheDocument();
  });

  it('picks a source at least as large as the rendered size', () => {
    const sizes = [[32, 64], [64, 64], [65, 128], [128, 128], [200, 256], [300, 512], [900, 512]] as const;
    for (const [size, source] of sizes) {
      const { container, unmount } = render(<BrandMark size={size} />);
      expect(container.querySelector('img')).toHaveAttribute('src', `/brand/logo-${source}.webp`);
      unmount();
    }
  });

  it('ships every asset the page and the components reference', () => {
    for (const href of html.match(/(?:href|src)="\/(?:brand|fonts)\/[^"]+"/g)?.map((x) => x.slice(x.indexOf('"') + 2, -1)) ?? []) {
      expect(existsSync(publicFile(href)), href).toBe(true);
    }
    for (const file of ['logo-64.webp', 'logo-128.webp', 'logo-256.webp', 'logo-512.webp', 'favicon.ico', 'apple-touch-icon.png', 'logo-16.png', 'logo-32.png']) {
      expect(existsSync(publicFile(`brand/${file}`)), file).toBe(true);
    }
  });

  it('declares the favicon set and applies the theme from an external script (no inline script)', () => {
    expect(html).toContain('rel="icon" href="/brand/favicon.ico"');
    expect(html).toContain('rel="apple-touch-icon"');
    expect(html).toContain('<script src="/theme-init.js"></script>');
    expect(html.match(/<script(?![^>]*\bsrc=)[^>]*>/g)).toBeNull();
  });
});

describe('theme-init.js', () => {
  const script = readFileSync(publicFile('theme-init.js'), 'utf8');
  const run = (stored: string | null, dark: boolean) => {
    const dataset: Record<string, string> = {};
    const storage = { getItem: () => stored };
    runInNewContext(script, { localStorage: storage, matchMedia: () => ({ matches: dark }), document: { documentElement: { dataset } } });
    return [dataset.tema, dataset.preferencia];
  };

  it('applies the saved choice before paint and falls back to the device', () => {
    expect(run('oscuro', false)).toEqual(['oscuro', 'oscuro']);
    expect(run('claro', true)).toEqual(['claro', 'claro']);
    expect(run('sistema', true)).toEqual(['oscuro', 'sistema']);
    expect(run(null, true)).toEqual(['oscuro', 'sistema']);
    expect(run('basura', false)).toEqual(['claro', 'sistema']);
  });

  it('reads the same storage key and accepts the same values as the ThemeProvider (they must not drift apart)', () => {
    const seen: string[] = [];
    runInNewContext(script, {
      localStorage: { getItem: (key: string) => (seen.push(key), null) },
      matchMedia: () => ({ matches: false }),
      document: { documentElement: { dataset: {} } },
    });
    expect(seen).toEqual([THEME_STORAGE_KEY]);
    for (const value of ['claro', 'oscuro', 'sistema']) expect(script).toContain(`'${value}'`);
  });
});
