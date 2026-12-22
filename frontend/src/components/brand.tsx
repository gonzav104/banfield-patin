import { cn } from '@/lib/utils';

const SOURCES = [64, 128, 256, 512] as const;
/** Smallest generated size that is not smaller than the rendered one (capped at the largest). */
const sourceFor = (px: number) => SOURCES.find((source) => source >= px) ?? 512;

/**
 * Official club shield, only resized (public/brand). The image carries a light rim (shadow ring, --aro-logo) that shows in dark
 * mode, where the green ring alone would sink into the background. Decorative unless `alt` is given, which is only needed where
 * the club name is not written next to it.
 */
export function BrandMark({ className, size = 36, alt = '' }: { className?: string; size?: number; alt?: string }) {
  const source = sourceFor(size);
  const retina = sourceFor(size * 2);
  return (
    <img
      src={`/brand/logo-${source}.webp`}
      srcSet={`/brand/logo-${source}.webp 1x, /brand/logo-${retina}.webp 2x`}
      width={size}
      height={size}
      alt={alt}
      decoding="async"
      className={cn('shrink-0 rounded-full shadow-[0_0_0_2px_var(--aro-logo)]', className)}
    />
  );
}

export function BrandName({ className, tone = 'light' }: { className?: string; tone?: 'light' | 'dark' }) {
  return (
    <span className={cn('leading-tight', className)}>
      <span className={cn('block text-base font-extrabold tracking-tight', tone === 'light' ? 'text-white' : 'text-ink')}>
        Banfield San Pedro
      </span>
      <span
        className={cn('block text-xs font-semibold uppercase tracking-widest', tone === 'light' ? 'text-brand-200' : 'text-accent-fg')}
      >
        Patín Carrera
      </span>
    </span>
  );
}
