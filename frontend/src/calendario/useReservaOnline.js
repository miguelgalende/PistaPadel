import { useEffect, useState } from "react";
import { api } from "../api/api";
import { claveReserva } from "../services/claveReserva";

function bloquesDesde(franjas, inicio) {
  const indice = franjas.findIndex(franja => franja.inicio === inicio);
  if (indice < 0) return [];
  const libres = [];
  for (const franja of franjas.slice(indice, indice + 3)) {
    if (franja.estado !== "LIBRE" || (libres.length && libres[libres.length - 1].fin !== franja.inicio)) break;
    libres.push(franja);
  }
  return libres;
}

export default function useReservaOnline({ pista, visible, asegurarAlias, expirar, setError, setMensaje }) {
  const [fechaElegida, setFecha] = useState("");
  const fecha = fechaElegida || pista?.hoy || "";
  const [franjas, setFranjas] = useState([]);
  const [seleccion, setSeleccion] = useState(null);
  const [cargando, setCargando] = useState(true);
  const [errorCalendario, setErrorCalendario] = useState(false);
  const [recarga, setRecarga] = useState(0);
  const [guardando, setGuardando] = useState(false);

  useEffect(() => {
    if (!fecha || !visible) return;
    let vigente = true;
    setCargando(true);
    setErrorCalendario(false);
    consultar(fecha).then(datos => {
      if (vigente) setFranjas(datos);
    }).catch(fallo => {
      if (vigente && fallo.status === 401) expirar();
      else if (vigente) { setFranjas([]); setErrorCalendario(true); }
    }).finally(() => { if (vigente) setCargando(false); });
    return () => { vigente = false; };
  }, [fecha, visible, recarga, expirar]);

  function consultar(dia) {
    return api("/disponibilidad?fecha=" + dia);
  }

  function cambiarFecha(dia) {
    if (dia === fecha) return;
    setSeleccion(null);
    setMensaje("");
    setError("");
    setCargando(true);
    setFecha(dia);
  }

  async function comprobarSeleccion() {
    const actuales = await consultar(seleccion.fecha);
    setFranjas(actuales);
    const actual = actuales.find(franja => franja.inicio === seleccion.inicio);
    if (bloquesDesde(actuales, seleccion.inicio)[seleccion.bloques - 1]?.fin === seleccion.fin) return true;
    setSeleccion(null);
    setError(actual?.estado === "OCUPADA"
      ? "Otra persona ya ha reservado esa franja. Elige otra."
      : "La franja ya no está disponible para toda la duración seleccionada. Elige otra.");
    return false;
  }

  async function reservar(soloPartido = false) {
    const posicion = seleccion.posicion || (soloPartido ? 1 : null);
    setGuardando(true);
    setError("");
    let enviada = false;
    let guardandoAlias = false;
    try {
      if (!seleccion.reintento && !await comprobarSeleccion()) return;
      if (posicion) {
        guardandoAlias = true;
        await asegurarAlias(seleccion.alias || "");
        guardandoAlias = false;
      }
      enviada = true;
      await api("/reservas", { method: "POST", headers: { "Idempotency-Key": seleccion.clave },
        body: JSON.stringify({ inicio: seleccion.inicio, bloques: seleccion.bloques,
          ...(posicion && { modalidad: "ABIERTA", posicion, tipoPartido: seleccion.tipoPartido || "AMISTOSO" }) }) });
      setMensaje(posicion ? "Partido publicado. Tu plaza está confirmada." : "Reserva confirmada. Puedes consultarla en Mis reservas.");
      setSeleccion(null);
      setRecarga(valor => valor + 1);
    } catch (fallo) {
      if (fallo.status === 401) expirar();
      else if (guardandoAlias) setError(fallo.message);
      else if (!enviada) setError("No se pudo comprobar la franja. Vuelve a intentarlo.");
      else if (fallo.status >= 400 && fallo.status < 500) {
        setSeleccion(null);
        setError(fallo.message);
        setRecarga(valor => valor + 1);
      } else {
        // Si se perdió la respuesta, repetir la misma clave recupera la confirmación.
        setSeleccion({ ...seleccion, reintento: true });
        setError("No se pudo comprobar el resultado. Reintenta la confirmación.");
      }
    } finally {
      setGuardando(false);
    }
  }

  function elegir(franja) {
    if (guardando) return;
    setError("");
    setMensaje("");
    if (seleccion?.inicio === franja.inicio) return;
    setSeleccion({ ...franja, fecha, bloques: 1, clave: claveReserva() });
  }

  const consecutivos = seleccion ? bloquesDesde(franjas, seleccion.inicio) : [];

  function cambiarDuracion(bloques) {
    const ultimo = consecutivos[bloques - 1];
    if (!ultimo || bloques === seleccion.bloques) return;
    setError("");
    setSeleccion({ ...seleccion, fin: ultimo.fin, bloques, clave: claveReserva(), reintento: false });
  }

  function configurarPartido(cambios) {
    setError("");
    setSeleccion({ ...seleccion, ...cambios, clave: claveReserva() });
  }

  return { configurarPartido, fecha, franjas, seleccion, cargando, errorCalendario, guardando, cambiarFecha, elegir,
    duracionesDisponibles: consecutivos.length, cambiarDuracion,
    comprobarSeleccion, reservar, limpiarSeleccion: () => setSeleccion(null),
    reintentar: () => setRecarga(valor => valor + 1) };
}
