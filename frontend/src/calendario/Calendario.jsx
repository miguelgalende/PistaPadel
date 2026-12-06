import React from "react";
import { etiquetaZona, fechaHora, fechaLarga, intervalo } from "./horas";
import "./calendario.css";

const estados = { LIBRE: "Libre", OCUPADA: "Ocupada", BLOQUEADA: "Bloqueada", NO_RESERVABLE: "Pasada" };

function fechaContigua(fecha, dias) {
  const calendario = new Date(fecha + "T00:00:00Z");
  calendario.setUTCDate(calendario.getUTCDate() + dias);
  return calendario.toISOString().slice(0, 10);
}



export default function Calendario({ pista, fecha, cambiarFecha, franjas, seleccion, elegir,
  cargando, error, reintentar, guardando, soloLectura = false }) {
  const anterior = fechaContigua(fecha, -1);
  const siguiente = fechaContigua(fecha, 1);
  const manana = fechaContigua(pista.hoy, 1);


  function mostrarFranja(franja) {
    const activa = Boolean(franja.estado === "LIBRE" && seleccion &&
      franja.inicio >= seleccion.inicio && franja.inicio < seleccion.fin);
    const contenido = <><strong>{intervalo(franja, pista.zona)}</strong><span>{activa ? "Seleccionada" : estados[franja.estado]}</span></>;
    return soloLectura
      ? <div key={franja.inicio} className={"slot " + franja.estado}>{contenido}</div>
      : <button key={franja.inicio} type="button" className={"slot " + franja.estado}
        disabled={guardando || franja.estado !== "LIBRE"} aria-pressed={activa} onClick={() => elegir(franja)}
        title={fechaHora(franja.inicio, pista.zona)}>{contenido}</button>;
  }

  return <section className="surface calendar" aria-label="Disponibilidad">
    <div className="calendar-controls">
      {!soloLectura && <div className="date-shortcuts" role="group" aria-label="Fechas rápidas">
        {[[pista.hoy, "Hoy"], [manana, "Mañana"]].map(([dia, etiqueta]) =>
          <button key={dia} type="button" aria-current={fecha === dia ? "date" : undefined}
            disabled={guardando || dia > pista.ultimaFecha} onClick={() => cambiarFecha(dia)}>{etiqueta}</button>)}
      </div>}
      <label className="date-label"><span>Elegir fecha</span>
        <input type="date" disabled={guardando} value={fecha} min={pista.hoy} max={pista.ultimaFecha}
          onChange={event => {
            const dia = event.target.value;
            if (dia >= pista.hoy && dia <= pista.ultimaFecha) cambiarFecha(dia);
          }} />
      </label>
      <div className="date-nav" aria-label="Cambiar día">
        <button type="button" aria-label="Día anterior" disabled={guardando || anterior < pista.hoy} onClick={() => cambiarFecha(anterior)}>‹</button>
        <button type="button" aria-label="Día siguiente" disabled={guardando || siguiente > pista.ultimaFecha} onClick={() => cambiarFecha(siguiente)}>›</button>
      </div>
    </div>
    <div className="calendar-heading">
      <h2 className="fecha-visible" aria-live="polite">{fechaLarga(fecha)}</h2>
      <p className="muted">{etiquetaZona(pista.zona)} · Bloques de {pista.duracion} min</p>
    </div>
    {cargando ? <p className="calendar-status" role="status">Consultando disponibilidad…</p>
      : error ? <div className="calendar-status">
        <p role="alert" className="error">No se pudo consultar la disponibilidad de este día.</p>
        <button onClick={reintentar}>Reintentar</button>
      </div> : !franjas.length ? <p className="calendar-status" role="status">No hay horarios para este día. Elige otra fecha.</p>
        : <div className="slots">{franjas.map(mostrarFranja)}</div>}
  </section>;
}
