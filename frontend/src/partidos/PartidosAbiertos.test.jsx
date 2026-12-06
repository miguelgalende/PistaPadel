import React from "react";
import { fireEvent, render, screen, within } from "@testing-library/react";
import "@testing-library/jest-dom";
import App from "../App";

const pista = { nombre: "Club de prueba", zona: "Europe/Madrid", duracion: 30, normas: [], hoy: "2026-07-01" };
const partido = { referencia: "publica", inicio: "2026-07-02T08:00:00Z", fin: "2026-07-02T09:00:00Z",
  ocupadas: [{ posicion: 1, alias: "Ana G." }] };
const ok = datos => Promise.resolve({ ok: true, json: async () => datos });

beforeEach(() => {
  sessionStorage.clear();
  window.history.replaceState(null, "", "/");
  global.fetch = jest.fn();
});

async function abrir() {
  sessionStorage.setItem("pista-municipal-sesion", JSON.stringify({ token: "anterior", rol: "VECINO" }));
  render(<App />);
  fireEvent.click(await screen.findByRole("button", { name: "Partidos abiertos" }));
}

test.each([false, true])("recupera drive del lado B tras renovar la sesión, ocupada durante el acceso = %s", async ocupada => {
  let registro = false;
  let inscrita = false;
  let caducada = false;
  global.fetch.mockImplementation((url, opciones) => {
    if (url === "/api/pista") return ok(pista);
    if (url === "/api/login") {
      registro = true;
      return ok({ token: "prueba", rol: "VECINO" });
    }
    if (url === "/api/mi-alias") {
      if (!caducada) { caducada = true; return Promise.resolve({ ok: false, status: 401 }); }
      return ok(null);
    }
    if (url.endsWith("/plazas/4") && opciones.method === "PUT") { inscrita = true; return ok(null); }
    return ok([{ ...partido, ocupadas: registro && (inscrita || ocupada)
      ? [...partido.ocupadas, { posicion: 4, alias: "Pau", mia: inscrita }] : partido.ocupadas }]);
  });
  await abrir();
  fireEvent.click(await screen.findByRole("button", { name: "Elegir plaza · Lado B, Drive" }));
  fireEvent.change(screen.getByLabelText(/Alias público/), { target: { value: "Pau" } });
  fireEvent.click(screen.getByRole("button", { name: "Confirmar mi plaza" }));
  await screen.findByRole("heading", { name: "Iniciar sesión" });
  fireEvent.change(screen.getByLabelText("Correo electrónico"), { target: { value: "pau@example.test" } });
  fireEvent.change(screen.getByLabelText("Contraseña"), { target: { value: "SoloPrueba2026" } });
  fireEvent.click(screen.getByRole("button", { name: "Entrar" }));
  if (ocupada) {
    expect(await screen.findByText(/La plaza elegida ya no está disponible/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Confirmar mi plaza" })).not.toBeInTheDocument();
    expect(inscrita).toBe(false);
  } else {
    fireEvent.change(await screen.findByLabelText(/Alias público/), { target: { value: "Pau" } });
    fireEvent.click(screen.getByRole("button", { name: "Confirmar mi plaza" }));
    expect(await screen.findByText(/Tu plaza está confirmada/)).toBeInTheDocument();
    expect(await screen.findByText("Tu plaza")).toBeInTheDocument();
    expect(await screen.findByText("2 de 4")).toBeInTheDocument();
    expect(fetch).toHaveBeenCalledWith("/api/partidos-abiertos/publica/plazas/4",
      expect.objectContaining({ method: "PUT", headers: expect.objectContaining({ Authorization: "Bearer prueba" }) }));
  }
});

test("distingue carga, error, día sin partidos y completo", async () => {
  let rechazar;
  let listado = [];
  global.fetch.mockImplementation(url => url === "/api/pista" ? ok(pista) :
    !rechazar ? new Promise((resolve, reject) => { rechazar = reject; }) : ok(listado));
  await abrir();
  expect(await screen.findByText("Cargando partidos…")).toBeInTheDocument();
  rechazar(new Error("Sin conexión"));
  expect(await screen.findByRole("alert")).toBeInTheDocument();
  fireEvent.click(screen.getByRole("button", { name: "Reintentar" }));
  expect(await screen.findByText(/No hay partidos abiertos/)).toBeInTheDocument();
  listado = [{ ...partido, ocupadas: ["Ana", "Pau", "Mar", "Sol"].map((alias, i) => ({ posicion: i + 1, alias })) }];
  fireEvent.click(screen.getByRole("button", { name: "Calendario" }));
  fireEvent.click(screen.getByRole("button", { name: "Partidos abiertos" }));
  expect(await screen.findByText("4 de 4 · Completo")).toBeInTheDocument();
  const pistaCompleta = screen.getByRole("group", { name: "Posiciones en la pista" });
  expect(within(pistaCompleta).queryByRole("button")).not.toBeInTheDocument();
});

test("una participación se retira desde Mis reservas y deja libre la plaza", async () => {
  sessionStorage.setItem("pista-municipal-sesion", JSON.stringify({ token: "prueba", rol: "VECINO" }));
  let retirada = false;
  global.fetch.mockImplementation((url, opciones) => {
    if (url === "/api/pista") return ok(pista);
    if (url.endsWith("/mi-plaza") && opciones.method === "DELETE") retirada = true;
    if (url === "/api/reservas") return ok(retirada ? [] : [{ ...partido, inicio: new Date(Date.now() + 3600000).toISOString(), fin: new Date(Date.now() + 7200000).toISOString(), id: "publica", partido: "publica", tipo: "PARTICIPANTE", cancelable: true }]);
    return ok([]);
  });
  render(<App />);
  fireEvent.click(screen.getByRole("button", { name: "Mis reservas" }));
  expect(await screen.findByText("Partido al que me he unido")).toBeInTheDocument();
  fireEvent.click(screen.getByRole("button", { name: "Dejar mi plaza" }));
  expect(await screen.findByText("Has dejado tu plaza.")).toBeInTheDocument();
  expect(screen.getByText("No tienes próximas reservas.")).toBeInTheDocument();
});
