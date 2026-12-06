import React, { useEffect, useRef } from "react";
import Calendario from "./Calendario";
import { CampoAlias, posiciones } from "../partidos/PistaPlazas";
import DetallesFranja from "./DetallesFranja";
import { textoInterfaz } from "../services/textosInterfaz";

export default function CalendarioPublico({ pista, flujo, admin, aliasPublico }) {
  const { fecha, franjas, seleccion, cargando, errorCalendario, guardando,
    cambiarFecha, elegir, reservar, reintentar, duracionesDisponibles, cambiarDuracion } = flujo;
  const resumen = useRef(null);
  const inicioSeleccionado = seleccion?.inicio;

  useEffect(() => {
    if (inicioSeleccionado) resumen.current?.focus({ preventScroll: !window.matchMedia?.("(max-width: 880px)").matches });
  }, [inicioSeleccionado]);

  return <section className="page public-reservas">
    <div className="public-heading">
      <h1>Reserva la pista de pádel</h1>

    </div>
    <div className="layout">
      <Calendario pista={pista} fecha={fecha} cambiarFecha={cambiarFecha} franjas={franjas}
        seleccion={seleccion} elegir={elegir} cargando={cargando}
        error={errorCalendario} guardando={guardando} reintentar={reintentar} />
      {seleccion && <section className="surface selection" tabIndex={-1} ref={resumen} aria-labelledby="franja-seleccionada">
        <h2 id="franja-seleccionada">Tu selección</h2>
        <DetallesFranja seleccion={seleccion} zona={pista.zona} />
        <fieldset className="duration" disabled={guardando || seleccion.reintento}>
          <legend>Duración de la reserva</legend>
          <div className="duration-options">
            {[1, 2, 3].map(bloques => <label key={bloques}>
              <input type="radio" name="duracion" checked={bloques === seleccion.bloques}
                disabled={bloques > duracionesDisponibles} onChange={() => cambiarDuracion(bloques)} />
              <span>{bloques * pista.duracion} min</span>
            </label>)}
          </div>
        </fieldset>
        <form className="tipo-reserva" onSubmit={e => { e.preventDefault(); reservar(admin); }}>
              <fieldset disabled={guardando || seleccion.reintento}>
                {!admin && <label>Tipo de reserva
                  <select value={seleccion.posicion ? "ABIERTA" : "PRIVADA"}
                    onChange={e => flujo.configurarPartido({ posicion: e.target.value === "ABIERTA" ? 1 : null })}>
                    <option value="PRIVADA">Reserva privada</option><option value="ABIERTA">Partido abierto</option>
                  </select>
                </label>}
                {(admin || seleccion.posicion) && <>
                  <label>Tipo de partido
                    <select value={seleccion.tipoPartido || "AMISTOSO"}
                      onChange={e => flujo.configurarPartido({ tipoPartido: e.target.value })}>
                      <option value="AMISTOSO">Amistoso</option>
                      <option value="COMPETITIVO">Competitivo</option>
                    </select>
                  </label>
                  <label>Tu posición<select value={seleccion.posicion || 1}
                    onChange={e => flujo.configurarPartido({ posicion: Number(e.target.value) })}>
                    {posiciones.map((nombre, i) => <option key={nombre} value={i + 1}>{nombre}</option>)}
                  </select></label>
                  {!aliasPublico && <CampoAlias valor={seleccion.alias || ""} cambiar={alias => flujo.configurarPartido({ alias })} />}
                  <p>La pista queda reservada aunque el partido no se complete.</p>
                </>}
              </fieldset>
              <button className="primary" disabled={guardando}>{guardando ? "Comprobando disponibilidad…" :
                seleccion.reintento ? "Reintentar confirmación" : (admin || seleccion.posicion) ? "Publicar partido" : "Confirmar reserva"}</button>
            </form>
      </section>}
      <aside className="pista-info">
        <h2>Ubicación</h2>
        <p className="nombre-pista">{pista.nombre}</p>
        <p>{textoInterfaz(pista.ubicacion)}</p>
        <section className="normas-pista" aria-labelledby="normas-pista">
          <h2 id="normas-pista">Normas de uso</h2>
          <ul>{pista.normas.map(norma => <li key={norma}>{norma}</li>)}
            <li>Puedes reservar con hasta {pista.antelacion} días de antelación.</li>
            <li>Puedes reservar 30, 60 o 90 minutos en bloques consecutivos.</li>
            <li>Una reserva no cancelada por persona y día de juego.</li>
            <li>Hasta {pista.limite} reservas activas por persona. Participar en un partido también cuenta para ambos límites.</li>
            <li>Cancela desde Mis reservas con {pista.cancelacion} h de antelación.</li>
          </ul>
        </section>
      </aside>
    </div>
  </section>;
}
