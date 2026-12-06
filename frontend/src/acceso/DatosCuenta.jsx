import React, { useEffect, useState } from "react";
import { api } from "../api/api";

export default function DatosCuenta({ expirar }) {
  const [cuenta, setCuenta] = useState(null);
  const [ocupado, setOcupado] = useState(false);
  const [error, setError] = useState("");
  const [mensaje, setMensaje] = useState("");

  useEffect(() => {
    const consulta = new AbortController();
    api("/mi-cuenta", { signal: consulta.signal }).then(datos => {
      if (!consulta.signal.aborted) setCuenta(datos);
    }).catch(fallo => {
      if (consulta.signal.aborted) return;
      if (fallo.status === 401) expirar();
      else setError(fallo.message);
    });
    return () => consulta.abort();
  }, [expirar]);

  async function guardar(evento) {
    evento.preventDefault();
    const datos = Object.fromEntries(new FormData(evento.currentTarget));
    setOcupado(true);
    setError("");
    setMensaje("");
    try {
      await api("/mi-cuenta", { method: "PUT", body: JSON.stringify(datos) });
      setMensaje("Datos de cuenta actualizados.");
    } catch (fallo) {
      if (fallo.status === 401) expirar();
      else setError(fallo.message);
    } finally {
      setOcupado(false);
    }
  }

  return <section className="access page" aria-labelledby="datos-cuenta">
    <div className="access-main surface">
      <h1 id="datos-cuenta">Datos de cuenta</h1>
      {error && <p className="error banner" role="alert">{error}</p>}
      {mensaje && <p role="status">{mensaje}</p>}
      {!cuenta && !error && <p role="status">Cargando datos de cuenta…</p>}
      {cuenta && <form className="access-form" onSubmit={guardar} aria-busy={ocupado}>
        <label>Correo de inicio de sesión<input type="email" value={cuenta.email} readOnly /></label>
        <label>Nombre<input name="nombre" defaultValue={cuenta.nombre || ""} autoComplete="given-name" maxLength={100}
          required pattern={String.raw`.*\S.*`} disabled={ocupado} /></label>
        <label>Apellidos (opcional)<input name="apellidos" defaultValue={cuenta.apellidos || ""}
          autoComplete="family-name" maxLength={150} disabled={ocupado} /></label>
        <label>Teléfono (opcional)<input name="telefono" type="tel" defaultValue={cuenta.telefono || ""}
          autoComplete="tel" maxLength={15} pattern="[0-9+ ]{9,15}" disabled={ocupado} /></label>
        <button className="primary" disabled={ocupado}>Guardar cambios</button>
      </form>}
    </div>
  </section>;
}
