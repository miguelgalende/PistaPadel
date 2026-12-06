import React from "react";
import "./partidos.css";

// En el plano, la pareja A mira hacia abajo y la B hacia arriba.
const mitades = [
  { lado: "A", roles: ["Drive", "Revés"] },
  { lado: "B", roles: ["Revés", "Drive"] },
];
export const posiciones = mitades.flatMap(({ lado, roles }) => roles.map(rol => "Lado " + lado + ", " + rol));

export function CampoAlias({ valor, cambiar }) {
  return <label>Alias público
    <input required maxLength={32} value={valor} onChange={e => cambiar(e.target.value)}
      placeholder="Por ejemplo, Ana G." autoComplete="nickname" />
    <small>Se mostrará en tu plaza. Usa letras, sin datos de contacto.</small>
  </label>;
}

export default function PistaPlazas({ ocupadas, seleccion, elegir, deshabilitada }) {
  const yaParticipa = ocupadas.some(plaza => plaza.mia);
  return <div className="pista-plazas" role="group" aria-label="Posiciones en la pista">
    {mitades.map(({ lado, roles }, mitad) => <div className="mitad-pista" key={lado}>
      <span className="lado-pista">Lado {lado}</span>
      <div className="pareja-pista">{roles.map((rol, columna) => {
        const posicion = 2 * mitad + columna + 1;
        const ocupante = ocupadas.find(p => p.posicion === posicion);
        return ocupante
          ? <div key={posicion} className="plaza ocupada" role="group" aria-label={posiciones[posicion - 1]}>
              <small>{rol}</small><strong>{ocupante.alias}</strong>{ocupante.mia && <small>Tu plaza</small>}
            </div>
          : <button type="button" className="plaza libre" key={posicion} onClick={() => elegir(posicion)}
              aria-label={"Elegir plaza · " + posiciones[posicion - 1]} aria-pressed={seleccion === posicion}
              disabled={deshabilitada || yaParticipa}>
              <small>{rol}</small><strong>{seleccion === posicion ? "Elegida" : "Libre"}</strong>
            </button>;
      })}</div>
    </div>)}
  </div>;
}
