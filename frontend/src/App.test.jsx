import React from "react";
import { act, fireEvent, render, screen } from "@testing-library/react";
import "@testing-library/jest-dom";
import App from "./App";
import { hora } from "./calendario/horas";

const pista = {
  nombre: "Villa de Prueba", ubicacion: "Polideportivo Municipal", zona: "Atlantic/Canary",
  hoy: "2026-07-01", ultimaFecha: "2026-07-15", duracion: 30, antelacion: 14, limite: 3, cancelacion: 4, normas: [],
};
const franja = { inicio: "2026-07-01T08:00:00Z", fin: "2026-07-01T08:30:00Z", estado: "LIBRE" };
const siguiente = { inicio: franja.fin, fin: "2026-07-01T09:00:00Z", estado: "LIBRE" };

beforeEach(() => {
  sessionStorage.clear();
  window.history.replaceState(null, "", "/");
  global.fetch = jest.fn();
  global.crypto = { getRandomValues: valores => valores.fill(23) };
});

function respuesta(datos) {
  return Promise.resolve({ ok: true, json: async () => datos });
}

function enviarAcceso() {
  fireEvent.change(screen.getByLabelText("Correo electrónico"), { target: { value: "usuario@example.test" } });
  fireEvent.change(screen.getByLabelText("Contraseña"), { target: { value: "SoloPruebas2026" } });
  fireEvent.click(screen.getByRole("button", { name: "Entrar" }));
}

async function acceder(bloques = 1) {
  render(<App />);
  enviarAcceso();
  fireEvent.click(await screen.findByRole("button", { name: /09:00.*Libre/ }));
  if (bloques > 1) fireEvent.click(screen.getByRole("radio", { name: bloques * 30 + " min" }));
}

function restaurarSesion() {
  sessionStorage.setItem("pista-municipal-sesion", JSON.stringify({ rol: "VECINO", token: "prueba" }));
}

test("permite entrar desde la portada y confirmar una reserva de dos bloques", async () => {
  const reconsultas = jest.fn();
  global.fetch.mockImplementation(url => {
    if (url === "/api/pista") return respuesta(pista);
    if (url === "/api/login") return respuesta({ rol: "VECINO", token: "prueba" });
    if (url === "/api/reservas") return respuesta({ id: "reserva" });
    reconsultas();
    return respuesta([franja, siguiente]);
  });
  await acceder(2);
  expect(await screen.findByRole("radio", { name: "60 min" })).toBeChecked();
  expect(screen.getAllByRole("button", { pressed: true })).toHaveLength(2);
  expect(screen.getByRole("radio", { name: "90 min" })).toBeDisabled();
  fireEvent.click(await screen.findByRole("button", { name: "Confirmar reserva" }));
  expect(await screen.findByText(/Reserva confirmada/)).toBeInTheDocument();
  expect(reconsultas.mock.calls.length).toBeGreaterThanOrEqual(2);
  expect(fetch).toHaveBeenCalledWith("/api/reservas", expect.objectContaining({
    method: "POST", headers: expect.objectContaining({ Authorization: "Bearer prueba", "Idempotency-Key": expect.any(String) }),
    body: JSON.stringify({ inicio: franja.inicio, bloques: 2 }),
  }));
});

test("avisa si otra persona ocupa la franja mientras se renueva una sesión caducada", async () => {
  let ocupada = false;
  global.fetch.mockImplementation(url => {
    if (url === "/api/pista") return respuesta(pista);
    if (url === "/api/login") return respuesta({ rol: "VECINO", token: "prueba" });
    if (url === "/api/reservas") return Promise.resolve({ ok: false, status: 401 });
    return respuesta([{ ...franja, estado: ocupada ? "OCUPADA" : "LIBRE" }]);
  });
  await acceder();
  fireEvent.click(screen.getByRole("button", { name: "Confirmar reserva" }));
  expect(await screen.findByRole("heading", { name: "Iniciar sesión" })).toBeInTheDocument();
  expect(screen.queryByRole("button", { name: "Calendario" })).not.toBeInTheDocument();
  ocupada = true;
  enviarAcceso();
  expect(await screen.findByText("Otra persona ya ha reservado esa franja. Elige otra.")).toBeInTheDocument();
  expect(screen.queryByRole("button", { name: "Confirmar reserva" })).toBeNull();
});

