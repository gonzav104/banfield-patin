import { cn } from '@/lib/utils';

const SOURCES = [64, 128, 256, 512] as const;
/** Smallest generated size that is not smaller than the rendered one (capped at the largest). */
const sourceFor = (px: number) => SOURCES.find((source) => source >= px) ?? 512;

/**
 * Official club shield, only resized (public/brand). The image carries a light rim (shadow ring, --aro-logo) that shows in dark
 * mode, where the green ring alone would sink into the background. Decorative: the club name always sits next to it.
 */
export function BrandMark({ className, size = 36 }: { className?: string; size?: number }) {
  const source = sourceFor(size);
  const retina = sourceFor(size * 2);
  return (
    <img
      src={`/brand/logo-${source}.webp`}
      srcSet={`/brand/logo-${source}.webp 1x, /brand/logo-${retina}.webp 2x`}
      width={size}
      height={size}
      alt=""
      decoding="async"
      className={cn('shrink-0 rounded-full shadow-[0_0_0_2px_var(--aro-logo)]', className)}
    />
  );
}

export function BrandName({ className, tone = 'light' }: { className?: string; tone?: 'light' | 'dark' }) {
  return (
    <span className={cn('leading-tight', className)}>
      <span className={cn('block text-base font-extrabold tracking-tight max-[389px]:text-[0.9375rem]', tone === 'light' ? 'text-white' : 'text-ink')}>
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
