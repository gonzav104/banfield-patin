export const apiCorrecciones = '/familia/solicitudes/correcciones';
export const portalCorrecciones = '/familia/correcciones';
export type SegmentoCorreccion = 'identidad' | 'contacto';
export const newCorrectionPath = (athleteId: string, kind: SegmentoCorreccion) =>
  `/familia/deportistas/${encodeURIComponent(athleteId)}/correccion/${kind}`;
