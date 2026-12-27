import { Alert } from '@/components/ui/alert';
import type { Warning } from './api';
import { groupWarnings } from './messages';

/** Folded: which sheet and which cells. It serves whoever has the Excel open, after knowing what this is about. */
export function Places({ title, items }: { title: string; items: string[] }) {
  if (items.length === 0) return null;
  return (
    <details>
      <summary className="min-h-11 cursor-pointer content-center font-semibold">{title}</summary>
      <ul className="list-disc space-y-1 break-words pb-2 pl-5">{items.map((item) => <li key={item}>{item}</li>)}</ul>
    </details>
  );
}

/** What only a person can decide about a file: first what it means, then where to look. It labels the revision; it announces nothing. */
export function Warnings({ title, items, className }: { title: string; items: Warning[]; className?: string }) {
  if (items.length === 0) return null;
  return (
    <Alert tone="warning" icon="triangle-alert" role="note" className={className}>
      <p className="font-bold">{title}</p>
      <ul className="mt-1 space-y-1">
        {groupWarnings(items).map(({ text, places }) => (
          <li key={text}>
            <p>{text}</p>
            <Places title="Dónde mirar en el Excel" items={places} />
          </li>
        ))}
      </ul>
    </Alert>
  );
}
