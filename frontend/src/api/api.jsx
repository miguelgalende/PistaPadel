import { cerrarSesion, obtenerToken } from "../services/sesionStorage";
import { textoInterfaz } from "../services/textosInterfaz";

export const API_URL = "/api";

export const api = async (endpoint, { sinSesion = false, tipoRespuesta, ...options } = {}) => {
  const token = sinSesion ? null : obtenerToken();

  const config = {
    ...options,
    headers: {
      ...(!(options.body instanceof FormData) && { "Content-Type": "application/json" }),
      ...(token && { Authorization: `Bearer ${token}` }),
      ...options.headers,
    },
  };

  let response;
  try {
    response = await fetch(`${API_URL}${endpoint}`, config);
  } catch (fallo) {
    if (fallo.name === "AbortError") throw fallo;
    throw new Error("No se pudo conectar. Comprueba tu conexión e inténtalo de nuevo.");
  }

  if (!response.ok) {
    // Sesión caducada o token inválido: se limpia para no seguir enviándolo.
    if (response.status === 401 && token) {
      cerrarSesion(token);
      const error = new Error("Tu sesión ha caducado. Vuelve a iniciar sesión.");
      error.status = 401;
      throw error;
    }

    const raw = await response.text();
    let message;
    let detalles;
    try {
      const parsed = JSON.parse(raw);
      message = parsed.message;
      if (parsed.detalles && typeof parsed.detalles === "object") detalles = parsed.detalles;
    } catch {
      // Las respuestas del proxy pueden contener HTML o detalles técnicos.
    }
    const error = new Error(textoInterfaz(message) || (response.status === 403
      ? "No tienes permiso para esta acción." : "No se pudo completar la solicitud. Inténtalo de nuevo."));
    error.status = response.status;
    if (detalles) error.detalles = detalles;
    throw error;
  }

  if (tipoRespuesta === "blob") return response.blob();
  try {
    return await response.json();
  } catch {
    return null;
  }
};

// Los listados paginados del backend llegan como { content: [...], page: {...} }.
export const contenido = (data) =>
  Array.isArray(data) ? data : (data?.content ?? []);
