import { useId } from 'react';

export interface SeasonChoice {
  id: string;
  anio: number;
  activa: boolean;
}

/** The season picker of the family sections: shown only when there is more than one season to choose from. */
export function SeasonSelect({ options, value, onChange, label = 'Temporada' }: { options: SeasonChoice[]; value: string | null; onChange: (id: string) => void; label?: string }) {
  const selectId = useId();
  if (options.length <= 1) return null;
  return (
    <div className="space-y-1">
      <label htmlFor={selectId} className="block text-sm font-semibold">
        {label}
      </label>
      <select
        id={selectId}
        value={value ?? ''}
        onChange={(event) => onChange(event.target.value)}
        className="min-h-11 w-full rounded-md border border-line bg-surface px-3 text-base sm:w-auto"
      >
        {options.map((season) => (
          <option key={season.id} value={season.id}>
            {season.anio}
            {season.activa ? ' (actual)' : ''}
          </option>
        ))}
      </select>
    </div>
  );
}
