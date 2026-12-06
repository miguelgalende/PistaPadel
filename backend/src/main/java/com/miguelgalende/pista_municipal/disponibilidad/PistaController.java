package com.miguelgalende.pista_municipal.disponibilidad;

import com.miguelgalende.pista_municipal.configuracion.PistaConfig;
import com.miguelgalende.pista_municipal.reserva.Reservas;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
class PistaController {

    record Portada(String nombre, String ubicacion, String zona, LocalDate hoy, LocalDate ultimaFecha,
                   int duracion, int antelacion, int cancelacion, int limite, List<String> normas) {}

    private final Reservas reservas;
    private final PistaConfig config;
    private final Clock reloj;

    PistaController(Reservas reservas, PistaConfig config, Clock reloj) {
        this.reservas = reservas;
        this.config = config;
        this.reloj = reloj;
    }

    @GetMapping("/pista")
    Portada portada() {
        var hoy = reloj.instant().atZone(config.zona()).toLocalDate();
        return new Portada(config.nombre(), config.ubicacion(), config.zona().getId(), hoy,
                hoy.plusDays(config.antelacion()), PistaConfig.MINUTOS_POR_BLOQUE, config.antelacion(),
                config.cancelacion(), PistaConfig.MAX_RESERVAS_ACTIVAS, config.normas());
    }

    @GetMapping("/disponibilidad")
    List<Reservas.Franja> disponibilidad(@RequestParam LocalDate fecha) {
        return reservas.disponibilidad(fecha);
    }
}
