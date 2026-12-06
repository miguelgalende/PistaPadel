const clave = "pista-municipal-sesion";

export function obtenerSesion() {
  const guardada = sessionStorage.getItem(clave);
  return guardada ? JSON.parse(guardada) : null;
}

export function guardarSesion(sesion) {
  sessionStorage.setItem(clave, JSON.stringify(sesion));
}

export function obtenerToken() {
  return obtenerSesion()?.token;
}

export function cerrarSesion(token) {
  if (!token || token === obtenerToken()) sessionStorage.removeItem(clave);
}
