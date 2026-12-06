import React from "react";
import { fechaLarga, intervalo } from "./horas";

export default function DetallesFranja({ seleccion, zona }) {
  return <div className="slot-details">
    <p>{fechaLarga(seleccion.fecha)}</p>
    <p className="slot-summary-time">{intervalo(seleccion, zona)} <span>· {(Date.parse(seleccion.fin) - Date.parse(seleccion.inicio)) / 60000} min</span></p>
  </div>;
}
