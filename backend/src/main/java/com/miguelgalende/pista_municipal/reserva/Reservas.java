package com.miguelgalende.pista_municipal.reserva;

import static org.springframework.http.HttpStatus.*;
import static com.miguelgalende.pista_municipal.configuracion.PistaConfig.MINUTOS_POR_BLOQUE;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.miguelgalende.pista_municipal.configuracion.PistaConfig;
import com.miguelgalende.pista_municipal.disponibilidad.Disponibilidad;
import com.miguelgalende.pista_municipal.disponibilidad.Disponibilidad.Tramo;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class Reservas {
    public enum Estado { LIBRE, OCUPADA, BLOQUEADA, NO_RESERVABLE }
    public record Franja(Instant inicio, Instant fin, Estado estado) {}
    record Dia(@Min(1) @Max(7) int dia, @NotNull LocalTime apertura, @NotNull LocalTime cierre) {}
    record Bloqueo(@NotNull Instant inicio, @NotNull Instant fin, @NotBlank @Size(max = 300) String motivo) {}
    record BloqueoGuardado(UUID id, Instant inicio, Instant fin, String motivo) {}
    record Motivo(@NotBlank @Size(max = 300) String motivo) {}
    enum Modalidad { PRIVADA, ABIERTA }
    enum TipoPartido { AMISTOSO, COMPETITIVO }
    record Peticion(@NotNull Instant inicio, @Min(1) @Max(3) Integer bloques, Modalidad modalidad,
                    @Min(1) @Max(4) Integer posicion, TipoPartido tipoPartido) {}
    record Reserva(UUID id, String vecino, Instant inicio, Instant fin, String motivoCancelacion,
                   boolean cancelable, @JsonInclude(JsonInclude.Include.NON_NULL) String origen,
                   @JsonInclude(JsonInclude.Include.NON_NULL) String gestionadoPor, @JsonIgnore Integer bloques,
                   UUID partido, @JsonIgnore Integer posicionOrganizador, String tipo, String tipoPartido) {
        Reserva paraUsuario(String usuario) {
            boolean titular = vecino.equals(usuario);
            return new Reserva(titular ? id : partido, titular ? vecino : null, inicio, fin, motivoCancelacion,
                    !titular || cancelable, null, null, bloques, partido, posicionOrganizador, titular ? tipo : "PARTICIPANTE", tipoPartido);
        }
    }

    private record Rechazo(Instant inicio, Integer bloques, String motivo, Integer posicion, String tipoPartido) {}

    record ReservaSolapada(UUID id, String vecino, Instant inicio, Instant fin) {}

    static class BloqueoConReservas extends ResponseStatusException {
        private final List<ReservaSolapada> reservas;

        BloqueoConReservas(List<ReservaSolapada> reservas) {
            super(CONFLICT, "No se aplicó el bloqueo. El intervalo coincide con reservas confirmadas.");
            this.reservas = reservas;
        }

        List<ReservaSolapada> reservas() {
            return reservas;
        }
    }

    private static class RechazoConfirmacion extends ResponseStatusException {
        RechazoConfirmacion(String motivo) {
            super(CONFLICT, motivo);
        }
    }

    private final JdbcTemplate db;
    private final PistaConfig pista;
    private final Clock reloj;

    private final AgendaPista agenda;
    private final Partidos partidos;

    Reservas(JdbcTemplate db, PistaConfig pista, Clock reloj, AgendaPista agenda, Partidos partidos) {
        this.agenda = agenda;
        this.partidos = partidos;
        this.db = db;
        this.pista = pista;
        this.reloj = reloj;
    }

    @Transactional
    public List<Franja> disponibilidad(LocalDate fecha) {
        agenda.bloquearCambios();
        Instant ahora = reloj.instant();
        validarFecha(fecha, ahora);
        return franjas(fecha, ahora);
    }

    private List<Franja> franjas(LocalDate fecha, Instant ahora) {
        var horario = horario(fecha.getDayOfWeek().getValue());
        if (!horario.apertura().isBefore(horario.cierre())) return List.of();

        var inicioDia = fecha.atStartOfDay(pista.zona()).toInstant();
        var finDia = fecha.plusDays(1).atStartOfDay(pista.zona()).toInstant();
        var ocupadas = tramos("reservas", inicioDia, finDia);
        var bloqueadas = tramos("bloqueos", inicioDia, finDia);

        return Disponibilidad.bloques(fecha, horario.apertura(), horario.cierre(), pista.zona(), MINUTOS_POR_BLOQUE)
                .stream().map(tramo -> new Franja(tramo.inicio(), tramo.fin(),
                        estado(tramo, ahora, ocupadas, bloqueadas))).toList();
    }

    private Estado estado(Tramo tramo, Instant ahora, List<Tramo> ocupadas, List<Tramo> bloqueadas) {
        if (bloqueadas.stream().anyMatch(tramo::coincide)) return Estado.BLOQUEADA;
        if (ocupadas.stream().anyMatch(tramo::coincide)) return Estado.OCUPADA;
        return tramo.inicio().isAfter(ahora) ? Estado.LIBRE : Estado.NO_RESERVABLE;
    }

    private List<Tramo> tramos(String tabla, Instant inicio, Instant fin) {
        String sql = "SELECT inicio, fin FROM " + tabla + " WHERE inicio < ? AND fin > ?";
        if (tabla.equals("reservas")) sql += " AND motivo_cancelacion IS NULL";
        return db.query(sql, (row, index) -> new Tramo(instante(row, "inicio"), instante(row, "fin")),
                utc(fin), utc(inicio));
    }

    @Transactional(noRollbackFor = RechazoConfirmacion.class)
    public Reserva confirmar(String vecino, String clave, Peticion peticion) {
        var inicio = peticion.inicio();
        var solicitados = peticion.bloques();
        var posicion = peticion.posicion();
        if ((peticion.modalidad() == Modalidad.ABIERTA) != (posicion != null)) {
            throw error(BAD_REQUEST, "Elige una posición solo para el partido abierto");
        }
        if (posicion == null && peticion.tipoPartido() != null) {
            throw error(BAD_REQUEST, "El tipo de partido solo se admite para partidos abiertos");
        }
        String tipoPartido = posicion == null ? null :
                (peticion.tipoPartido() == null ? TipoPartido.AMISTOSO : peticion.tipoPartido()).name();
        int bloques = solicitados == null ? 1 : solicitados;
        if (!clave.matches("[!-~]{1,128}")) throw error(BAD_REQUEST, "Idempotency-Key inválida");
        if (bloques < 1 || bloques > 3) throw error(BAD_REQUEST, "Elige entre uno y tres bloques");
        agenda.bloquearCambios();

        var fin = inicio.plus(Duration.ofMinutes((long) bloques * MINUTOS_POR_BLOQUE));
        var anterior = consultar("vecino = ? AND clave = ?", vecino, clave).stream().findFirst();
        if (anterior.isPresent()) {
            var guardada = anterior.get();
            boolean reintentoAnterior = solicitados == null && guardada.bloques() == null;
            verificarReintento(inicio.equals(guardada.inicio()) && (reintentoAnterior || fin.equals(guardada.fin()))
                    && java.util.Objects.equals(posicion, guardada.posicionOrganizador())
                    && java.util.Objects.equals(tipoPartido, guardada.tipoPartido()));
            return guardada;
        }

        var rechazo = db.query("""
                SELECT inicio, bloques, motivo, posicion_organizador, tipo_partido FROM confirmaciones_rechazadas WHERE vecino = ? AND clave = ?
                """, (row, index) -> new Rechazo(instante(row, "inicio"), row.getObject("bloques", Integer.class),
                        row.getString("motivo"), row.getObject("posicion_organizador", Integer.class),
                        row.getString("tipo_partido")), vecino, clave).stream().findFirst();
        if (rechazo.isPresent()) {
            var guardado = rechazo.get();
            verificarReintento(inicio.equals(guardado.inicio()) &&
                    (guardado.bloques() == null ? solicitados == null : bloques == guardado.bloques())
                    && java.util.Objects.equals(posicion, guardado.posicion())
                    && java.util.Objects.equals(tipoPartido, guardado.tipoPartido()));
            throw new RechazoConfirmacion(guardado.motivo());
        }

        Instant ahora = reloj.instant();
        var fecha = inicio.atZone(pista.zona()).toLocalDate();
        validarFecha(fecha, ahora);
        var seleccion = franjas(fecha, ahora).stream()
                .filter(f -> !f.inicio().isBefore(inicio) && !f.fin().isAfter(fin)).toList();
        if (seleccion.size() != bloques || !seleccion.getFirst().inicio().equals(inicio)
                || !seleccion.getLast().fin().equals(fin) || seleccion.stream().anyMatch(f -> f.estado() != Estado.LIBRE)) {
            throw rechazar(vecino, clave, inicio, bloques, posicion, tipoPartido, "La franja ya no está disponible");
        }
        var limite = agenda.limite(vecino, inicio, ahora);
        if (limite != null) throw rechazar(vecino, clave, inicio, bloques, posicion, tipoPartido, limite);

        var id = UUID.randomUUID();
        var partido = posicion == null ? null : UUID.randomUUID();
        db.update("""
                INSERT INTO reservas (id, vecino, clave, inicio, fin, bloques, partido_publico, posicion_organizador, tipo_partido)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, vecino, clave, utc(inicio), utc(fin), bloques, partido, posicion, tipoPartido);
        if (partido != null) partidos.ocupar(partido, posicion, vecino);
        return consultar("id = ?", id).getFirst();
    }

    private static void verificarReintento(boolean mismaSolicitud) {
        if (!mismaSolicitud) throw error(CONFLICT, "La clave ya se usó para otra confirmación");
    }

    private RechazoConfirmacion rechazar(String vecino, String clave, Instant inicio, int bloques, Integer posicion, String tipoPartido, String motivo) {
        db.update("INSERT INTO confirmaciones_rechazadas (vecino, clave, inicio, motivo, bloques, posicion_organizador, tipo_partido) VALUES (?, ?, ?, ?, ?, ?, ?)",
                vecino, clave, utc(inicio), motivo, bloques, posicion, tipoPartido);
        return new RechazoConfirmacion(motivo);
    }

    List<Reserva> proximas(String vecino) {
        return consultar(AgendaPista.DE_USUARIO + " AND inicio > ? AND motivo_cancelacion IS NULL", vecino, vecino, utc(reloj.instant()))
                .stream().map(reserva -> reserva.paraUsuario(vecino)).toList();
    }

    List<Reserva> todas() {
        return consultar("1 = 1");
    }

    @Transactional
    public void cancelar(UUID id, String vecino, String motivo) {
        agenda.bloquearCambios();
        var reserva = consultar("id = ?", id).stream().findFirst()
                .orElseThrow(() -> error(NOT_FOUND, "Reserva no encontrada"));
        if (vecino != null && !vecino.equals(reserva.vecino())) throw error(FORBIDDEN, "La reserva pertenece a otro vecino");
        if (reserva.motivoCancelacion() != null) return;
        if (!reserva.inicio().isAfter(reloj.instant())) throw error(CONFLICT, "La reserva ya ha comenzado");
        if (vecino != null && !reserva.cancelable()) throw error(CONFLICT, "El plazo de cancelación ha terminado");
        db.update("UPDATE reservas SET motivo_cancelacion = ? WHERE id = ?", motivo, id);
        if (reserva.partido() != null) db.update("DELETE FROM plazas_partido WHERE partido = ?", reserva.partido());
    }

    private List<Reserva> consultar(String filtro, Object... args) {
        Instant ahora = reloj.instant();
        return db.query("SELECT * FROM reservas WHERE " + filtro + " ORDER BY inicio", (row, index) -> {
            var inicio = instante(row, "inicio");
            var motivo = row.getString("motivo_cancelacion");
            var plazo = inicio.atZone(pista.zona()).minusHours(pista.cancelacion()).toInstant();
            return new Reserva(row.getObject("id", UUID.class), row.getString("vecino"), inicio, instante(row, "fin"),
                    motivo, motivo == null && inicio.isAfter(ahora) && !ahora.isAfter(plazo),
                    row.getString("origen"), row.getString("gestionado_por"), row.getObject("bloques", Integer.class),
                    row.getObject("partido_publico", UUID.class), row.getObject("posicion_organizador", Integer.class),
                    row.getObject("partido_publico") == null ? "PRIVADA" : "ORGANIZADOR", row.getString("tipo_partido"));
        }, args);
    }

    List<Dia> horarios() {
        var guardados = db.query("SELECT * FROM horarios", (row, index) -> new Dia(row.getInt("dia"),
                row.getObject("apertura", LocalTime.class), row.getObject("cierre", LocalTime.class)));
        Map<Integer, Dia> porDia = new java.util.HashMap<>();
        guardados.forEach(dia -> porDia.put(dia.dia(), dia));
        return java.util.stream.IntStream.rangeClosed(1, 7)
                .mapToObj(dia -> porDia.getOrDefault(dia, horarioDemo(dia))).toList();
    }

    private Dia horario(int dia) {
        return horarios().get(dia - 1);
    }

    private Dia horarioDemo(int dia) {
        return new Dia(dia, LocalTime.of(9, 0), LocalTime.of(21, 0));
    }

    @Transactional
    public void cambiarHorario(Dia dia) {
        if (dia.apertura().isAfter(dia.cierre()) || dia.apertura().getSecond() != 0 || dia.cierre().getSecond() != 0
                || dia.apertura().getNano() != 0 || dia.cierre().getNano() != 0) {
            throw error(BAD_REQUEST, "Introduce horas y minutos con el cierre igual o posterior a la apertura");
        }
        agenda.bloquearCambios();
        for (var reserva : consultar("inicio > ? AND motivo_cancelacion IS NULL", utc(reloj.instant()))) {
            var fecha = reserva.inicio().atZone(pista.zona()).toLocalDate();
            if (fecha.getDayOfWeek().getValue() == dia.dia() &&
                    !Disponibilidad.horario(fecha, dia.apertura(), dia.cierre(), pista.zona())
                            .contiene(new Tramo(reserva.inicio(), reserva.fin()))) {
                throw error(CONFLICT, "El horario dejaría fuera una reserva vigente");
            }
        }
        db.update("MERGE INTO horarios (dia, apertura, cierre) KEY (dia) VALUES (?, ?, ?)",
                dia.dia(), dia.apertura(), dia.cierre());
    }

    List<BloqueoGuardado> bloqueos() {
        return db.query("SELECT * FROM bloqueos WHERE fin > ? ORDER BY inicio", (row, index) ->
                new BloqueoGuardado(row.getObject("id", UUID.class), instante(row, "inicio"),
                        instante(row, "fin"), row.getString("motivo")), utc(reloj.instant()));
    }

    @Transactional
    public void bloquear(Bloqueo bloqueo) {
        agenda.bloquearCambios();
        if (!bloqueo.inicio().isBefore(bloqueo.fin()) || !bloqueo.fin().isAfter(reloj.instant())) {
            throw error(BAD_REQUEST, "Introduce un intervalo válido que termine en el futuro");
        }
        var solapadas = consultar("inicio < ? AND fin > ? AND motivo_cancelacion IS NULL",
                utc(bloqueo.fin()), utc(bloqueo.inicio())).stream()
                .map(reserva -> new ReservaSolapada(reserva.id(), reserva.vecino(), reserva.inicio(), reserva.fin()))
                .toList();
        if (!solapadas.isEmpty()) throw new BloqueoConReservas(solapadas);
        db.update("INSERT INTO bloqueos VALUES (?, ?, ?, ?)", UUID.randomUUID(),
                utc(bloqueo.inicio()), utc(bloqueo.fin()), bloqueo.motivo().strip());
    }

    @Transactional
    public void quitarBloqueo(UUID id) {
        agenda.bloquearCambios();
        db.update("DELETE FROM bloqueos WHERE id = ?", id);
    }

    private void validarFecha(LocalDate fecha, Instant ahora) {
        var hoy = ahora.atZone(pista.zona()).toLocalDate();
        if (fecha.isBefore(hoy) || fecha.isAfter(hoy.plusDays(pista.antelacion()))) {
            throw error(BAD_REQUEST, "Fecha fuera del periodo de reserva");
        }
    }

    private static Instant instante(ResultSet row, String columna) throws SQLException {
        return row.getObject(columna, OffsetDateTime.class).toInstant();
    }

    private static OffsetDateTime utc(Instant instante) {
        return instante.atOffset(ZoneOffset.UTC);
    }

    private static ResponseStatusException error(HttpStatus codigo, String mensaje) {
        return new ResponseStatusException(codigo, mensaje);
    }
}
