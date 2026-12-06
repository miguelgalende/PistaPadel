import React, { useEffect, useState } from "react";
import { api } from "../api/api";
import { textoInterfaz } from "../services/textosInterfaz";
import { fechaLarga, fechaMunicipal, intervalo } from "../calendario/horas";

function estadoReserva(reserva, ahora) {
  if (reserva.motivoCancelacion) return { texto: "Cancelada", clase: "cancelada" };
  if (Date.parse(reserva.fin) <= ahora) return { texto: "Finalizada", clase: "finalizada" };
  if (Date.parse(reserva.inicio) <= ahora) return { texto: "En curso", clase: "en-curso" };
  return { texto: "Próxima", clase: "proxima" };
}

export default function MisReservas({ pista, expirar, verCalendario, soloPartidos = false }) {
  const [reservas, setReservas] = useState(null);
  const [mensaje, setMensaje] = useState("");
  const [error, setError] = useState("");
  const [ocupado, setOcupado] = useState(false);

  useEffect(() => {
    api("/reservas").then(setReservas).catch(fallo => {
      if (fallo.status === 401) expirar();
      else setError(fallo.message);
    });
  }, [expirar]);

  async function cancelar(reserva) {
    const participante = reserva.tipo === "PARTICIPANTE";
    setOcupado(true);
    setMensaje("");
    setError("");
    try {
      await api(participante ? "/partidos-abiertos/" + reserva.partido + "/mi-plaza" : "/reservas/" + reserva.id, { method: "DELETE" });
      setReservas(await api("/reservas"));
      setMensaje(participante ? "Has dejado tu plaza." : "Reserva cancelada.");
    } catch (fallo) {
      if (fallo.status === 401) expirar();
      else setError(fallo.message);
    } finally {
      setOcupado(false);
    }
  }

  const ahora = Date.now();
  const listado = (reservas ?? []).filter(reserva => !soloPartidos || reserva.tipo !== "PRIVADA");
  const vigentes = listado.filter(reserva => !reserva.motivoCancelacion && Date.parse(reserva.fin) > ahora);
  const historial = listado.filter(reserva => reserva.motivoCancelacion || Date.parse(reserva.fin) <= ahora).reverse();

  return <section className="page reservas-page">
    <div className="page-heading">
      <div><h1>{soloPartidos ? "Mis partidos" : "Mis reservas"}</h1><p className="lede">Consulta tus reservas vigentes y el historial.</p></div>
      <button onClick={verCalendario}>Ver disponibilidad</button>
    </div>
    {mensaje && <p role="status">{mensaje}</p>}
    {error && <p role="alert" className="error">{error}</p>}
    {!reservas && !error && <p role="status">Cargando…</p>}
    {reservas && <fieldset className="surface reservas-lista" disabled={ocupado}>
      {[{ titulo: "En curso y próximas", filas: vigentes }, { titulo: "Historial", filas: historial }].map(({ titulo, filas }) =>
        <section className="grupo-reservas" key={titulo}>
          <h2>{titulo}</h2>
          {!filas.length && <p className="empty">{titulo === "Historial" ? "Aún no hay historial." :
            soloPartidos ? "No tienes próximos partidos." : "No tienes próximas reservas."}</p>}
          {filas.map(reserva => {
            const estado = estadoReserva(reserva, ahora);
            return <article className="booking" key={reserva.id}>
              <div>
                <strong className="fecha-visible">{fechaLarga(fechaMunicipal(reserva.inicio, pista.zona))}</strong>{" "}
                <span className={"reserva-etiqueta " + estado.clase}>{estado.texto}</span>
                <p>{intervalo(reserva, pista.zona)}</p>
                <p>{reserva.tipo === "ORGANIZADOR" ? "Partido que organizo" : reserva.tipo === "PARTICIPANTE" ? "Partido al que me he unido" : "Reserva privada"}</p>
                {reserva.motivoCancelacion && <p>{textoInterfaz(reserva.motivoCancelacion)}</p>}
              </div>
              {estado.clase === "proxima" && (reserva.cancelable
                ? <button onClick={() => cancelar(reserva)}>{reserva.tipo === "PARTICIPANTE" ? "Dejar mi plaza" : reserva.tipo === "ORGANIZADOR" ? "Cancelar partido completo" : "Cancelar reserva"}</button>
                : <p>Plazo de cancelación cerrado</p>)}
            </article>;
          })}
        </section>)}
    </fieldset>}
  </section>;
}
