import React, { useCallback, useEffect, useRef, useState } from "react";
import { api } from "../api/api";
import { textoInterfaz } from "../services/textosInterfaz";
import Calendario from "../calendario/Calendario";
import { fechaHora, fechaMunicipal, intervalo } from "../calendario/horas";
import BloqueoForm from "./BloqueoForm";
import "./gestionMunicipal.css";

const dias = ["Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo"];
const json = (method, datos) => ({ method, body: JSON.stringify(datos) });

function Horario({ horario, ejecutar }) {
  const [cerrado, setCerrado] = useState(horario.apertura === horario.cierre);
  return <form className="schedule" onSubmit={event => {
    event.preventDefault();
    const datos = Object.fromEntries(new FormData(event.currentTarget));
    ejecutar("/admin/horarios", json("PUT", {
      dia: horario.dia, apertura: cerrado ? "00:00" : datos.apertura, cierre: cerrado ? "00:00" : datos.cierre,
    }), "Horario actualizado.");
  }}>
    <strong>{dias[horario.dia - 1]}</strong>
    <label className="check"><input type="checkbox" checked={cerrado} onChange={event => setCerrado(event.target.checked)} /> Cerrado</label>
    <label>Apertura<input type="time" name="apertura" defaultValue={horario.apertura} disabled={cerrado} required /></label>
    <label>Cierre<input type="time" name="cierre" defaultValue={horario.cierre} disabled={cerrado} required /></label>
    <button>Guardar</button>
  </form>;
}

function ListaReservas({ reservas, zona, historial, ejecutar }) {
  return <section className="surface agenda-reservas">
    <h2>{historial ? "Historial de reservas" : "Reservas del día"}</h2>
    {!reservas.length ? <p className="empty">{historial ? "Todavía no hay reservas." : "No hay reservas para esta fecha."}</p>
      : <ul className="reservas-admin">
        {reservas.map(reserva => <li key={reserva.id}>
          <div className="reserva-datos">
            <strong>{intervalo(reserva, zona)}</strong>
            <span className="reserva-titular">{textoInterfaz(reserva.vecino)}</span>
            <span className={reserva.motivoCancelacion ? "estado-reserva cancelada" : "estado-reserva"}>
              {reserva.motivoCancelacion ? "Cancelada" : Date.parse(reserva.fin) <= Date.now() ? "Finalizada" : "Confirmada"}
            </span>
          </div>
          {historial && <p className="muted">{fechaHora(reserva.inicio, zona)}</p>}
          {reserva.partido && <p className="muted">Partido abierto · La cancelación libera todas las plazas.</p>}
          {reserva.origen === "MANUAL" && <p className="muted">Creada desde el panel por {textoInterfaz(reserva.gestionadoPor)}</p>}
          {reserva.motivoCancelacion && <p className="muted">Motivo: {textoInterfaz(reserva.motivoCancelacion)}</p>}
          {!reserva.motivoCancelacion && Date.parse(reserva.inicio) > Date.now() &&
            <details className="cancelacion">
              <summary>Cancelar reserva</summary>
              <form onSubmit={event => {
                event.preventDefault();
                const datos = Object.fromEntries(new FormData(event.currentTarget));
                ejecutar("/admin/reservas/" + reserva.id + "/cancelacion", json("POST", datos), "Reserva cancelada.");
              }}>
                <label>Motivo de cancelación<input name="motivo" required maxLength={300} /></label>
                <button>Confirmar cancelación</button>
              </form>
            </details>}
        </li>)}
      </ul>}
  </section>;
}

