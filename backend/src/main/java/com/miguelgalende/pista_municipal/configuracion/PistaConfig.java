package com.miguelgalende.pista_municipal.configuracion;

import java.time.Clock;
import java.time.ZoneId;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@ConfigurationProperties("pista")
public record PistaConfig(String nombre, String ubicacion, ZoneId zona, int antelacion,
                   int cancelacion, List<String> normas) {
    public static final int MINUTOS_POR_BLOQUE = 30;
    public static final int MAX_RESERVAS_ACTIVAS = 3;

    public PistaConfig {
        if (antelacion < 1 || antelacion > 90 || cancelacion < 0) {
            throw new IllegalArgumentException("Reglas de reserva fuera del rango admitido");
        }
    }
}

@Configuration
@EnableConfigurationProperties(PistaConfig.class)
class RelojMunicipal {
    @Bean
    Clock reloj() {
        return Clock.systemUTC();
    }
}