test("revalida todos los bloques justo antes de confirmar", async () => {
  let ocupada = false;
  global.fetch.mockImplementation(url => {
    if (url === "/api/pista") return respuesta(pista);
    if (url === "/api/login") return respuesta({ rol: "VECINO", token: "prueba" });
    return respuesta([franja, { ...siguiente, estado: ocupada ? "OCUPADA" : "LIBRE" }]);
  });
  await acceder(2);
  const confirmar = await screen.findByRole("button", { name: "Confirmar reserva" });
  expect(screen.getByText("09:00 – 10:00")).toBeInTheDocument();
  ocupada = true;
  fireEvent.click(confirmar);
  expect(await screen.findByRole("alert")).toHaveTextContent("no está disponible para toda la duración");
  expect(fetch.mock.calls.some(([url]) => url === "/api/reservas")).toBe(false);
  expect(await screen.findByText("Ocupada")).toBeInTheDocument();
});

test("distingue un fallo de consulta de un día sin horarios", async () => {
  restaurarSesion();
  let error = true;
  global.fetch.mockImplementation(url => {
    if (url === "/api/pista") return respuesta(pista);
    if (error) return Promise.reject(new Error("Sin conexión"));
    return respuesta([]);
  });
  render(<App />);
  expect(await screen.findByRole("alert")).toHaveTextContent("No se pudo consultar la disponibilidad");
  expect(screen.queryByText(/No hay horarios/)).not.toBeInTheDocument();
  error = false;
  fireEvent.click(screen.getByRole("button", { name: "Reintentar" }));
  expect(await screen.findByText(/No hay horarios para este día/)).toBeInTheDocument();
});

test("el panel conserva las reservas manuales antiguas sin ofrecer crearlas", async () => {
  const administrador = "admin@example.test";
  const reserva = { ...franja, id: "manual", vecino: "usuario@example.test",
    origen: "MANUAL", gestionadoPor: administrador, cancelable: true };
  sessionStorage.setItem("pista-municipal-sesion", JSON.stringify({ rol: "ADMIN", token: "admin" }));
  global.fetch.mockImplementation(url => {
    if (url === "/api/pista") return respuesta(pista);
    if (url === "/api/admin/reservas") return respuesta([reserva]);
    return respuesta([]);
  });

  render(<App />);
  fireEvent.click(await screen.findByRole("button", { name: "Panel de administración" }));
  expect(await screen.findByText(/Creada desde el panel por/)).toHaveTextContent(administrador);
  expect(screen.queryByRole("button", { name: "Crear reserva" })).not.toBeInTheDocument();
  expect(screen.getByRole("button", { name: "Bloquear horario" })).toBeInTheDocument();
});


