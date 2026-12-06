const textos = new Map([
  ["La reserva pertenece a otro vecino", "Solo puedes cancelar tus propias reservas."],
  ["Cancelada por el vecino", "Cancelada por la persona titular"],
  ["Polideportivo Municipal · Calle del Deporte, 1", "Polideportivo · Calle del Deporte, 1"],
  ["municipal@example.test", "Cuenta de administración de demo"],
  ["vecino@example.test", "Cuenta de prueba"],
]);

export function textoInterfaz(valor) {
  return textos.get(valor) ?? valor;
}
