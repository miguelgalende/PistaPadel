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
import com.miguelgalende.pista_municipal.configuracion.AlmacenMongo;
import org.bson.Document;
import org.bson.conversions.Bson;
import static com.mongodb.client.model.Filters.*;
import static com.mongodb.client.model.Sorts.ascending;
import static com.mongodb.client.model.Updates.*;
import static com.miguelgalende.pista_municipal.configuracion.AlmacenMongo.*;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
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
        Reserva paraUsuario(String usuario, boolean puedeDejarPlaza) {
            boolean titular = vecino.equals(usuario);
            return new Reserva(titular ? id : partido, titular ? vecino : null, inicio, fin, motivoCancelacion,
                    titular ? cancelable : puedeDejarPlaza, null, null, bloques, partido, posicionOrganizador, titular ? tipo : "PARTICIPANTE", tipoPartido);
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

    private final AlmacenMongo db;
    private final PistaConfig pista;
    private final Clock reloj;

    private final AgendaPista agenda;
    private final Partidos partidos;

    Reservas(AlmacenMongo db, PistaConfig pista, Clock reloj, AgendaPista agenda, Partidos partidos) {
        this.agenda = agenda;
        this.partidos = partidos;
        this.db = db;
        this.pista = pista;
        this.reloj = reloj;
    }

    public List<Franja> disponibilidad(LocalDate fecha) {
        return db.transaccionPista(() -> {
            Instant ahora = reloj.instant();
            validarFecha(fecha, ahora);
            return franjas(fecha, ahora);
        });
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
        Bson filtro = and(lt("inicio", fecha(fin)), gt("fin", fecha(inicio)));
        if (tabla.equals("reservas")) filtro = and(filtro, eq("motivo_cancelacion", null));
        return db.buscar(tabla, filtro, ascending("inicio")).stream()
                .map(row -> new Tramo(instante(row, "inicio"), instante(row, "fin"))).toList();
    }

    public Reserva confirmar(String vecino, String clave, Peticion peticion) {
        Object resultado = db.transaccionPista(() -> {
            try {
                return confirmarEnTransaccion(vecino, clave, peticion);
            } catch (RechazoConfirmacion rechazo) {
                return rechazo;
            }
        });
        if (resultado instanceof RechazoConfirmacion rechazo) throw rechazo;
        return (Reserva) resultado;
    }

    private Reserva confirmarEnTransaccion(String vecino, String clave, Peticion peticion) {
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

        var fin = inicio.plus(Duration.ofMinutes((long) bloques * MINUTOS_POR_BLOQUE));
        var anterior = consultar(and(eq("vecino", vecino), eq("clave", clave))).stream().findFirst();
        if (anterior.isPresent()) {
            var guardada = anterior.get();
            boolean reintentoAnterior = solicitados == null && guardada.bloques() == null;
            verificarReintento(inicio.equals(guardada.inicio()) && (reintentoAnterior || fin.equals(guardada.fin()))
                    && java.util.Objects.equals(posicion, guardada.posicionOrganizador())
                    && java.util.Objects.equals(tipoPartido, guardada.tipoPartido()));
            return guardada;
        }

        var rechazo = db.uno("confirmaciones_rechazadas", and(eq("vecino", vecino), eq("clave", clave)));
        if (rechazo != null) {
            var guardado = new Rechazo(instante(rechazo, "inicio"), rechazo.getInteger("bloques"),
                    rechazo.getString("motivo"), rechazo.getInteger("posicion_organizador"), rechazo.getString("tipo_partido"));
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
        db.insertar("reservas", new Document("_id", id.toString()).append("vecino", vecino)
                .append("clave", clave).append("inicio", fecha(inicio)).append("fin", fecha(fin))
                .append("bloques", bloques).append("origen", "ONLINE")
                .append("partido_publico", partido == null ? null : partido.toString())
                .append("posicion_organizador", posicion).append("tipo_partido", tipoPartido));
        if (partido != null) partidos.ocupar(partido, posicion, vecino);
        return consultar(eq("_id", id.toString())).getFirst();
    }

    private static void verificarReintento(boolean mismaSolicitud) {
        if (!mismaSolicitud) throw error(CONFLICT, "La clave ya se usó para otra confirmación");
    }

    private RechazoConfirmacion rechazar(String vecino, String clave, Instant inicio, int bloques, Integer posicion, String tipoPartido, String motivo) {
        db.insertar("confirmaciones_rechazadas", new Document("vecino", vecino).append("clave", clave)
                .append("inicio", fecha(inicio)).append("motivo", motivo).append("bloques", bloques)
                .append("posicion_organizador", posicion).append("tipo_partido", tipoPartido));
        return new RechazoConfirmacion(motivo);
    }

    List<Reserva> historial(String vecino) {
        var ahora = reloj.instant();
        return consultar(AgendaPista.deUsuario(vecino)).stream()
                .map(reserva -> reserva.paraUsuario(vecino,
                        reserva.motivoCancelacion() == null && reserva.inicio().isAfter(ahora)))
                .toList();
    }

    List<Reserva> todas() {
        return consultar(empty());
    }

    public void cancelar(UUID id, String vecino, String motivo) {
        db.transaccionPista(() -> {
            var reserva = consultar(eq("_id", id.toString())).stream().findFirst()
                    .orElseThrow(() -> error(NOT_FOUND, "Reserva no encontrada"));
            if (vecino != null && !vecino.equals(reserva.vecino())) throw error(FORBIDDEN, "La reserva pertenece a otro vecino");
            if (reserva.motivoCancelacion() != null) return null;
            if (!reserva.inicio().isAfter(reloj.instant())) throw error(CONFLICT, "La reserva ya ha comenzado");
            if (vecino != null && !reserva.cancelable()) throw error(CONFLICT, "El plazo de cancelación ha terminado");
            db.guardar("reservas", eq("_id", id.toString()), combine(set("motivo_cancelacion", motivo), unset("plazas")), false);
            return null;
        });
    }

    private List<Reserva> consultar(Bson filtro) {
        Instant ahora = reloj.instant();
        return db.buscar("reservas", filtro, ascending("inicio")).stream().map(row -> {
            var inicio = instante(row, "inicio");
            var motivo = row.getString("motivo_cancelacion");
            var plazo = inicio.atZone(pista.zona()).minusHours(pista.cancelacion()).toInstant();
            return new Reserva(UUID.fromString(row.getString("_id")), row.getString("vecino"), inicio, instante(row, "fin"),
                    motivo, motivo == null && inicio.isAfter(ahora) && !ahora.isAfter(plazo),
                    row.getString("origen"), row.getString("gestionado_por"), row.getInteger("bloques"),
                    row.getString("partido_publico") == null ? null : UUID.fromString(row.getString("partido_publico")), row.getInteger("posicion_organizador"),
                    row.get("partido_publico") == null ? "PRIVADA" : "ORGANIZADOR", row.getString("tipo_partido"));
        }).toList();
    }

    List<Dia> horarios() {
        var guardados = db.buscar("horarios", empty(), ascending("dia")).stream()
                .map(row -> new Dia(row.getInteger("dia"), LocalTime.parse(row.getString("apertura")),
                        LocalTime.parse(row.getString("cierre")))).toList();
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

    public void cambiarHorario(Dia dia) {
        db.transaccionPista(() -> {
            if (dia.apertura().isAfter(dia.cierre()) || dia.apertura().getSecond() != 0 || dia.cierre().getSecond() != 0
                    || dia.apertura().getNano() != 0 || dia.cierre().getNano() != 0) {
                throw error(BAD_REQUEST, "Introduce horas y minutos con el cierre igual o posterior a la apertura");
            }
            for (var reserva : consultar(and(gt("inicio", fecha(reloj.instant())), eq("motivo_cancelacion", null)))) {
                var fecha = reserva.inicio().atZone(pista.zona()).toLocalDate();
                if (fecha.getDayOfWeek().getValue() == dia.dia() &&
                        !Disponibilidad.horario(fecha, dia.apertura(), dia.cierre(), pista.zona())
                                .contiene(new Tramo(reserva.inicio(), reserva.fin()))) {
                    throw error(CONFLICT, "El horario dejaría fuera una reserva vigente");
                }
            }
            db.guardar("horarios", eq("_id", dia.dia()), combine(set("dia", dia.dia()),
                    set("apertura", dia.apertura().toString()), set("cierre", dia.cierre().toString())), true);
            return null;
        });
    }

    List<BloqueoGuardado> bloqueos() {
        return db.buscar("bloqueos", gt("fin", fecha(reloj.instant())), ascending("inicio")).stream()
                .map(row -> new BloqueoGuardado(UUID.fromString(row.getString("_id")), instante(row, "inicio"),
                        instante(row, "fin"), row.getString("motivo"))).toList();
    }

    public void bloquear(Bloqueo bloqueo) {
        db.transaccionPista(() -> {
            if (!bloqueo.inicio().isBefore(bloqueo.fin()) || !bloqueo.fin().isAfter(reloj.instant())) {
                throw error(BAD_REQUEST, "Introduce un intervalo válido que termine en el futuro");
            }
            var solapadas = consultar(and(lt("inicio", fecha(bloqueo.fin())), gt("fin", fecha(bloqueo.inicio())),
                    eq("motivo_cancelacion", null))).stream()
                    .map(reserva -> new ReservaSolapada(reserva.id(), reserva.vecino(), reserva.inicio(), reserva.fin()))
                    .toList();
            if (!solapadas.isEmpty()) throw new BloqueoConReservas(solapadas);
            db.insertar("bloqueos", new Document("_id", UUID.randomUUID().toString())
                    .append("inicio", fecha(bloqueo.inicio())).append("fin", fecha(bloqueo.fin()))
                    .append("motivo", bloqueo.motivo().strip()));
            return null;
        });
    }

    public void quitarBloqueo(UUID id) {
        db.transaccionPista(() -> {
            db.borrar("bloqueos", eq("_id", id.toString()));
            return null;
        });
    }

    private void validarFecha(LocalDate fecha, Instant ahora) {
        var hoy = ahora.atZone(pista.zona()).toLocalDate();
        if (fecha.isBefore(hoy) || fecha.isAfter(hoy.plusDays(pista.antelacion()))) {
            throw error(BAD_REQUEST, "Fecha fuera del periodo de reserva");
        }
    }

    private static ResponseStatusException error(HttpStatus codigo, String mensaje) {
        return new ResponseStatusException(codigo, mensaje);
    }
}
