package com.miguelgalende.pista_municipal.reserva;

import com.miguelgalende.pista_municipal.configuracion.PistaConfig;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.security.Principal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
class GestionMunicipalController {

    record BloqueoLocal(@NotNull LocalDateTime inicio,
                        @NotNull LocalDateTime fin,
                        @NotBlank @Size(max = 300) String motivo) {}

    private final Reservas reservas;
    private final PistaConfig config;

    GestionMunicipalController(Reservas reservas, PistaConfig config) {
        this.reservas = reservas;
        this.config = config;
    }

    @GetMapping("/admin/reservas")
    List<Reservas.Reserva> todas() {
        return reservas.todas();
    }

    @PostMapping("/admin/reservas/{id}/cancelacion")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancelarMunicipal(@PathVariable UUID id, @Valid @RequestBody Reservas.Motivo motivo) {
        reservas.cancelar(id, null, motivo.motivo().strip());
    }

    @GetMapping("/admin/horarios")
    List<Reservas.Dia> horarios() {
        return reservas.horarios();
    }

    @PutMapping("/admin/horarios")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void horarios(@Valid @RequestBody Reservas.Dia dia) {
        reservas.cambiarHorario(dia);
    }

    @GetMapping("/admin/bloqueos")
    List<Reservas.BloqueoGuardado> bloqueos() {
        return reservas.bloqueos();
    }

    @PostMapping("/admin/bloqueos")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void bloquear(@Valid @RequestBody BloqueoLocal bloqueo) {
        if (config.zona().getRules().getValidOffsets(bloqueo.inicio()).isEmpty()
                || config.zona().getRules().getValidOffsets(bloqueo.fin()).isEmpty()
                || !bloqueo.inicio().isBefore(bloqueo.fin())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El intervalo local no es válido en la zona de la pista");
        }
        reservas.bloquear(new Reservas.Bloqueo(bloqueo.inicio().atZone(config.zona()).toInstant(),
                bloqueo.fin().atZone(config.zona()).withLaterOffsetAtOverlap().toInstant(), bloqueo.motivo()));
    }

    @DeleteMapping("/admin/bloqueos/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void quitarBloqueo(@PathVariable UUID id) {
        reservas.quitarBloqueo(id);
    }

    @ExceptionHandler(Reservas.BloqueoConReservas.class)
    ResponseEntity<Map<String, Object>> bloqueoConReservas(Reservas.BloqueoConReservas fallo) {
        return ResponseEntity.status(fallo.getStatusCode()).body(Map.of(
                "message", fallo.getReason(), "detalles", Map.of("reservas", fallo.reservas())));
    }
}
