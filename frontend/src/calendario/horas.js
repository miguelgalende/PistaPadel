export function hora(instante, zona, opciones = {}) {
  return new Intl.DateTimeFormat("es-ES", {
    timeZone: zona, hour: "2-digit", minute: "2-digit", hourCycle: "h23", ...opciones,
  }).format(new Date(instante));
}

export function fechaHora(instante, zona) {
  return hora(instante, zona, { day: "numeric", month: "short", timeZoneName: "short" });
}

export function intervalo(franja, zona) {
  return [franja.inicio, franja.fin].map(instante => hora(instante, zona)).join(" – ");
}

export function etiquetaZona(zona) {
  if (zona === "Europe/Madrid") return "Hora peninsular";
  if (zona === "Atlantic/Canary") return "Hora canaria";
  return "Hora local de la pista (" + zona + ")";
}

export function fechaMunicipal(instante, zona) {
  return campoFechaHora(instante, zona).slice(0, 10);
}

export function campoFechaHora(instante, zona) {
  const partes = Object.fromEntries(new Intl.DateTimeFormat("es-ES", {
    timeZone: zona, year: "numeric", month: "2-digit", day: "2-digit",
    hour: "2-digit", minute: "2-digit", hourCycle: "h23",
  }).formatToParts(new Date(instante)).map(({ type, value }) => [type, value]));
  return `${partes.year}-${partes.month}-${partes.day}T${partes.hour}:${partes.minute}`;
}

export function fechaLarga(fecha) {
  return new Intl.DateTimeFormat("es-ES", {
    timeZone: "UTC", weekday: "long", day: "numeric", month: "long",
  }).format(new Date(fecha + "T00:00:00Z"));
}
