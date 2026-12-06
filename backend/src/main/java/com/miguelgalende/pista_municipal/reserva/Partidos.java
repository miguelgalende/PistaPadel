package com.miguelgalende.pista_municipal.reserva;

import java.time.Clock;
import java.time.Instant;
import com.miguelgalende.pista_municipal.configuracion.AlmacenMongo;
import org.bson.Document;
import static com.mongodb.client.model.Filters.*;
import static com.mongodb.client.model.Sorts.ascending;
import static com.mongodb.client.model.Updates.*;
import static com.miguelgalende.pista_municipal.configuracion.AlmacenMongo.*;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
class Partidos {
    record Plaza(int posicion, String alias, boolean mia) {}
    record Ficha(UUID referencia, Instant inicio, Instant fin, String tipoPartido, List<Plaza> ocupadas) {}
    private final AlmacenMongo db;
    private final AgendaPista agenda;
    private final Clock reloj;

    Partidos(AlmacenMongo db, AgendaPista agenda, Clock reloj) {
        this.db = db;
        this.agenda = agenda;
        this.reloj = reloj;
    }

    List<Ficha> futuros(String usuario) {
        return db.buscar("reservas", and(ne("partido_publico", null), eq("motivo_cancelacion", null),
                gt("inicio", fecha(reloj.instant()))), ascending("inicio")).stream().map(reserva ->
                new Ficha(UUID.fromString(reserva.getString("partido_publico")), instante(reserva, "inicio"),
                        instante(reserva, "fin"), reserva.getString("tipo_partido"),
                        plazas(reserva).stream().sorted(java.util.Comparator.comparingInt(p -> p.getInteger("posicion")))
                                .map(p -> new Plaza(p.getInteger("posicion"), alias(p.getString("usuario")),
                                        p.getString("usuario").equals(usuario))).toList())).toList();
    }

    private static List<Document> plazas(Document reserva) {
        return reserva.getList("plazas", Document.class, List.of());
    }

    private String alias(String usuario) {
        return db.uno("usuarios", eq("_id", usuario)).getString("alias_publico");
    }

    void ocupar(UUID partido, int posicion, String usuario) {
        if (alias(usuario) == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Elige un alias público para participar.");
        db.guardar("reservas", eq("partido_publico", partido.toString()),
                push("plazas", new Document("posicion", posicion).append("usuario", usuario)), false);
    }

    public void unirse(UUID partido, int posicion, String usuario) {
        db.transaccionPista(() -> {
            Instant ahora = reloj.instant();
            var reserva = vigente(partido, ahora);
            for (var plaza : plazas(reserva)) {
                if (plaza.getString("usuario").equals(usuario)) {
                    if (plaza.getInteger("posicion") == posicion) return null;
                    throw conflicto("Ya ocupas una plaza en este partido.");
                }
                if (plaza.getInteger("posicion") == posicion) throw conflicto("Otra persona ha ocupado esa plaza. Elige otra.");
            }
            var limite = agenda.limite(usuario, instante(reserva, "inicio"), ahora);
            if (limite != null) throw conflicto(limite);
            ocupar(partido, posicion, usuario);
            return null;
        });
    }

    public void retirarse(UUID partido, String usuario) {
        db.transaccionPista(() -> {
            var reserva = vigente(partido, reloj.instant());
            if (reserva.getString("vecino").equals(usuario)) {
                throw conflicto("Organizas este partido. Puedes cancelarlo desde Mis reservas.");
            }
            db.guardar("reservas", eq("_id", reserva.getString("_id")), pull("plazas", new Document("usuario", usuario)), false);
            return null;
        });
    }

    private Document vigente(UUID partido, Instant ahora) {
        var reserva = db.uno("reservas", and(eq("partido_publico", partido.toString()),
                gt("inicio", fecha(ahora)), eq("motivo_cancelacion", null)));
        if (reserva == null) throw conflicto("El partido ya no está disponible.");
        return reserva;
    }

    private ResponseStatusException conflicto(String mensaje) {
        return new ResponseStatusException(HttpStatus.CONFLICT, mensaje);
    }
}
