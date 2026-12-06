package com.miguelgalende.pista_municipal.reserva;

import com.miguelgalende.pista_municipal.configuracion.PistaConfig;
import java.time.Instant;
import java.time.ZoneOffset;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
class AgendaPista {
    // EXISTS cuenta una reserva solo una vez, incluso si su titular ocupa una plaza.
    static final String DE_USUARIO = """
            (vecino = ? OR EXISTS (SELECT 1 FROM plazas_partido p
             WHERE p.partido = reservas.partido_publico AND p.usuario = ?))
            """;
    private final JdbcTemplate db;
    private final PistaConfig pista;

    AgendaPista(JdbcTemplate db, PistaConfig pista) {
        this.db = db;
        this.pista = pista;
    }

    void bloquearCambios() {
        db.queryForObject("SELECT id FROM municipio WHERE id = 1 FOR UPDATE", Integer.class);
    }

    String limite(String usuario, Instant inicio, Instant ahora) {
        var dia = inicio.atZone(pista.zona()).toLocalDate();
        var desde = dia.atStartOfDay(pista.zona()).toOffsetDateTime();
        var hasta = dia.plusDays(1).atStartOfDay(pista.zona()).toOffsetDateTime();
        String consulta = "SELECT COUNT(*) FROM reservas WHERE motivo_cancelacion IS NULL AND " + DE_USUARIO;
        if (db.queryForObject(consulta + " AND inicio >= ? AND inicio < ?", Long.class,
                usuario, usuario, desde, hasta) > 0) return "Ya tienes una reserva para ese día";
        if (db.queryForObject(consulta + " AND fin > ?", Long.class, usuario, usuario,
                ahora.atOffset(ZoneOffset.UTC)) >= PistaConfig.MAX_RESERVAS_ACTIVAS) {
            return "Has alcanzado el límite de reservas activas";
        }
        return null;
    }
}
