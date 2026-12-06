package com.miguelgalende.pista_municipal;

import static org.assertj.core.api.Assertions.assertThat;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

class MigracionPartidosTests {
    @Test
    void unaBaseAnteriorConDatosAdmiteDosArranques() {
        var origen = new DriverManagerDataSource("jdbc:h2:mem:migracion-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1", "sa", "");
        var db = new JdbcTemplate(origen);
        db.execute("CREATE TABLE usuarios(email VARCHAR(254) PRIMARY KEY, password_hash VARCHAR(100), credencial VARCHAR(36), rol VARCHAR(20))");
        db.execute("""
                CREATE TABLE reservas(id UUID PRIMARY KEY, vecino VARCHAR(254) REFERENCES usuarios(email), clave VARCHAR(128),
                inicio TIMESTAMP WITH TIME ZONE, fin TIMESTAMP WITH TIME ZONE, motivo_cancelacion VARCHAR(300),
                gestionado_por VARCHAR(254), origen VARCHAR(10), bloques INTEGER, UNIQUE(vecino, clave))
                """);
        db.update("INSERT INTO usuarios VALUES ('persona@example.test', 'hash', 'credencial', 'VECINO')");
        db.update("INSERT INTO usuarios VALUES ('admin@example.test', 'hash', 'credencial', 'ADMIN')");
        for (String tipo : new String[]{"ONLINE", "MANUAL"}) {
            db.update("""
                    INSERT INTO reservas (id, vecino, clave, inicio, fin, origen, gestionado_por)
                    VALUES (?, 'persona@example.test', ?, CURRENT_TIMESTAMP, DATEADD('HOUR', 1, CURRENT_TIMESTAMP), ?, ?)
                    """, UUID.randomUUID(), tipo, tipo, tipo.equals("MANUAL") ? "admin@example.test" : null);
        }
        var migracion = new ResourceDatabasePopulator(new ClassPathResource("schema.sql"));
        migracion.execute(origen);
        migracion.execute(origen);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM reservas WHERE partido_publico IS NULL", Integer.class)).isEqualTo(2);
        assertThat(db.queryForObject("SELECT gestionado_por FROM reservas WHERE origen = 'MANUAL'", String.class)).isEqualTo("admin@example.test");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM usuarios WHERE alias_publico IS NULL", Integer.class)).isEqualTo(2);
    }
}
