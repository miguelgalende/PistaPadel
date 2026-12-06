import { useCallback, useEffect, useState } from "react";

const rutas = {
  acceso: "/acceso",
  registro: "/registro",
  recuperacion: "/recuperar-contrasena",
  calendario: "/calendario",
  partidos: "/partidos-abiertos",
  "mis-reservas": "/mis-reservas",
  gestion: "/gestion",
  "mis-partidos": "/mis-partidos",
  cuenta: "/mi-cuenta",
};

const publicas = ["acceso", "registro", "recuperacion"];

function vistaDe(ruta) {
  return Object.keys(rutas).find(vista => rutas[vista] === ruta);
}

export function destinoTrasAcceso() {
  const destino = vistaDe(new URLSearchParams(window.location.search).get("destino"));
  return destino && !publicas.includes(destino) ? destino : "calendario";
}

const leer = () => window.location.pathname + window.location.search;

export function useRutas(sesion, tokenRecuperacion) {
  const [ubicacion, setUbicacion] = useState(leer);
  const solicitada = vistaDe(ubicacion.split("?")[0]);
  const admin = sesion?.rol === "ADMIN";
  let vista = solicitada || (sesion ? "calendario" : "acceso");
  let destino = "";

  if (tokenRecuperacion && !solicitada) vista = "recuperacion";
  if (!sesion && !publicas.includes(vista)) {
    destino = "?destino=" + encodeURIComponent(rutas[vista]);
    vista = "acceso";
  } else if (sesion && ((vista === "gestion" && !admin) || (vista === "mis-partidos" && !admin))) {
    vista = "calendario";
  } else if (sesion && vista === "mis-reservas" && admin) {
    vista = "mis-partidos";
  }

  useEffect(() => {
    const actualizar = () => setUbicacion(leer());
    window.addEventListener("popstate", actualizar);
    return () => window.removeEventListener("popstate", actualizar);
  }, []);

  useEffect(() => {
    if (solicitada !== vista) {
      const ruta = rutas[vista] + destino;
      window.history.replaceState(null, "", ruta);
      setUbicacion(ruta);
    }
  }, [ubicacion, solicitada, vista, destino]);

  const navegar = useCallback((siguiente, { reemplazar = false, recuperarDestino = false, conservarDestino = true } = {}) => {
    const consulta = recuperarDestino ? "?destino=" + encodeURIComponent(window.location.pathname) :
      conservarDestino && publicas.includes(siguiente) ? window.location.search : "";
    const ruta = rutas[siguiente] + consulta;
    if (leer() !== ruta) window.history[reemplazar ? "replaceState" : "pushState"](null, "", ruta);
    setUbicacion(ruta);
  }, []);

  return { vista, navegar };
}
