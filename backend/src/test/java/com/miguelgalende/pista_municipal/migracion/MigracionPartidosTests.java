package com.miguelgalende.pista_municipal.migracion;

import static org.assertj.core.api.Assertions.assertThat;
import java.sql.DriverManager;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.bson.Document;
import org.junit.jupiter.api.Test;

class MigracionPartidosTests {
    @Test
    void transformaUnaBaseAnteriorConPartidoYReservaManual() throws Exception {
        try (var origen = DriverManager.getConnection("jdbc:h2:mem:migracion-" + UUID.randomUUID(), "sa", "");
             var sql = origen.createStatement();
             var esquema = getClass().getResourceAsStream("/schema.sql")) {
            for (String orden : new String(esquema.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).split(";")) {
                if (!orden.isBlank()) sql.execute(orden);
            }
            sql.executeUpdate("""
                    INSERT INTO usuarios (email, password_hash, credencial, rol, alias_publico)
                    VALUES ('vecino@example.test', 'hash', 'credencial', 'VECINO', 'Ana'),
                           ('admin@example.test', 'hash', 'credencial', 'ADMIN', NULL)
                    """);
            sql.execute("ALTER TABLE reservas DROP COLUMN tipo_partido");
            sql.execute("ALTER TABLE confirmaciones_rechazadas DROP COLUMN tipo_partido");
            var partido = UUID.randomUUID();
            var id = UUID.randomUUID();
            try (var insertar = origen.prepareStatement("""
                    INSERT INTO reservas (id, vecino, clave, inicio, fin, origen, gestionado_por, partido_publico, posicion_organizador)
                    VALUES (?, 'vecino@example.test', 'original', ?, ?, 'MANUAL', 'admin@example.test', ?, 1)
                    """)) {
                insertar.setObject(1, id);
                insertar.setObject(2, OffsetDateTime.parse("2026-07-02T08:00:00Z"));
                insertar.setObject(3, OffsetDateTime.parse("2026-07-02T08:30:00Z"));
                insertar.setObject(4, partido);
                insertar.executeUpdate();
            }
            try (var insertar = origen.prepareStatement("INSERT INTO plazas_partido VALUES (?, 1, 'vecino@example.test')")) {
                insertar.setObject(1, partido);
                insertar.executeUpdate();
            }
            var datos = ImportarH2.preparar(origen);
            assertThat(datos.get("usuarios")).hasSize(2);
            var reserva = datos.get("reservas").getFirst();
            assertThat(reserva.getString("_id")).isEqualTo(id.toString());
            assertThat(reserva.getString("gestionado_por")).isEqualTo("admin@example.test");
            assertThat(reserva.getString("tipo_partido")).isEqualTo("AMISTOSO");
            assertThat(reserva.getList("plazas", Document.class)).containsExactly(new Document("posicion", 1)
                    .append("usuario", "vecino@example.test"));
        }
    }
}
