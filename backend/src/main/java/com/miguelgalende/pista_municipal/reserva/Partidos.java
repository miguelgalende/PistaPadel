package com.miguelgalende.pista_municipal.reserva;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class Partidos {
    record Plaza(int posicion, String alias, boolean mia) {}
    record Ficha(UUID referencia, Instant inicio, Instant fin, String tipoPartido, List<Plaza> ocupadas) {}
    private record Vigente(String titular, Instant inicio) {}
    private final JdbcTemplate db;
    private final AgendaPista agenda;
    private final Clock reloj;

    Partidos(JdbcTemplate db, AgendaPista agenda, Clock reloj) {
        this.db = db;
        this.agenda = agenda;
        this.reloj = reloj;
    }

    List<Ficha> futuros(String usuario) {
        var fichas = new LinkedHashMap<UUID, Ficha>();
        db.query("""
                SELECT r.partido_publico, r.inicio, r.fin, r.tipo_partido, p.posicion, u.alias_publico, p.usuario = ? AS mia
                FROM reservas r JOIN plazas_partido p ON p.partido = r.partido_publico
                JOIN usuarios u ON u.email = p.usuario
                WHERE r.motivo_cancelacion IS NULL AND r.inicio > ? ORDER BY r.inicio, p.posicion
                """, row -> {
            var ref = row.getObject("partido_publico", UUID.class);
            var ficha = fichas.get(ref);
            if (ficha == null) {
                ficha = new Ficha(ref, row.getObject("inicio", OffsetDateTime.class).toInstant(),
                        row.getObject("fin", OffsetDateTime.class).toInstant(), row.getString("tipo_partido"), new ArrayList<>());
                fichas.put(ref, ficha);
            }
            ficha.ocupadas().add(new Plaza(row.getInt("posicion"), row.getString("alias_publico"), row.getBoolean("mia")));
        }, usuario, reloj.instant().atOffset(ZoneOffset.UTC));
        return List.copyOf(fichas.values());
    }

    void ocupar(UUID partido, int posicion, String usuario) {
        var alias = db.queryForObject("SELECT alias_publico FROM usuarios WHERE email = ?", String.class, usuario);
        if (alias == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Elige un alias público para participar.");
        db.update("INSERT INTO plazas_partido (partido, posicion, usuario) VALUES (?, ?, ?)", partido, posicion, usuario);
    }

    @Transactional
    public void unirse(UUID partido, int posicion, String usuario) {
        agenda.bloquearCambios();
        Instant ahora = reloj.instant();
        var vigente = vigente(partido, ahora);
        var plazas = db.query("SELECT posicion, usuario FROM plazas_partido WHERE partido = ?",
                (r, i) -> new Plaza(r.getInt("posicion"), null, usuario.equals(r.getString("usuario"))), partido);
        for (var plaza : plazas) {
            if (plaza.mia()) {
                if (plaza.posicion() == posicion) return;
                throw conflicto("Ya ocupas una plaza en este partido.");
            }
            if (plaza.posicion() == posicion) throw conflicto("Otra persona ha ocupado esa plaza. Elige otra.");
        }
        var limite = agenda.limite(usuario, vigente.inicio(), ahora);
        if (limite != null) throw conflicto(limite);
        ocupar(partido, posicion, usuario);
    }

    @Transactional
    public void retirarse(UUID partido, String usuario) {
        agenda.bloquearCambios();
        if (vigente(partido, reloj.instant()).titular().equals(usuario)) {
            throw conflicto("Organizas este partido. Puedes cancelarlo desde Mis reservas.");
        }
        db.update("DELETE FROM plazas_partido WHERE partido = ? AND usuario = ?", partido, usuario);
    }

    private Vigente vigente(UUID partido, Instant ahora) {
        return db.query("""
                SELECT vecino, inicio FROM reservas WHERE partido_publico = ?
                AND inicio > ? AND motivo_cancelacion IS NULL
                """, (r, i) -> new Vigente(r.getString("vecino"), r.getObject("inicio", OffsetDateTime.class).toInstant()),
                partido, ahora.atOffset(ZoneOffset.UTC)).stream().findFirst()
                .orElseThrow(() -> conflicto("El partido ya no está disponible."));
    }

    private ResponseStatusException conflicto(String mensaje) {
        return new ResponseStatusException(HttpStatus.CONFLICT, mensaje);
    }
}
