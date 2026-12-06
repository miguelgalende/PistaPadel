import React, { useEffect, useRef, useState } from "react";
import { textoInterfaz } from "../services/textosInterfaz";
import { campoFechaHora, etiquetaZona, fechaHora, fechaLarga } from "../calendario/horas";

function instantesDeHoraLocal(valor, zona) {
  const utc = Date.parse(valor + "Z");
  const candidatos = [-24, 0, 24].map(horas => {
    const muestra = utc + horas * 3600000;
    const desfase = Date.parse(campoFechaHora(muestra, zona) + "Z") - muestra;
    return utc - desfase;
  });
  return [...new Set(candidatos)]
    .filter(instante => campoFechaHora(instante, zona) === valor).sort((a, b) => a - b);
}

export default function BloqueoForm({ fecha, zona, reservas, ocupado, solapadas, revisar, guardar, cerrar }) {
  const [campos, setCampos] = useState({ inicio: fecha + "T09:00", fin: fecha + "T10:00", motivo: "" });
  const [intervalo, setIntervalo] = useState(null);
  const [error, setError] = useState("");
  const titulo = useRef(null);

  useEffect(() => { titulo.current?.focus(); }, [intervalo]);

  const afectadas = !intervalo ? [] : solapadas.length ? solapadas : reservas.filter(reserva =>
    !reserva.motivoCancelacion && Date.parse(reserva.inicio) < intervalo.fin && Date.parse(reserva.fin) > intervalo.inicio);

  function comprobar(event) {
    event.preventDefault();
    setError("");
    const [inicio] = instantesDeHoraLocal(campos.inicio, zona);
    const fin = instantesDeHoraLocal(campos.fin, zona).at(-1);
    if (!campos.motivo.trim() || !(campos.inicio < campos.fin && inicio < fin && fin > Date.now())) {
      setError("Indica un motivo y un intervalo válido en la hora de la pista que termine en el futuro.");
      return;
    }
    revisar();
    setIntervalo({ inicio, fin });
  }

  return <section className="surface bloqueo-form" aria-labelledby="tit-bloqueo">
    <h2 id="tit-bloqueo" tabIndex={-1} ref={titulo}>{intervalo ? "Revisar bloqueo" : "Bloquear horario"}</h2>
    {!intervalo ? <>
      <p className="muted">{etiquetaZona(zona)}. Indica el intervalo y el motivo.</p>
      <form className="block-fields" onSubmit={comprobar}>
        <label>Desde<input name="inicio" type="datetime-local" value={campos.inicio}
          onChange={event => setCampos({ ...campos, inicio: event.target.value })} required /></label>
        <label>Hasta<input name="fin" type="datetime-local" value={campos.fin}
          onChange={event => setCampos({ ...campos, fin: event.target.value })} required /></label>
        <label>Motivo<input name="motivo" value={campos.motivo}
          onChange={event => setCampos({ ...campos, motivo: event.target.value })} required maxLength={300} /></label>
        {error && <p role="alert" className="error">{error}</p>}
        <div className="actions"><button type="submit" className="primary">Revisar intervalo</button>
          <button type="button" onClick={cerrar}>Cerrar</button></div>
      </form>
    </> : <>
      <p><strong className="fecha-visible">{fechaLarga(campos.inicio.slice(0, 10))}</strong></p>
      <dl className="block-summary">
        <div><dt>Desde</dt><dd>{fechaHora(intervalo.inicio, zona)}</dd></div>
        <div><dt>Hasta</dt><dd>{fechaHora(intervalo.fin, zona)}</dd></div>
        <div><dt>Motivo</dt><dd>{campos.motivo}</dd></div>
      </dl>
      {afectadas.length ? <div role="alert" className="error banner conflicto-bloqueo">
        <strong>No se puede aplicar el bloqueo. Estas reservas confirmadas coinciden con el intervalo.</strong>
        <ul>{afectadas.map(reserva => <li key={reserva.id}>
          {fechaHora(reserva.inicio, zona)} – {fechaHora(reserva.fin, zona)} · {textoInterfaz(reserva.vecino)}
        </li>)}</ul>
        <p>Ajusta el intervalo o gestiona esas reservas antes de volver a intentarlo.</p>
      </div> : <p className="muted">No hay reservas confirmadas en este intervalo. Se volverá a comprobar al confirmar.</p>}
      <div className="actions">
        <button type="button" className="primary" disabled={ocupado || afectadas.length > 0}
          onClick={() => guardar({ ...campos, motivo: campos.motivo.trim() })}>Confirmar bloqueo</button>
        <button type="button" onClick={() => { revisar(); setIntervalo(null); }}>Editar intervalo</button>
        <button type="button" onClick={cerrar}>Cerrar</button>
      </div>
    </>}
  </section>;
}
