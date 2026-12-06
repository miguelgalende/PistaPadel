import React, { useState } from "react";
import { api } from "../api/api";

export default function Recuperacion({ token, volver, alRestablecer }) {
  const [ocupado, setOcupado] = useState(false);
  const [mensaje, setMensaje] = useState("");
  const [error, setError] = useState("");

  async function enviar(evento) {
    evento.preventDefault();
    const datos = new FormData(evento.currentTarget);
    const password = datos.get("password");
    if (token && (password !== datos.get("confirmacion") || new Blob([password]).size > 72)) {
      setError("Las contraseñas deben coincidir y ocupar como máximo 72 bytes.");
      return;
    }
    setOcupado(true);
    setError("");
    try {
      await api(token ? "/restablecer-contrasena" : "/recuperar-contrasena", {
        method: "POST", sinSesion: true,
        body: JSON.stringify(token ? { token, password } : { email: datos.get("email") }),
      });
      if (token) alRestablecer();
      else setMensaje("Si existe una cuenta con ese correo, recibirás un enlace para restablecer la contraseña.");
    } catch (fallo) {
      setError(fallo.message);
    } finally {
      setOcupado(false);
    }
  }

  return <section className="access page" aria-labelledby="recuperacion">
    <div className="access-main surface">
      <h1 id="recuperacion">{token ? "Nueva contraseña" : "Recuperar contraseña"}</h1>
      {mensaje ? <p role="status">{mensaje}</p> : <form className="access-form" onSubmit={enviar}>
        {token ? <>
          <label>Nueva contraseña
            <input name="password" type="password" autoComplete="new-password" minLength={8} maxLength={72} required />
          </label>
          <label>Repite la contraseña
            <input name="confirmacion" type="password" autoComplete="new-password" minLength={8} maxLength={72} required />
          </label>
        </> : <label>Correo electrónico
          <input name="email" type="email" autoComplete="email" maxLength={254} required />
        </label>}
        {error && <p role="alert" className="error banner">{error}</p>}
        <button className="primary" disabled={ocupado}>{token ? "Guardar contraseña" : "Enviar enlace"}</button>
      </form>}
      <button className="text-button" disabled={ocupado} onClick={volver}>Volver</button>
    </div>
  </section>;
}
