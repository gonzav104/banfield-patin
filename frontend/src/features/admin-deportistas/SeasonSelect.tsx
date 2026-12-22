import type { AthleteSummaryData } from './summary-api';

interface SeasonSelectProps {
  data: AthleteSummaryData;
  seasonId: string | null;
  onChange: (seasonId: string | null) => void;
}

/** The season the sheet is looking at. With no season chosen, the backend answers with the active one. */
export function SeasonSelect({ data, seasonId, onChange }: SeasonSelectProps) {
  if (data.temporadas.length === 0) return null;
  return (
    <label className="flex items-center gap-2 text-sm font-semibold">
      Temporada
      <select
        className="min-h-11 rounded-lg border border-line-strong bg-surface px-3 font-normal"
        value={seasonId ?? data.temporadaId ?? ''}
        onChange={(event) => onChange(event.target.value || null)}
      >
        {data.temporadaId === null && seasonId === null ? <option value="">Elegir</option> : null}
        {data.temporadas.map((season) => (
          <option key={season.id} value={season.id}>
            {season.anio}
            {season.activa ? ' (actual)' : ''}
          </option>
        ))}
      </select>
    </label>
  );
}
