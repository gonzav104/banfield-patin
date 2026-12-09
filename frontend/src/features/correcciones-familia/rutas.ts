export const apiCorrecciones = '/familia/solicitudes/correcciones';
export const portalCorrecciones = '/familia/correcciones';
export type SegmentoCorreccion = 'identidad' | 'contacto';
export const newAdultCorrectionPath = (tutorId: string) => `/familia/adultos/${encodeURIComponent(tutorId)}/correccion`;
export const newCorrectionPath = (athleteId: string, kind: SegmentoCorreccion) =>
  `/familia/deportistas/${encodeURIComponent(athleteId)}/correccion/${kind}`;
