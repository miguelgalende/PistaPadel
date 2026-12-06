import React, { useEffect, useState } from "react";
import { api } from "../api/api";
import { textoInterfaz } from "../services/textosInterfaz";
import { fechaLarga, fechaMunicipal, intervalo } from "../calendario/horas";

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

  const proximas = soloPartidos ? reservas?.filter(reserva => reserva.tipo !== "PRIVADA") : reservas;

  return <section className="page reservas-page">
    <div className="page-heading">
      <div><h1>{soloPartidos ? "Mis partidos" : "Mis reservas"}</h1><p className="lede">Consulta y cancela tus próximas reservas.</p></div>
      <button onClick={verCalendario}>Ver disponibilidad</button>
    </div>
    {mensaje && <p role="status">{mensaje}</p>}
    {error && <p role="alert" className="error">{error}</p>}
    {!reservas && !error && <p role="status">Cargando…</p>}
    {reservas && <fieldset className="surface reservas-lista" disabled={ocupado}>
      {!proximas.length && <p className="empty">{soloPartidos ? "No tienes próximos partidos." : "No tienes próximas reservas."}</p>}
      {proximas.map(reserva => <article className="booking" key={reserva.id}>
        <div>
          <strong className="fecha-visible">{fechaLarga(fechaMunicipal(reserva.inicio, pista.zona))}</strong>
          <p>{intervalo(reserva, pista.zona)}</p>
          <p>{reserva.tipo === "ORGANIZADOR" ? "Partido que organizo" : reserva.tipo === "PARTICIPANTE" ? "Partido al que me he unido" : "Reserva privada"}</p>
          {reserva.motivoCancelacion && <p>Cancelada · {textoInterfaz(reserva.motivoCancelacion)}</p>}
        </div>
        {reserva.cancelable
          ? <button onClick={() => cancelar(reserva)}>{reserva.tipo === "PARTICIPANTE" ? "Dejar mi plaza" : reserva.tipo === "ORGANIZADOR" ? "Cancelar partido completo" : "Cancelar reserva"}</button>
          : <p>Plazo de cancelación cerrado</p>}
      </article>)}
    </fieldset>}
  </section>;
}
