import { Slot } from '@radix-ui/react-slot';
import { cva, type VariantProps } from 'class-variance-authority';
import type { ButtonHTMLAttributes } from 'react';
import { cn } from '@/lib/utils';
import { Icon } from './icon';

const buttonVariants = cva(
  'inline-flex min-h-11 items-center justify-center gap-2 rounded-lg text-sm font-semibold transition-colors disabled:pointer-events-none disabled:opacity-60',
  {
    variants: {
      variant: {
        primary: 'border border-transparent bg-accent text-white hover:bg-accent-hover',
        dark: 'border border-transparent bg-night text-white hover:bg-night-soft',
        outline: 'border border-line bg-surface text-ink hover:bg-accent-soft',
        soft: 'text-accent-fg hover:bg-accent-soft',
        danger: 'border border-red-300 text-red-800 hover:bg-red-50',
        ghost: 'text-ink hover:bg-ink/5',
      },
      size: { default: 'px-4', icon: 'size-11 shrink-0 p-0' },
      block: { true: 'w-full', false: '' },
    },
    defaultVariants: { variant: 'primary', size: 'default', block: false },
  },
);

export interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement>, VariantProps<typeof buttonVariants> {
  asChild?: boolean;
  /** Work in progress: the button is disabled (no duplicate submissions), announces `aria-busy` and shows a spinner. */
  loading?: boolean;
}

export function Button({ className, variant, size, block, asChild = false, loading = false, type = 'button', children, disabled, ...props }: ButtonProps) {
  const classes = cn(buttonVariants({ variant, size, block }), className);
  if (asChild) return <Slot className={classes} {...(disabled === undefined ? {} : { disabled })} {...props}>{children}</Slot>;
  return (
    <button className={classes} type={type} disabled={disabled || loading} aria-busy={loading || undefined} {...props}>
      {loading ? <Icon name="loader-circle" className="animate-spin motion-reduce:animate-none" /> : null}
      {children}
    </button>
  );
}
