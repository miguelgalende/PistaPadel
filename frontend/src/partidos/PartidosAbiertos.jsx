import React, { useEffect, useState } from "react";
import { api } from "../api/api";
import { etiquetaZona, fechaLarga, fechaMunicipal, intervalo } from "../calendario/horas";
import PistaPlazas, { CampoAlias, posiciones } from "./PistaPlazas";

const ruta = "/partidos-abiertos";

export default function PartidosAbiertos({ pista, sesion, pendiente, seleccionar, expirar, asegurarAlias, verMisPartidos }) {
  const [partidos, setPartidos] = useState(null);
  const [errorLista, setErrorLista] = useState("");
  const [aviso, setAviso] = useState("");
  const [error, setError] = useState("");
  const [alias, setAlias] = useState("");
  const [revision, recargar] = useState(0);
  const [enviando, setEnviando] = useState(false);

  const token = sesion?.token;
  useEffect(() => {
    const peticion = new AbortController();
    setErrorLista("");
    setPartidos(null);
    api(ruta, { signal: peticion.signal }).then(datos => {
      if (!peticion.signal.aborted) setPartidos(datos);
    }).catch(fallo => {
      if (peticion.signal.aborted) return;
      if (fallo.status === 401) expirar();
      else setErrorLista(fallo.message);
    });
    return () => peticion.abort();
  }, [revision, token, expirar]);

  const partidoElegido = partidos?.find(p => p.referencia === pendiente?.referencia);
  const plazaOcupada = partidoElegido?.ocupadas.find(p => p.posicion === pendiente?.posicion);
  const conflicto = partidos && pendiente && (!partidoElegido || plazaOcupada);
  function elegir(partido, posicion) {
    seleccionar({ referencia: partido.referencia, inicio: partido.inicio, fin: partido.fin, posicion });
    setAviso("");
    setError("");
  }

  async function confirmar(evento) {
    evento.preventDefault();
    if (enviando || conflicto) return;
    setError("");
    setAviso("");
    setEnviando(true);
    try {
      await asegurarAlias(alias);
      await api(ruta + "/" + pendiente.referencia + "/plazas/" + pendiente.posicion, { method: "PUT" });
      seleccionar(null);
      setAviso("Tu plaza está confirmada. Puedes verla en Mis reservas.");
    } catch (fallo) {
      if (fallo.status === 401) { expirar(); return; }
      setError(fallo.message);
    } finally {
      setEnviando(false);
      recargar(n => n + 1);
    }
  }

  return <section aria-labelledby="partidos-titulo">
    <div className="page-heading"><div><h1 id="partidos-titulo">Partidos abiertos</h1>
      <p className="lede">Elige una plaza en un próximo partido. {etiquetaZona(pista.zona)}.</p>
    </div>{verMisPartidos && <button onClick={verMisPartidos}>Mis partidos</button>}</div>
    {error && <p className="banner error" role="alert">{error}</p>}
    {aviso && <p className="banner" role="status">{aviso}</p>}
    {conflicto && !error && <p className="banner" role="status">{plazaOcupada?.mia
      ? "Ya tienes esa plaza en el partido." : "La plaza elegida ya no está disponible. Puedes elegir otra."}</p>}
    {errorLista ? <div><p role="alert">{errorLista}</p><button onClick={() => recargar(n => n + 1)}>Reintentar</button></div>
      : !partidos ? <p role="status">Cargando partidos…</p>
      : !partidos.length ? <p className="empty">No hay partidos abiertos próximamente.</p>
      : <div className="partidos-lista">{partidos.map(partido => {
        const seleccionado = pendiente?.referencia === partido.referencia;
        return <article className="surface ficha-partido" key={partido.referencia}>
          <header><h2 className="fecha-visible">{fechaLarga(fechaMunicipal(partido.inicio, pista.zona))}</h2>
            <span>{partido.ocupadas.length} de 4{partido.ocupadas.length === 4 && " · Completo"}</span></header>
          <p>{intervalo(partido, pista.zona)} · {partido.tipoPartido === "COMPETITIVO" ? "Competitivo" : "Amistoso"} · {(Date.parse(partido.fin) - Date.parse(partido.inicio)) / 60000} min</p>
          <PistaPlazas ocupadas={partido.ocupadas} seleccion={seleccionado && pendiente.posicion}
            elegir={posicion => elegir(partido, posicion)} deshabilitada={enviando} />
          {seleccionado && !conflicto && !partido.ocupadas.some(p => p.mia) &&
            <form className="confirmar-plaza" onSubmit={confirmar}>
              <strong>{posiciones[pendiente.posicion - 1]}</strong>
              {!sesion.aliasPublico && <CampoAlias valor={alias} cambiar={setAlias} />}
              <button className="primary" disabled={enviando}>{enviando ? "Confirmando…" : "Confirmar mi plaza"}</button>
            </form>}
        </article>;
      })}</div>}
  </section>;
}
