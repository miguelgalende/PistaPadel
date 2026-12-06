package com.miguelgalende.pista_municipal.disponibilidad;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

public final class Disponibilidad {
    private Disponibilidad() {}

    public record Tramo(Instant inicio, Instant fin) {
        public boolean contiene(Tramo otro) {
            return inicio.isBefore(fin) && !otro.inicio.isBefore(inicio) && !otro.fin.isAfter(fin);
        }

        public boolean coincide(Tramo otro) {
            return inicio.isBefore(otro.fin) && fin.isAfter(otro.inicio);
        }
    }

    // Adaptación del cálculo de bloques y del horario semanal de TeraPadel.
    public static List<Tramo> bloques(LocalDate fecha, LocalTime apertura, LocalTime cierre, ZoneId zona, int minutos) {
        var bloques = new ArrayList<Tramo>();
        var horario = horario(fecha, apertura, cierre, zona);
        var limite = horario.fin();
        var duracion = Duration.ofMinutes(minutos);
        for (var inicio = horario.inicio();
                !inicio.plus(duracion).isAfter(limite); inicio = inicio.plus(duracion)) {
            bloques.add(new Tramo(inicio, inicio.plus(duracion)));
        }
        return bloques;
    }

    public static Tramo horario(LocalDate fecha, LocalTime apertura, LocalTime cierre, ZoneId zona) {
        var inicio = fecha.atTime(apertura).atZone(zona).toInstant();
        var fin = apertura.isBefore(cierre)
                ? fecha.atTime(cierre).atZone(zona).withLaterOffsetAtOverlap().toInstant() : inicio;
        return new Tramo(inicio, fin);
    }
}
