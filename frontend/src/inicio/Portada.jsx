import React from "react";
import { textoInterfaz } from "../services/textosInterfaz";
import ilustracion from "./padel.jpg";
import "./portada.css";

export default function Portada({ pista, abrirAcceso, abrirRegistro }) {
  return <section className="portada" aria-labelledby="titulo-portada">
    <div className="portada-texto">
      <h1 id="titulo-portada">Reserva tu pista <span>de pádel</span></h1>
      <p className="portada-intro">Entra para ver los horarios disponibles y elegir cuándo jugar.</p>
      <div className="portada-acciones">
        <button className="portada-reservar" onClick={abrirAcceso}>Iniciar sesión para reservar</button>
        <button className="text-button" onClick={abrirRegistro}>Crear cuenta</button>
      </div>
      {pista?.ubicacion && <p className="portada-direccion">{textoInterfaz(pista.ubicacion)}</p>}
    </div>
    <img className="portada-ilustracion" src={ilustracion} alt="" width="1254" height="1254" />
  </section>;
}
