package com.miguelgalende.pista_municipal.reserva;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
class ReservasController {
    private final Reservas reservas;

    ReservasController(Reservas reservas) {
        this.reservas = reservas;
    }

    @GetMapping("/reservas")
    List<Reservas.Reserva> propias(Principal vecino) {
        return reservas.historial(vecino.getName());
    }

    @PostMapping("/reservas")
    @ResponseStatus(HttpStatus.CREATED)
    Reservas.Reserva confirmar(Principal vecino, @RequestHeader("Idempotency-Key") String clave,
                                @Valid @RequestBody Reservas.Peticion peticion, HttpServletRequest solicitud) {
        if (solicitud.isUserInRole("ADMIN") && peticion.modalidad() != Reservas.Modalidad.ABIERTA) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "La cuenta de administración solo puede publicar partidos abiertos.");
        }
        return reservas.confirmar(vecino.getName(), clave, peticion).paraUsuario(vecino.getName(), false);
    }

    @DeleteMapping("/reservas/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancelar(Principal vecino, @PathVariable UUID id) {
        reservas.cancelar(id, vecino.getName(), "Cancelada por el vecino");
    }
}