export default function GestionMunicipal({ pista, expirar }) {
  const [datos, setDatos] = useState(null);
  const [mensaje, setMensaje] = useState("");
  const [error, setError] = useState("");
  const [solapadas, setSolapadas] = useState([]);
  const [ocupado, setOcupado] = useState(false);
  const [vista, setVista] = useState("agenda");
  const [bloquear, setBloquear] = useState(false);
  const [fecha, setFecha] = useState(pista.hoy);
  const [franjas, setFranjas] = useState([]);
  const [cargando, setCargando] = useState(true);
  const [errorCalendario, setErrorCalendario] = useState(false);
  const [recarga, setRecarga] = useState(0);
  const botonBloqueo = useRef(null);

  const cargar = useCallback(async () => {
    const [reservas, horarios, bloqueos] = await Promise.all([
      api("/admin/reservas"), api("/admin/horarios"), api("/admin/bloqueos"),
    ]);
    setDatos({ reservas, horarios, bloqueos });
  }, []);

  useEffect(() => {
    cargar().catch(fallo => {
      if (fallo.status === 401) expirar();
      else setError(fallo.message);
    });
  }, [cargar, expirar]);

  useEffect(() => {
    const controller = new AbortController();
    setCargando(true);
    setErrorCalendario(false);
    api("/disponibilidad?fecha=" + fecha, { signal: controller.signal }).then(resultado => {
      if (!controller.signal.aborted) setFranjas(resultado);
    }).catch(fallo => {
      if (controller.signal.aborted) return;
      if (fallo.status === 401) expirar();
      else setErrorCalendario(true);
    }).finally(() => {
      if (!controller.signal.aborted) setCargando(false);
    });
    return () => controller.abort();
  }, [fecha, recarga, expirar]);

  async function ejecutar(endpoint, opciones, exito) {
    setOcupado(true);
    setMensaje("");
    setError("");
    setSolapadas([]);
    try {
      await api(endpoint, opciones);
      await cargar();
      setRecarga(valor => valor + 1);
      setMensaje(exito);
      return true;
    } catch (fallo) {
      if (fallo.status === 401) expirar();
      else if (endpoint === "/admin/bloqueos" && fallo.detalles?.reservas?.length) {
        setSolapadas(fallo.detalles.reservas);
        setRecarga(valor => valor + 1);
        // Actualiza la agenda si la reserva que causó el conflicto llegó después de abrir el panel.
        await cargar().catch(() => {});
      } else setError(fallo.message);
      return false;
    } finally {
      setOcupado(false);
    }
  }

  function cerrarBloqueo() {
    setBloquear(false);
    setSolapadas([]);
    botonBloqueo.current?.focus();
  }

  const reservasDelDia = datos?.reservas.filter(reserva => fechaMunicipal(reserva.inicio, pista.zona) === fecha);
  return <section className="page gestion">
    <div className="page-heading">
      <div><h1>Panel de administración</h1><p className="lede">Consulta la agenda y gestiona la disponibilidad de la pista.</p></div>
      <button ref={botonBloqueo} type="button" className="primary" disabled={!datos || ocupado}
        aria-expanded={bloquear} onClick={() => { setVista("agenda"); setError(""); setMensaje(""); setBloquear(true); }}>
        Bloquear horario
      </button>
    </div>
    {mensaje && <p role="status" className="banner">{mensaje}</p>}
    {error && <p role="alert" className="error banner">{error}</p>}
    {!datos && !error && <p role="status">Cargando el panel…</p>}
    {datos && <fieldset disabled={ocupado}>
      <nav className="panel-nav" aria-label="Secciones del panel">
        {[["agenda", "Agenda"], ["horario", "Horario semanal"], ["historial", "Historial"]].map(([id, etiqueta]) =>
          <button key={id} type="button" aria-current={vista === id ? "page" : undefined} onClick={() => {
            if (vista !== id) { setVista(id); setBloquear(false); setSolapadas([]); }
          }}>{etiqueta}</button>)}
      </nav>
      {vista === "agenda" && <>
        {bloquear && <BloqueoForm fecha={fecha} zona={pista.zona} reservas={datos.reservas} ocupado={ocupado}
          solapadas={solapadas} revisar={() => setSolapadas([])} cerrar={cerrarBloqueo} guardar={async intervalo => {
            if (await ejecutar("/admin/bloqueos", json("POST", intervalo), "Bloqueo guardado.")) cerrarBloqueo();
          }} />}
        <div className="agenda-layout">
          <Calendario pista={pista} fecha={fecha} cambiarFecha={setFecha} franjas={franjas} soloLectura
            cargando={cargando} error={errorCalendario} reintentar={() => setRecarga(valor => valor + 1)} guardando={ocupado} />
          <ListaReservas reservas={reservasDelDia} zona={pista.zona} ejecutar={ejecutar} />
        </div>
        <section className="surface bloqueos-activos">
          <h2>Bloqueos vigentes</h2>
          {!datos.bloqueos.length && <p className="empty">No hay bloqueos vigentes.</p>}
          {datos.bloqueos.map(bloqueo => <article className="booking" key={bloqueo.id}>
            <div><strong>{bloqueo.motivo}</strong><p>{fechaHora(bloqueo.inicio, pista.zona)} – {fechaHora(bloqueo.fin, pista.zona)}</p></div>
            <button onClick={() => ejecutar("/admin/bloqueos/" + bloqueo.id, { method: "DELETE" }, "Bloqueo eliminado.")}>Quitar</button>
          </article>)}
        </section>
      </>}
      {vista === "horario" && <section className="surface horario">
        <h2>Horario semanal</h2>
        {datos.horarios.map(dia => <Horario key={JSON.stringify(dia)} horario={dia} ejecutar={ejecutar} />)}
      </section>}
      {vista === "historial" && <ListaReservas reservas={datos.reservas} zona={pista.zona} historial ejecutar={ejecutar} />}
    </fieldset>}
  </section>;
}
