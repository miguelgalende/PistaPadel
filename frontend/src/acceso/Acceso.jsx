import React, { useState } from "react";
import { urlPrivacidad } from "../legal/PieLegal";
import { api } from "../api/api";

export default function Acceso({ entrar, seleccionada, registro, cambiarModo, recuperar, children }) {
  const [ocupado, setOcupado] = useState(false);
  const [error, setError] = useState("");

  async function enviar(event) {
    event.preventDefault();
    const datos = Object.fromEntries(new FormData(event.currentTarget));
    if (new Blob([datos.password]).size > 72) {
      setError("Usa una contraseña más corta o con menos caracteres especiales.");
      return;
    }
    setOcupado(true);
    setError("");
    try {
      const sesion = await api(registro ? "/registro" : "/login", {
        method: "POST", sinSesion: true, body: JSON.stringify(datos),
      });
      await entrar(sesion);
    } catch (fallo) {
      setError(fallo.message);
    } finally {
      setOcupado(false);
    }
  }

  return <section className="access page" aria-labelledby="acceso">
    <div className="access-main surface">
      <h1 id="acceso">{registro ? "Crear cuenta" : "Iniciar sesión"}</h1>
      <p className="lede">{registro ? "Crea una cuenta para reservar la pista." : "Accede para confirmar o consultar tus reservas."}</p>
      <form className="access-form" onSubmit={enviar} aria-busy={ocupado} onChange={() => { if (error) setError(""); }}>
        {registro && <>
          <label>Nombre
            <input name="nombre" autoComplete="given-name" required maxLength={100}
              pattern={String.raw`.*\S.*`} />
          </label>
          <label>Apellidos (opcional)
            <input name="apellidos" autoComplete="family-name" maxLength={150} />
          </label>
          <label>Teléfono (opcional)
            <input name="telefono" type="tel" autoComplete="tel" maxLength={15} pattern="[0-9+ ]{9,15}"
              onInvalid={() => setError("Introduce un teléfono de 9 a 15 caracteres con cifras, espacios o el signo +.")} />
          </label>
        </>}
        <label>Correo electrónico
          <input name="email" type="email" autoComplete="email" required maxLength={254}
            onInvalid={() => setError("Introduce un correo electrónico válido.")} />
        </label>
        <label>Contraseña
          <input name="password" type="password" minLength={8} maxLength={72} required
            aria-describedby={registro ? "requisitos-password" : undefined}
            autoComplete={registro ? "new-password" : "current-password"}
            onInvalid={() => setError("Introduce una contraseña de al menos 8 caracteres.")} />
        </label>
        {registro && <p className="muted" id="requisitos-password">Al menos 8 caracteres.</p>}
        {registro && urlPrivacidad && <p className="muted"><a href={urlPrivacidad}>Información sobre protección de datos</a></p>}
        {error && <p role="alert" className="error banner">{error}</p>}
        <button className="primary" disabled={ocupado}>
          {ocupado ? "Enviando…" : registro ? "Crear cuenta" : "Entrar"}
        </button>
      </form>
      <div className="access-links">
        {!registro && <button className="text-button" disabled={ocupado} onClick={recuperar}>¿Has olvidado tu contraseña?</button>}
        <button className="text-button" disabled={ocupado} onClick={cambiarModo}>
          {registro ? "Ya tengo cuenta" : "¿Tu primer saque aquí? Crea tu cuenta"}
        </button>
      </div>
    </div>
    {seleccionada && <aside className="surface access-selection">
      <h2>Tu selección</h2>
      {children}
      <p>Al entrar comprobaremos si tu selección sigue disponible.</p>
    </aside>}
  </section>;
}
