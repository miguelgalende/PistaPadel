package com.miguelgalende.pista_municipal.reserva;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/partidos-abiertos")
class PartidosController {
    private final Partidos partidos;

    PartidosController(Partidos partidos) {
        this.partidos = partidos;
    }

    @GetMapping
    ResponseEntity<List<Partidos.Ficha>> futuros(Principal usuario) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(partidos.futuros(usuario == null ? null : usuario.getName()));
    }

    @PutMapping("/{referencia}/plazas/{posicion}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unirse(@PathVariable UUID referencia, @PathVariable @Min(1) @Max(4) int posicion, Principal usuario) {
        partidos.unirse(referencia, posicion, usuario.getName());
    }

    @DeleteMapping("/{referencia}/mi-plaza")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void salir(@PathVariable UUID referencia, Principal usuario) {
        partidos.retirarse(referencia, usuario.getName());
    }
}
