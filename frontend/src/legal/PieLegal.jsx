import React from "react";

const documentos = [
  ["Aviso legal", process.env.REACT_APP_AVISO_LEGAL_URL],
  ["Protección de datos", process.env.REACT_APP_PRIVACIDAD_URL],
  ["Accesibilidad", process.env.REACT_APP_ACCESIBILIDAD_URL],
];

function enlaceOficial(valor) {
  try {
    const url = new URL(valor);
    return url.protocol === "https:" ? url.href : null;
  } catch {
    return null;
  }
}

export const urlPrivacidad = enlaceOficial(process.env.REACT_APP_PRIVACIDAD_URL);

export default function PieLegal() {
  const entidad = process.env.REACT_APP_ENTIDAD_TITULAR;
  return <footer className="pie-legal" aria-label="Información legal">
    <div className="shell">
      <p className="pie-legal-titular">{entidad || "PistaMunicipal"} · Reserva de pista municipal</p>
      <div className="pie-legal-enlaces">
        {documentos.map(([titulo, destino]) => {
          const enlace = enlaceOficial(destino);
          return enlace ? <a key={titulo} href={enlace}>{titulo}</a> :
            <details key={titulo}>
              <summary>{titulo}</summary>
              <p>Pendiente de publicación por la entidad municipal.</p>
            </details>;
        })}
        <details>
          <summary>Almacenamiento de sesión</summary>
          <p>La aplicación guarda el token de sesión y los datos de la cuenta asociados a la sesión en el almacenamiento
            de sesión de la pestaña para mantener el acceso. Al cerrar sesión, se elimina esta información del navegador.</p>
        </details>
      </div>
    </div>
  </footer>;
}
