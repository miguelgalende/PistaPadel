import React, { useCallback, useEffect, useRef, useState } from "react";
import { destinoTrasAcceso, useRutas } from "./rutas";
import { api } from "./api/api";
import Recuperacion from "./acceso/Recuperacion";
import DatosCuenta from "./acceso/DatosCuenta";
import PieLegal from "./legal/PieLegal";
import Acceso from "./acceso/Acceso";
import CalendarioPublico from "./calendario/CalendarioPublico";
import useReservaOnline from "./calendario/useReservaOnline";
import GestionMunicipal from "./gestion-municipal/GestionMunicipal";
import PartidosAbiertos from "./partidos/PartidosAbiertos";
import MisReservas from "./mis-reservas/MisReservas";
import { cerrarSesion, guardarSesion, obtenerSesion } from "./services/sesionStorage";

export default function App() {
  const [pista, setPista] = useState(null);
  const [sesion, setSesion] = useState(obtenerSesion);
  const [plazaPendiente, setPlazaPendiente] = useState(null);
  const [tokenRecuperacion, setTokenRecuperacion] = useState(() =>
    new URLSearchParams(window.location.hash.slice(1)).get("restablecer"));
  const { vista, navegar: setVista } = useRutas(sesion, tokenRecuperacion);
  const [error, setError] = useState("");
  const [mensaje, setMensaje] = useState("");
  const aviso = useRef(null);
  const contenido = useRef(null);
  const vistaAnterior = useRef(vista);
  const admin = sesion?.rol === "ADMIN";
  const registro = vista === "registro";

  const expirar = useCallback(() => {
    cerrarSesion();
    setPista(null);
    setSesion(null);
    setVista("acceso", { reemplazar: true, recuperarDestino: true });
    setMensaje("");
    setError("Tu sesión ha caducado. Vuelve a iniciar sesión.");
  }, [setVista]);

  async function asegurarAlias(valor) {
    if (sesion.aliasPublico) return;
    const alias = valor.trim();
    if (!/^[\p{L}][\p{L}\p{M} .’'-]{0,31}$/u.test(alias)) {
      throw new Error("Introduce un alias de hasta 32 caracteres con letras, sin correo ni teléfono.");
    }
    await api("/mi-alias", { method: "PUT", body: JSON.stringify({ alias }) });
    if (obtenerSesion()?.token !== sesion.token) throw new Error("La sesión ha cambiado. Vuelve a elegir tu plaza.");
    const actualizada = { ...sesion, aliasPublico: alias };
    guardarSesion(actualizada);
    setSesion(actualizada);
  }

  const calendarioVisible = Boolean(sesion) && vista === "calendario";
  const flujo = useReservaOnline({ pista, visible: calendarioVisible, asegurarAlias, expirar, setError, setMensaje });
  const { seleccion, guardando } = flujo;

  useEffect(() => {
    if (tokenRecuperacion) window.history.replaceState(null, "", window.location.pathname + window.location.search);
  }, [tokenRecuperacion]);

  const token = tokenRecuperacion ? null : sesion?.token;
  useEffect(() => {
    if (!token) return;
    const consulta = new AbortController();
    api("/pista", { signal: consulta.signal }).then(datos => {
      if (!consulta.signal.aborted) setPista(datos);
    }).catch(fallo => {
      if (consulta.signal.aborted) return;
      if (fallo.status === 401) expirar();
      else setError(fallo.message);
    });
    return () => consulta.abort();
  }, [token, expirar]);

  useEffect(() => {
    if (error || mensaje) aviso.current?.focus();
  }, [error, mensaje, vista]);

  useEffect(() => {
    if (vistaAnterior.current !== vista && !error && !mensaje) contenido.current?.focus();
    vistaAnterior.current = vista;
  }, [vista, error, mensaje]);

  async function entrar(nueva) {
    const destino = destinoTrasAcceso();
    guardarSesion(nueva);
    setSesion(nueva);
    setError("");
    if (plazaPendiente) {
      setVista("partidos", { reemplazar: true });
      return;
    }
    if (seleccion && !seleccion.reintento) {
      try {
        await flujo.comprobarSeleccion();
      } catch (fallo) {
        if (fallo.status === 401) { expirar(); return; }
        setError("No se pudo comprobar la franja. Puedes reintentarlo al confirmar.");
      }
    }
    setVista(destino, { reemplazar: true });
  }

  function salir() {
    setTokenRecuperacion(null);
    cerrarSesion();
    setPista(null);
    setSesion(null);
    setVista("acceso", { reemplazar: true, conservarDestino: false });
    setPlazaPendiente(null);
    flujo.limpiarSeleccion();
    setError("");
    setMensaje("");
  }

  return <>
    <a className="skip-link" href="#contenido">Saltar al contenido</a>
    <header className="top"><div className="shell top-inner">
      <span className="nombre-cabecera">{sesion && pista ? pista.nombre : "PistaMunicipal"}</span>

      <nav aria-label="Principal" aria-busy={guardando}>
        {sesion ? <>
          <button disabled={guardando} aria-current={calendarioVisible ? "page" : undefined} onClick={() => { setPlazaPendiente(null); setVista("calendario"); }}>Calendario</button>
          <button disabled={guardando} aria-current={vista === "partidos" ? "page" : undefined}
            onClick={() => setVista("partidos")}>Partidos abiertos</button>
          <button disabled={guardando} aria-current={vista === (admin ? "gestion" : "mis-reservas") ? "page" : undefined} onClick={() => { setPlazaPendiente(null); setVista(admin ? "gestion" : "mis-reservas"); }}>{admin ? "Panel de administración" : "Mis reservas"}</button>
          <details className="menu-cuenta" onBlur={evento => {
            if (evento.relatedTarget && !evento.currentTarget.contains(evento.relatedTarget)) evento.currentTarget.open = false;
          }} onKeyDown={evento => {
            if (evento.key === "Escape" && evento.currentTarget.open) {
              evento.currentTarget.open = false;
              evento.currentTarget.querySelector("summary").focus();
            }
          }}>
            <summary>Mi cuenta</summary>
            <div className="menu-cuenta-opciones">
              <button disabled={guardando} aria-current={vista === "cuenta" ? "page" : undefined} onClick={evento => {
                evento.currentTarget.closest("details").open = false;
                setVista("cuenta");
              }}>Datos de cuenta</button>
              <button className="cerrar-sesion" disabled={guardando} onClick={salir}>Cerrar sesión</button>
            </div>
          </details>
        </> : <>
          <button aria-current={vista === "acceso" ? "page" : undefined} onClick={() => setVista("acceso")}>Iniciar sesión</button>
          <button className="nav-cta" aria-current={registro ? "page" : undefined} onClick={() => setVista("registro")}>Registrarse</button>
        </>}
      </nav>
    </div></header>
    <main id="contenido" tabIndex={-1} ref={contenido} className="shell main">
      {error && <p role="alert" className="error banner" tabIndex={-1} ref={aviso}>{error}</p>}
      {mensaje && <p role="status" className="banner" tabIndex={-1} ref={aviso}>{mensaje}</p>}
      {sesion && !pista && !error && <p role="status">Cargando la pista…</p>}
      {sesion && vista === "cuenta" && <DatosCuenta expirar={expirar} />}
      {sesion && vista === "partidos" && pista && <PartidosAbiertos pista={pista} sesion={sesion} pendiente={plazaPendiente}
        seleccionar={setPlazaPendiente} expirar={expirar} asegurarAlias={asegurarAlias}
        verMisPartidos={admin ? () => setVista("mis-partidos") : undefined} />}
      {pista && sesion && vista === "mis-partidos" &&
        <MisReservas pista={pista} expirar={expirar} soloPartidos verCalendario={() => setVista("calendario")} />}
      {pista && sesion && vista === "gestion" && admin && <GestionMunicipal pista={pista} expirar={expirar} />}
      {pista && sesion && vista === "mis-reservas" &&
        <MisReservas pista={pista} expirar={expirar} verCalendario={() => setVista("calendario")} />}
      {vista === "recuperacion" && <Recuperacion token={tokenRecuperacion} volver={() => {
        setTokenRecuperacion(null);
        setVista(sesion ? "calendario" : "acceso");
      }} alRestablecer={() => {
        salir();
        setMensaje("Contraseña actualizada. Ya puedes iniciar sesión.");
      }} />}
      {(vista === "acceso" || registro) && <Acceso key={vista} registro={registro}
        cambiarModo={() => { setError(""); setVista(registro ? "acceso" : "registro"); }}
        entrar={entrar} recuperar={() => { setError(""); setVista("recuperacion"); }} />}
      {pista && calendarioVisible && <CalendarioPublico pista={pista} flujo={flujo} admin={admin} aliasPublico={sesion.aliasPublico} />}
    </main>
    <PieLegal />
  </>;
}
