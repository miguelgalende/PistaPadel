package com.miguelgalende.pista_municipal.reserva;

import com.miguelgalende.pista_municipal.configuracion.AlmacenMongo;
import com.miguelgalende.pista_municipal.configuracion.PistaConfig;
import java.time.Instant;
import org.bson.conversions.Bson;
import org.springframework.stereotype.Component;

import static com.mongodb.client.model.Filters.*;
import static com.miguelgalende.pista_municipal.configuracion.AlmacenMongo.fecha;

@Component
class AgendaPista {
    private final AlmacenMongo db;
    private final PistaConfig pista;

    AgendaPista(AlmacenMongo db, PistaConfig pista) {
        this.db = db;
        this.pista = pista;
    }

    static Bson deUsuario(String usuario) {
        return or(eq("vecino", usuario), eq("plazas.usuario", usuario));
    }

    String limite(String usuario, Instant inicio, Instant ahora) {
        var dia = inicio.atZone(pista.zona()).toLocalDate();
        var desde = dia.atStartOfDay(pista.zona()).toInstant();
        var hasta = dia.plusDays(1).atStartOfDay(pista.zona()).toInstant();
        var propias = and(eq("motivo_cancelacion", null), deUsuario(usuario));
        if (db.contar("reservas", and(propias, gte("inicio", fecha(desde)), lt("inicio", fecha(hasta)))) > 0) {
            return "Ya tienes una reserva para ese día";
        }
        if (db.contar("reservas", and(propias, gt("fin", fecha(ahora)))) >= PistaConfig.MAX_RESERVAS_ACTIVAS) {
            return "Has alcanzado el límite de reservas activas";
        }
        return null;
    }
}