test("revisa un bloqueo y muestra las reservas afectadas antes de confirmar", async () => {
  const ahora = jest.spyOn(Date, "now").mockReturnValue(Date.parse("2026-07-01T07:00:00Z"));
  const reserva = { ...franja, id: "confirmada", vecino: "usuario@example.test", cancelable: true };
  sessionStorage.setItem("pista-municipal-sesion", JSON.stringify({ rol: "ADMIN", token: "admin" }));
  global.fetch.mockImplementation(url => {
    if (url === "/api/pista") return respuesta(pista);
    if (url === "/api/admin/reservas") return respuesta([reserva]);
    return respuesta([]);
  });

  try {
    render(<App />);
    fireEvent.click(await screen.findByRole("button", { name: "Panel de administración" }));
    expect(await screen.findByRole("heading", { name: "Reservas del día" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Bloquear horario" }));
    fireEvent.change(screen.getByLabelText("Motivo"), { target: { value: "Mantenimiento" } });
    fireEvent.click(screen.getByRole("button", { name: "Revisar intervalo" }));
    expect(screen.getByRole("heading", { name: "Revisar bloqueo" })).toHaveFocus();
    expect(screen.getByRole("alert")).toHaveTextContent("usuario@example.test");
    expect(screen.getByRole("button", { name: "Confirmar bloqueo" })).toBeDisabled();
    expect(fetch.mock.calls.some(([url, opciones]) => url === "/api/admin/bloqueos" && opciones.method === "POST")).toBe(false);
  } finally {
    ahora.mockRestore();
  }
});

test("navega entre Hoy y Mañana y muestra las franjas sin encabezados de tramo", async () => {
  restaurarSesion();
  const tarde = { inicio: "2026-07-01T13:00:00Z", fin: "2026-07-01T13:30:00Z", estado: "BLOQUEADA" };
  const noche = { inicio: "2026-07-01T19:00:00Z", fin: "2026-07-01T19:30:00Z", estado: "OCUPADA" };
  global.fetch.mockImplementation(url => {
    if (url === "/api/pista") return respuesta(pista);
    return respuesta(url.endsWith(pista.hoy) ? [franja, tarde, noche] : []);
  });
  render(<App />);
  expect(await screen.findByRole("button", { name: /20:00.*Ocupada/ })).toBeInTheDocument();
  expect(screen.getByRole("button", { name: /14:00.*Bloqueada/ })).toBeInTheDocument();
  expect(screen.queryByRole("heading", { name: /^(Mañana|Tarde|Noche)$/ })).not.toBeInTheDocument();
  expect(screen.getByRole("button", { name: "Hoy" })).toHaveAttribute("aria-current", "date");
  expect(screen.getByRole("button", { name: "Día anterior" })).toBeDisabled();
  fireEvent.click(screen.getByRole("button", { name: /09:00.*Libre/ }));
  expect(screen.getByRole("button", { name: /09:00.*Seleccionada/ })).toHaveAttribute("aria-pressed", "true");
  fireEvent.click(screen.getByRole("button", { name: "Mañana" }));
  expect(await screen.findByText(/No hay horarios para este día/)).toBeInTheDocument();
  expect(screen.getByLabelText("Elegir fecha")).toHaveValue("2026-07-02");
  expect(screen.getByRole("button", { name: "Mañana" })).toHaveAttribute("aria-current", "date");
});

test("permite registrarse desde la cabecera y cierra la sesión", async () => {
  global.fetch.mockImplementation(url => {
    if (url === "/api/pista") return respuesta({ ...pista, ubicacion: "Polideportivo Municipal · Calle del Deporte, 1" });
    if (url === "/api/registro") return respuesta({ rol: "VECINO", token: "sesion" });
    return respuesta([]);
  });
  render(<App />);
  expect(screen.getByRole("navigation", { name: "Principal" })).toBeInTheDocument();
  expect(screen.getByRole("heading", { name: "Iniciar sesión" })).toBeInTheDocument();
  expect(screen.queryByRole("button", { name: "Calendario" })).not.toBeInTheDocument();
  expect(screen.queryByLabelText("Elegir fecha")).not.toBeInTheDocument();
  expect(screen.queryByText("Normas de uso")).not.toBeInTheDocument();
  expect(fetch).not.toHaveBeenCalled();
  expect(screen.queryByRole("button", { name: "Partidos abiertos" })).not.toBeInTheDocument();
  fireEvent.click(screen.getByRole("button", { name: "Registrarse" }));
  expect(screen.getByRole("heading", { name: "Crear cuenta" })).toBeInTheDocument();
  fireEvent.change(screen.getByLabelText("Correo electrónico"), { target: { value: "nueva@example.test" } });
  fireEvent.change(screen.getByLabelText("Contraseña"), { target: { value: "SoloPruebas2026" } });
  fireEvent.change(screen.getByLabelText("Nombre"), { target: { value: "Ana" } });
  fireEvent.click(screen.getByRole("button", { name: "Crear cuenta" }));
  expect(await screen.findByRole("button", { name: "Mis reservas" })).toBeInTheDocument();
  expect(screen.getByRole("button", { name: "Calendario" })).toBeInTheDocument();
  expect(await screen.findByText("Normas de uso")).toBeInTheDocument();
  expect(screen.queryByRole("button", { name: "Panel de administración" })).not.toBeInTheDocument();
  expect(await screen.findByText("Polideportivo · Calle del Deporte, 1")).toBeInTheDocument();
  expect(fetch).toHaveBeenCalledWith("/api/pista", expect.objectContaining({ headers: expect.objectContaining({ Authorization: "Bearer sesion" }) }));
  fireEvent.click(screen.getByRole("button", { name: "Partidos abiertos" }));
  expect(await screen.findByText(/No hay partidos abiertos/)).toBeInTheDocument();
  expect(fetch).toHaveBeenCalledWith("/api/partidos-abiertos", expect.objectContaining({ headers: expect.objectContaining({ Authorization: "Bearer sesion" }) }));
  fireEvent.click(screen.getByText("Mi cuenta", { selector: "summary" }));
  fireEvent.click(screen.getByRole("button", { name: "Cerrar sesión" }));
  expect(screen.queryByRole("button", { name: "Partidos abiertos" })).not.toBeInTheDocument();
  expect(sessionStorage.getItem("pista-municipal-sesion")).toBeNull();
  expect(screen.getByRole("heading", { name: "Iniciar sesión" })).toBeInTheDocument();
  expect(screen.queryByRole("button", { name: "Calendario" })).not.toBeInTheDocument();
  expect(screen.queryByText("Normas de uso")).not.toBeInTheDocument();
  expect(screen.getByRole("button", { name: "Registrarse" })).toBeInTheDocument();
});

test("publica el partido con la posición elegida y conserva la clave si se pierde la respuesta", async () => {
  const confirmaciones = [];
  global.fetch.mockImplementation((url, opciones) => {
    if (url === "/api/pista") return respuesta(pista);
    if (url === "/api/login") return respuesta({ rol: "VECINO", token: "prueba", aliasPublico: "Ana G." });
    if (url === "/api/reservas") {
      confirmaciones.push(opciones);
      if (confirmaciones.length === 1) return Promise.reject(new Error("Conexión interrumpida"));
      return respuesta({ tipo: "ORGANIZADOR" });
    }
    return respuesta([franja, siguiente]);
  });
  await acceder(2);
  fireEvent.change(screen.getByLabelText("Tipo de reserva"), { target: { value: "ABIERTA" } });
  fireEvent.change(screen.getByLabelText("Tu posición"), { target: { value: "3" } });
  expect(screen.getByText(/aunque el partido no se complete/)).toBeInTheDocument();
  fireEvent.change(screen.getByLabelText("Tipo de partido"), { target: { value: "COMPETITIVO" } });
  fireEvent.click(screen.getByRole("button", { name: "Publicar partido" }));
  fireEvent.click(await screen.findByRole("button", { name: "Reintentar confirmación" }));
  expect(await screen.findByText(/Partido publicado/)).toBeInTheDocument();
  expect(confirmaciones).toHaveLength(2);
  expect(confirmaciones[0]).toEqual(confirmaciones[1]);
  expect(JSON.parse(confirmaciones[0].body)).toEqual({ inicio: franja.inicio, bloques: 2, modalidad: "ABIERTA", posicion: 3, tipoPartido: "COMPETITIVO" });
});

test("formatea el mismo instante en la zona de la pista", () => {
  expect(hora(franja.inicio, "Atlantic/Canary")).toBe("09:00");
  expect(hora(franja.inicio, "Europe/Madrid")).toBe("10:00");
});

test("permite pedir un enlace de recuperación desde el acceso sin token", async () => {
  global.fetch.mockResolvedValue({ ok: true, json: async () => null });
  render(<App />);
  fireEvent.click(screen.getByRole("button", { name: "¿Has olvidado tu contraseña?" }));
  fireEvent.change(screen.getByLabelText("Correo electrónico"), { target: { value: "ana@example.test" } });
  fireEvent.click(screen.getByRole("button", { name: "Enviar enlace" }));
  expect(await screen.findByText(/Si existe una cuenta/)).toBeInTheDocument();
  expect(fetch).toHaveBeenCalledWith("/api/recuperar-contrasena", expect.objectContaining({
    method: "POST", body: JSON.stringify({ email: "ana@example.test" }),
  }));
  expect(fetch.mock.calls[0][1].headers.Authorization).toBeUndefined();
});

test("recupera la ruta protegida después de entrar y mantiene la vista al recargar", async () => {
  window.history.replaceState(null, "", "/mis-reservas");
  global.fetch.mockImplementation(url => respuesta(url === "/api/pista" ? pista :
    url === "/api/login" ? { token: "prueba", rol: "VECINO" } : []));
  const pantalla = render(<App />);
  expect(window.location.pathname).toBe("/acceso");
  expect(global.fetch).not.toHaveBeenCalled();
  enviarAcceso();
  expect(await screen.findByRole("heading", { name: "Mis reservas" })).toBeInTheDocument();
  expect(window.location.pathname).toBe("/mis-reservas");
  pantalla.unmount();
  render(<App />);
  expect(await screen.findByRole("heading", { name: "Mis reservas" })).toBeInTheDocument();
  fireEvent.click(screen.getByRole("button", { name: "Partidos abiertos" }));
  expect(window.location.pathname).toBe("/partidos-abiertos");
  await screen.findByText(/No hay partidos abiertos/);
  act(() => window.history.back());
  expect(await screen.findByRole("heading", { name: "Mis reservas" })).toBeInTheDocument();
  act(() => window.history.forward());
  expect(await screen.findByText(/No hay partidos abiertos/)).toBeInTheDocument();
});

test("redirige al calendario si un vecino abre la ruta de administración", async () => {
  restaurarSesion();
  window.history.replaceState(null, "", "/gestion");
  global.fetch.mockImplementation(url => respuesta(url === "/api/pista" ? pista : []));
  render(<App />);
  expect(await screen.findByRole("heading", { name: "Reserva la pista de pádel" })).toBeInTheDocument();
  expect(window.location.pathname).toBe("/calendario");
  expect(fetch.mock.calls.some(([url]) => url.startsWith("/api/admin"))).toBe(false);
});

test("etiqueta las reservas vigentes y el historial", async () => {
  restaurarSesion();
  const ahora = Date.now();
  const reserva = (id, inicio, fin, datos = {}) => ({
    id, inicio: new Date(ahora + inicio * 60000).toISOString(),
    fin: new Date(ahora + fin * 60000).toISOString(), tipo: "PRIVADA", ...datos,
  });
  const historial = [
    reserva("pasada", -120, -60), reserva("en-curso", -10, 20),
    reserva("proxima", 100, 160, { cancelable: true }),
    reserva("cancelada", 200, 260, { motivoCancelacion: "Mantenimiento" }),
  ];
  global.fetch.mockImplementation(url => respuesta(url === "/api/pista" ? pista : url === "/api/reservas" ? historial : []));
  render(<App />);
  fireEvent.click(screen.getByRole("button", { name: "Mis reservas" }));
  expect(await screen.findByText("En curso", { exact: true })).toBeInTheDocument();
  expect(screen.getByRole("heading", { name: "Historial" })).toBeInTheDocument();
  expect(screen.getByText("Finalizada")).toBeInTheDocument();
  expect(screen.getByText("Cancelada")).toBeInTheDocument();
  expect(screen.getByText("Próxima")).toBeInTheDocument();
  expect(screen.getAllByRole("button", { name: "Cancelar reserva" })).toHaveLength(1);
});
