/** The data of a person as label over value, in as many columns as fit. An empty value says so. */
export function PersonFacts({ facts, className = 'sm:grid-cols-2' }: { facts: { label: string; value: string | null | undefined; long?: boolean }[]; className?: string }) {
  return (
    <dl className={`grid gap-x-6 gap-y-3 text-sm ${className}`}>
      {facts.map(({ label, value, long }) => (
        <div key={label} className="min-w-0">
          <dt className="text-muted">{label}</dt>
          <dd className={long ? 'break-all font-medium' : 'break-words font-medium'}>{value || 'No informado'}</dd>
        </div>
      ))}
    </dl>
  );
}
