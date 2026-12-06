package com.miguelgalende.pista_municipal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoDatabase;
import org.bson.Document;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.junit.jupiter.api.AfterAll;
import static com.mongodb.client.model.Filters.*;
import static com.mongodb.client.model.Updates.*;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest(properties = {
        "jwt.secret=clave-ficticia-de-pruebas-pista-municipal",
        "pista.zona=Atlantic/Canary",
        "PISTA_CORREO_REMITENTE=municipio@example.test",
        "PISTA_URL_PUBLICA=https://pista.example.test",
        "pista.admin-email=municipal@example.test",
        "pista.admin-password=SoloPruebas2026"
})
@AutoConfigureMockMvc
class PistaMunicipalApplicationTests {
    @TestConfiguration
    static class Tiempo {
        @Bean @Primary
        Clock fijo() {
            return Clock.fixed(Instant.parse("2026-07-01T10:00:00Z"), ZoneOffset.UTC);
        }
    }

    @org.springframework.test.context.bean.override.mockito.MockitoBean
    org.springframework.mail.javamail.JavaMailSender correo;

    @Autowired MockMvc api;
    private static final String BASE_PRUEBAS = "pista_prueba_" + UUID.randomUUID().toString().replace("-", "");
    @Autowired MongoClient mongo;
    MongoDatabase db;

    @DynamicPropertySource
    static void mongoPruebas(DynamicPropertyRegistry propiedades) {
        String uri = System.getenv("PISTA_MONGO_TEST_URI");
        if (uri == null || uri.isBlank()) throw new IllegalStateException("Configura PISTA_MONGO_TEST_URI para el replica set de pruebas");
        propiedades.add("spring.data.mongodb.uri", () -> uri);
        propiedades.add("MONGODB_DATABASE", () -> BASE_PRUEBAS);
    }

    @AfterAll
    static void borrarBaseDePruebas(@Autowired MongoClient mongo) {
        mongo.getDatabase(BASE_PRUEBAS).drop();
    }
    @Autowired ObjectMapper json;

    @BeforeEach
    void limpiar() {
        db = mongo.getDatabase(BASE_PRUEBAS);
        for (String coleccion : List.of("confirmaciones_rechazadas", "reservas", "bloqueos", "horarios")) {
            db.getCollection(coleccion).deleteMany(empty());
        }
        db.getCollection("usuarios").updateOne(eq("_id", "municipal@example.test"), unset("alias_publico"));
    }

    @Test
    void unaSolaReservaConDosPeticionesSimultaneas() throws Exception {
        String inicio = "2026-07-02T08:00:00Z";
        assertThat(ejecutarAlMismoTiempo(reserva(vecino(), "simultanea", inicio),
                reserva(vecino(), "simultanea", inicio))).containsExactlyInAnyOrder(201, 409);
        assertThat(db.getCollection("reservas").countDocuments()).isEqualTo(1);
    }

    @Test
    void reservaYBloqueoSimultaneosSonExcluyentes() throws Exception {
        var solicitudReserva = reserva(vecino(), "reserva-o-bloqueo", "2026-07-02T08:00:00Z");
        var solicitudBloqueo = conJson(post("/api/admin/bloqueos").header("Authorization", admin()), """
                {"inicio":"2026-07-02T09:00","fin":"2026-07-02T10:00","motivo":"Mantenimiento ficticio"}
                """);

        var codigos = ejecutarAlMismoTiempo(solicitudReserva, solicitudBloqueo);
        boolean reservaGanadora = codigos.getFirst() == 201;
        assertThat(codigos).containsExactlyElementsOf(reservaGanadora ? List.of(201, 409) : List.of(409, 204));
        assertThat(db.getCollection("reservas").countDocuments(eq("motivo_cancelacion", null)))
                .isEqualTo(reservaGanadora ? 1 : 0);
        assertThat(db.getCollection("bloqueos").countDocuments())
                .isEqualTo(reservaGanadora ? 0 : 1);
        api.perform(get("/api/disponibilidad").header("Authorization", vecino()).param("fecha", "2026-07-02"))
                .andExpect(jsonPath("$[0].inicio").value("2026-07-02T08:00:00Z"))
                .andExpect(jsonPath("$[0].estado").value(reservaGanadora ? "OCUPADA" : "BLOQUEADA"));
    }

    @Test
    void bloqueoMunicipalSeMuestraSinMotivoEImpideReservar() throws Exception {
        var admin = admin();
        var vecino = vecino();
        var bloqueo = """
                {"inicio":"2026-07-02T09:00","fin":"2026-07-02T10:00","motivo":"Mantenimiento"}
                """;
        api.perform(conJson(post("/api/admin/bloqueos").header("Authorization", vecino), bloqueo))
                .andExpect(status().isForbidden());
        api.perform(conJson(post("/api/admin/bloqueos").header("Authorization", admin), bloqueo))
                .andExpect(status().isNoContent());
        api.perform(get("/api/disponibilidad").header("Authorization", vecino()).param("fecha", "2026-07-02"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].inicio").value("2026-07-02T08:00:00Z"))
                .andExpect(jsonPath("$[0].estado").value("BLOQUEADA"))
                .andExpect(jsonPath("$[0].motivo").doesNotExist());
        api.perform(reserva(vecino, "bloqueo", "2026-07-02T08:00:00Z")).andExpect(status().isConflict());
    }

    @Test
    void portadaMuestraDireccionYReglasDeLaConfiguracion() throws Exception {
        api.perform(get("/api/pista").header("Authorization", vecino()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ubicacion").value("Polideportivo Municipal · Calle del Deporte, 1"))
                .andExpect(jsonPath("$.zona").value("Atlantic/Canary"))
                .andExpect(jsonPath("$.duracion").value(30))
                .andExpect(jsonPath("$.antelacion").value(14))
                .andExpect(jsonPath("$.normas[0]").value("Usa calzado deportivo y respeta el horario de tu reserva."));
    }

    @Test
    void bloqueoDeVariasFranjasDevuelveSoloLasReservasSolapadas() throws Exception {
        var vecino = vecino();
        var admin = admin();
        var primera = api.perform(reserva(vecino, "primera", "2026-07-02T09:00:00Z"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        var segunda = api.perform(reserva(vecino(), "segunda", "2026-07-02T10:00:00Z"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        api.perform(reserva(vecino(), "limite", "2026-07-02T11:00:00Z")).andExpect(status().isCreated());

        var bloqueo = """
                {"inicio":"2026-07-02T09:00","fin":"2026-07-02T12:00","motivo":"Mantenimiento"}
                """;
        api.perform(conJson(post("/api/admin/bloqueos").header("Authorization", vecino), bloqueo))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.detalles").doesNotExist());
        api.perform(conJson(post("/api/admin/bloqueos").header("Authorization", admin), bloqueo))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detalles.reservas.length()").value(2))
                .andExpect(jsonPath("$.detalles.reservas[0].id").value(json.readTree(primera).get("id").asText()))
                .andExpect(jsonPath("$.detalles.reservas[1].id").value(json.readTree(segunda).get("id").asText()));
        api.perform(get("/api/admin/bloqueos").header("Authorization", admin))
                .andExpect(jsonPath("$.length()").value(0));

        api.perform(conJson(post("/api/admin/bloqueos").header("Authorization", admin), """
                {"inicio":"2026-07-02T13:00","fin":"2026-07-02T16:00","motivo":"Mantenimiento"}
                """)).andExpect(status().isNoContent());
        api.perform(get("/api/disponibilidad").header("Authorization", vecino()).param("fecha", "2026-07-02"))
                .andExpect(jsonPath("$[6].estado").value("OCUPADA"))
                .andExpect(jsonPath("$[8].estado").value("BLOQUEADA"))
                .andExpect(jsonPath("$[13].estado").value("BLOQUEADA"))
                .andExpect(jsonPath("$[14].estado").value("LIBRE"));
    }

    @Test
    void otroVecinoNoPuedeCancelarYElAdminDebeIndicarMotivo() throws Exception {
        var propietario = vecino();
        var otro = vecino();
        var admin = admin();
        var respuesta = api.perform(reserva(propietario, "cancelar", "2026-07-02T08:00:00Z"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id = json.readTree(respuesta).get("id").asText();

        api.perform(delete("/api/reservas/" + id).header("Authorization", otro))
                .andExpect(status().isForbidden());
        api.perform(get("/api/reservas").header("Authorization", otro)).andExpect(jsonPath("$.length()").value(0));
        api.perform(get("/api/reservas").header("Authorization", propietario)).andExpect(jsonPath("$[0].id").value(id));
        api.perform(get("/api/disponibilidad").header("Authorization", vecino()).param("fecha", "2026-07-02"))
                .andExpect(jsonPath("$[0].estado").value("OCUPADA"))
                .andExpect(jsonPath("$[0].vecino").doesNotExist());
        api.perform(get("/api/admin/reservas").header("Authorization", admin))
                .andExpect(jsonPath("$[0].id").value(id));
        var cancelacion = "/api/admin/reservas/" + id + "/cancelacion";
        api.perform(conJson(post(cancelacion).header("Authorization", admin), "{\"motivo\":\" \"}"))
                .andExpect(status().isBadRequest());
        api.perform(conJson(post(cancelacion).header("Authorization", admin), "{\"motivo\":\"Evento municipal\"}"))
                .andExpect(status().isNoContent());
        api.perform(get("/api/disponibilidad").header("Authorization", vecino()).param("fecha", "2026-07-02"))
                .andExpect(jsonPath("$[0].estado").value("LIBRE"));
    }

    @Test
    void repetirClaveDevuelveLaMismaReservaYRechazaCambiarLaFranja() throws Exception {
        var vecino = vecino();
        var original = api.perform(reserva(vecino, "reintento", "2026-07-02T08:00:00Z"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        api.perform(reserva(vecino, "reintento", "2026-07-02T08:00:00Z"))
                .andExpect(status().isCreated()).andExpect(content().json(original));
        api.perform(reserva(vecino, "reintento", "2026-07-02T09:00:00Z")).andExpect(status().isConflict());
    }

    @Test
    void repetirUnaConfirmacionOcupadaConservaElResultadoTrasLiberarLaFranja() throws Exception {
        var propietario = vecino();
        var otro = vecino();
        String turno = "2026-07-02T08:00:00Z";
        var respuesta = api.perform(reserva(propietario, "original", turno)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id = json.readTree(respuesta).get("id").asText();
        api.perform(reserva(otro, "ocupada", turno)).andExpect(status().isConflict());
        api.perform(delete("/api/reservas/" + id).header("Authorization", propietario)).andExpect(status().isNoContent());
        api.perform(reserva(otro, "ocupada", turno)).andExpect(status().isConflict());
        api.perform(reserva(otro, "nueva", turno)).andExpect(status().isCreated());
    }

    @Test
    void aplicaPlazoYHorarioSemanal() throws Exception {
        var vecino = vecino();
        var admin = admin();
        var respuesta = api.perform(reserva(vecino, "hoy", "2026-07-01T11:00:00Z"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.cancelable").value(false))
                .andReturn().getResponse().getContentAsString();
        String id = json.readTree(respuesta).get("id").asText();
        api.perform(delete("/api/reservas/" + id).header("Authorization", vecino)).andExpect(status().isConflict());

        api.perform(conJson(put("/api/admin/horarios").header("Authorization", admin),
                "{\"dia\":4,\"apertura\":\"10:00\",\"cierre\":\"13:00\"}")).andExpect(status().isNoContent());
        api.perform(get("/api/disponibilidad").header("Authorization", vecino()).param("fecha", "2026-07-02"))
                .andExpect(jsonPath("$.length()").value(6));
        api.perform(reserva(vecino, "cerrado", "2026-07-02T08:30:00Z")).andExpect(status().isConflict());
        api.perform(reserva(vecino, "pronto", "2026-07-17T09:00:00Z")).andExpect(status().isBadRequest());
        api.perform(reserva(vecino, "sobre-cierre", "2026-07-02T11:30:00Z", 2)).andExpect(status().isConflict());
    }

    @Test
    void elPanelYaNoCreaReservasYElTitularSeObtieneDeLaSesion() throws Exception {
        String email = "titular@example.test";
        String titular = registrarVecino(email);
        String tercero = registrarVecino("tercero@example.test");
        String admin = admin();
        String cuerpo = """
                {"vecino":"tercero@example.test","inicio":"2026-07-02T08:00:00Z","bloques":2}
                """;
        api.perform(conJson(post("/api/reservas").header("Idempotency-Key", "anonima"), cuerpo))
                .andExpect(status().isUnauthorized());
        api.perform(conJson(post("/api/reservas").header("Authorization", admin).header("Idempotency-Key", "admin"), cuerpo))
                .andExpect(status().isForbidden());
        api.perform(conJson(post("/api/admin/reservas").header("Authorization", admin).header("Idempotency-Key", "manual"), cuerpo))
                .andExpect(status().isMethodNotAllowed());
        api.perform(get("/api/admin/vecinos").param("correo", "tercero").header("Authorization", admin))
                .andExpect(status().isNotFound());
        api.perform(conJson(post("/api/reservas").header("Authorization", titular).header("Idempotency-Key", "propia"), cuerpo))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.vecino").value(email));
        api.perform(get("/api/reservas").header("Authorization", tercero)).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void reservaDe60MinutosOcupaDosBloquesYLaClaveIncluyeLaDuracion() throws Exception {
        String vecino = vecino();
        String inicio = "2026-07-02T08:00:00Z";
        var respuesta = api.perform(reserva(vecino, "dos-bloques", inicio, 2)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.fin").value("2026-07-02T09:00:00Z"))
                .andReturn().getResponse().getContentAsString();
        api.perform(reserva(vecino, "dos-bloques", inicio, 2)).andExpect(status().isCreated())
                .andExpect(content().json(respuesta));
        api.perform(reserva(vecino, "dos-bloques", inicio, 3)).andExpect(status().isConflict());
        api.perform(get("/api/disponibilidad").header("Authorization", vecino()).param("fecha", "2026-07-02"))
                .andExpect(jsonPath("$[0].estado").value("OCUPADA"))
                .andExpect(jsonPath("$[1].estado").value("OCUPADA"))
                .andExpect(jsonPath("$[2].estado").value("LIBRE"));
        api.perform(reserva(vecino(), "solapada", "2026-07-02T08:30:00Z")).andExpect(status().isConflict());
    }

    @Test
    void permite90MinutosYRechazaMasBloquesOHuecosEnLaSeleccion() throws Exception {
        String vecino = vecino();
        api.perform(reserva(vecino, "demasiados", "2026-07-02T08:00:00Z", 4)).andExpect(status().isBadRequest());
        api.perform(reserva(vecino, "noventa", "2026-07-02T08:00:00Z", 3)).andExpect(status().isCreated())
                .andExpect(jsonPath("$.fin").value("2026-07-02T09:30:00Z"));
        api.perform(conJson(post("/api/admin/bloqueos").header("Authorization", admin()), """
                {"inicio":"2026-07-03T09:30","fin":"2026-07-03T10:00","motivo":"Torneo"}
                """)).andExpect(status().isNoContent());
        api.perform(reserva(vecino, "hueco", "2026-07-03T08:00:00Z", 3)).andExpect(status().isConflict());
        assertThat(db.getCollection("reservas").countDocuments()).isEqualTo(1);
    }

    @Test
    void limitaUnaReservaPorFechaMunicipalAunqueCambieElDiaUtc() throws Exception {
        var vecino = vecino();
        api.perform(conJson(put("/api/admin/horarios").header("Authorization", admin()),
                "{\"dia\":5,\"apertura\":\"00:00\",\"cierre\":\"13:00\"}")).andExpect(status().isNoContent());
        var respuesta = api.perform(reserva(vecino, "medianoche", "2026-07-02T23:00:00Z", 3))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id = json.readTree(respuesta).get("id").asText();
        api.perform(reserva(vecino, "misma-fecha-local", "2026-07-03T08:00:00Z"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("Ya tienes una reserva para ese día"));
        api.perform(delete("/api/reservas/" + id).header("Authorization", vecino)).andExpect(status().isNoContent());
        api.perform(reserva(vecino, "tras-cancelacion", "2026-07-03T08:00:00Z")).andExpect(status().isCreated());
    }

    @Test
    void limitaTresActivasIncluidaLaQueEstaEnCurso() throws Exception {
        String email = "limite-activo@example.test";
        String vecino = registrarVecino(email);
        sembrarReserva(email, "en-curso", "2026-07-01T09:30:00Z", "2026-07-01T10:30:00Z", "ONLINE", null);
        sembrarReserva(email, "finalizada", "2026-06-30T09:30:00Z", "2026-06-30T10:30:00Z", "ONLINE", null);
        api.perform(reserva(vecino, "dos", "2026-07-02T08:00:00Z", 3)).andExpect(status().isCreated());
        var respuesta = api.perform(reserva(vecino, "tres", "2026-07-03T08:00:00Z"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id = json.readTree(respuesta).get("id").asText();
        api.perform(reserva(vecino, "cuatro", "2026-07-04T08:00:00Z")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Has alcanzado el límite de reservas activas"));
        api.perform(delete("/api/reservas/" + id).header("Authorization", vecino)).andExpect(status().isNoContent());
        api.perform(reserva(vecino, "plaza-libre", "2026-07-04T08:00:00Z")).andExpect(status().isCreated());
    }

    @Test
    void conservaReservasManualesHistoricasYPermiteAlTitularCancelarlas() throws Exception {
        String email = "historica@example.test";
        String vecino = registrarVecino(email);
        String admin = admin();
        UUID id = sembrarReserva(email, " legado", "2026-07-02T08:00:00Z", "2026-07-02T09:00:00Z",
                "MANUAL", "municipal@example.test");
        api.perform(get("/api/admin/reservas").header("Authorization", admin))
                .andExpect(jsonPath("$[0].id").value(id.toString())).andExpect(jsonPath("$[0].vecino").value(email))
                .andExpect(jsonPath("$[0].origen").value("MANUAL"))
                .andExpect(jsonPath("$[0].gestionadoPor").value("municipal@example.test"));
        api.perform(get("/api/reservas").header("Authorization", vecino)).andExpect(jsonPath("$[0].id").value(id.toString()));
        api.perform(delete("/api/reservas/" + id).header("Authorization", vecino)).andExpect(status().isNoContent());
        api.perform(get("/api/admin/reservas").header("Authorization", admin))
                .andExpect(jsonPath("$[0].origen").value("MANUAL")).andExpect(jsonPath("$[0].motivoCancelacion").exists());
    }

    private static final String MANANA = "2026-07-02T08:00:00Z";

    private String jugador(String alias) throws Exception {
        var token = vecino();
        api.perform(conJson(put("/api/mi-alias").header("Authorization", token),
                json.writeValueAsString(java.util.Map.of("alias", alias)))).andExpect(status().isNoContent());
        return token;
    }

    private MockHttpServletRequestBuilder abierto(String token, String clave, String inicio, int posicion) {
        return conJson(post("/api/reservas").header("Authorization", token).header("Idempotency-Key", clave),
                """
                {"inicio":"%s","bloques":2,"modalidad":"ABIERTA","posicion":%d}
                """.formatted(inicio, posicion));
    }

    private String publicar(String titular, String inicio) throws Exception {
        var respuesta = api.perform(abierto(titular, "abrir-" + inicio, inicio, 1))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.tipo").value("ORGANIZADOR"))
                .andReturn().getResponse().getContentAsString();
        return json.readTree(respuesta).get("partido").asText();
    }

    private MockHttpServletRequestBuilder plaza(String token, String partido, int posicion) {
        return put("/api/partidos-abiertos/" + partido + "/plazas/" + posicion).header("Authorization", token);
    }

    @Test
    void publicacionCompletaPrivacidadReintentosYRetirada() throws Exception {
        var titular = jugador("Ana G.");
        var partido = publicar(titular, MANANA);
        var respuesta = api.perform(abierto(titular, "abrir-" + MANANA, MANANA, 1))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.partido").value(partido))
                .andReturn().getResponse().getContentAsString();
        var id = json.readTree(respuesta).get("id").asText();
        api.perform(abierto(titular, "abrir-" + MANANA, MANANA, 2)).andExpect(status().isConflict());
        api.perform(reserva(titular, "abrir-" + MANANA, MANANA, 2)).andExpect(status().isConflict());
        var jugador = jugador("Pau");
        api.perform(plaza(jugador, partido, 4)).andExpect(status().isNoContent());
        api.perform(plaza(jugador, partido, 4)).andExpect(status().isNoContent());
        api.perform(plaza(jugador, partido, 3)).andExpect(status().isConflict());
        api.perform(plaza(titular, partido, 3)).andExpect(status().isConflict());
        api.perform(plaza(jugador("Mar"), partido, 2)).andExpect(status().isNoContent());
        api.perform(plaza(jugador("Luz"), partido, 3)).andExpect(status().isNoContent());
        var publico = api.perform(get("/api/partidos-abiertos").header("Authorization", vecino())).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].ocupadas.length()").value(4))
                .andExpect(jsonPath("$[0].ocupadas[0].alias").value("Ana G."))
                .andExpect(jsonPath("$[0].ocupadas[3].mia").value(false))
                .andReturn().getResponse().getContentAsString();
        assertThat(publico).doesNotContain(id, "@", "usuario", "vecino", "email", "credencial");
        api.perform(get("/api/reservas").header("Authorization", jugador))
                .andExpect(jsonPath("$[0].tipo").value("PARTICIPANTE"))
                .andExpect(jsonPath("$[0].vecino").doesNotExist());
        api.perform(delete("/api/reservas/" + id).header("Authorization", jugador)).andExpect(status().isForbidden());
        String salida = "/api/partidos-abiertos/" + partido + "/mi-plaza";
        api.perform(delete(salida).header("Authorization", titular)).andExpect(status().isConflict());
        api.perform(delete(salida).header("Authorization", jugador)).andExpect(status().isNoContent());
        api.perform(get("/api/partidos-abiertos").header("Authorization", vecino())).andExpect(jsonPath("$[0].ocupadas.length()").value(3));
        api.perform(get("/api/reservas").header("Authorization", jugador)).andExpect(jsonPath("$.length()").value(0));
        api.perform(delete("/api/reservas/" + id).header("Authorization", titular)).andExpect(status().isNoContent());
        api.perform(get("/api/partidos-abiertos").header("Authorization", vecino())).andExpect(jsonPath("$.length()").value(0));
        api.perform(get("/api/disponibilidad").header("Authorization", vecino()).param("fecha", "2026-07-02")).andExpect(jsonPath("$[0].estado").value("LIBRE"));
        assertThat(contarPlazas()).isZero();
    }

    @Test
    void unaSolaPersonaGanaLaUltimaPlaza() throws Exception {
        var partido = publicar(jugador("Sol"), MANANA);
        api.perform(plaza(jugador("Cris"), partido, 2)).andExpect(status().isNoContent());
        api.perform(plaza(jugador("Ro"), partido, 3)).andExpect(status().isNoContent());
        assertThat(ejecutarAlMismoTiempo(plaza(jugador("Alex"), partido, 4), plaza(jugador("Max"), partido, 4)))
                .containsExactlyInAnyOrder(204, 409);
        assertThat(contarPlazas()).isEqualTo(4);
    }

    @Test
    void elPartidoImpideBloqueosYLaClaveRechazadaSigueVigente() throws Exception {
        var titular = jugador("Marta");
        var partido = publicar(titular, MANANA);
        var admin = admin();
        var bloqueo = conJson(post("/api/admin/bloqueos").header("Authorization", admin),
                "{\"inicio\":\"2026-07-02T09:00\",\"fin\":\"2026-07-02T11:00\",\"motivo\":\"Torneo\"}");
        api.perform(bloqueo).andExpect(status().isConflict()).andExpect(jsonPath("$.detalles.reservas.length()").value(1));
        var suplente = jugador("Lucas");
        api.perform(abierto(suplente, "reintento", MANANA, 4)).andExpect(status().isConflict());
        var id = db.getCollection("reservas").find(eq("partido_publico", partido)).first().getString("_id");
        api.perform(delete("/api/reservas/" + id).header("Authorization", titular)).andExpect(status().isNoContent());
        api.perform(abierto(suplente, "reintento", MANANA, 4)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("La franja ya no está disponible"));
        api.perform(reserva(suplente, "reintento", MANANA, 2)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("La clave ya se usó para otra confirmación"));
        api.perform(bloqueo).andExpect(status().isNoContent());
        api.perform(abierto(suplente, "nueva", MANANA, 2)).andExpect(status().isConflict());
    }

    @Test
    void privadaYPartidoCompitenPorLaMismaPista() throws Exception {
        var titular = jugador("María");
        assertThat(ejecutarAlMismoTiempo(abierto(titular, "abierta", MANANA, 3), reserva(vecino(), "privada", MANANA)))
                .containsExactlyInAnyOrder(201, 409);
        assertThat(db.getCollection("reservas").countDocuments()).isOne();
        api.perform(get("/api/disponibilidad").header("Authorization", vecino()).param("fecha", "2026-07-02")).andExpect(jsonPath("$[0].estado").value("OCUPADA"));
    }

    @Test
    void cancelarMientrasSeInscribeNoDejaPlazasHuerfanas() throws Exception {
        var titular = jugador("Dani");
        var partido = publicar(titular, MANANA);
        var id = db.getCollection("reservas").find(eq("partido_publico", partido)).first().getString("_id");
        var jugador = jugador("Sara");
        var estados = ejecutarAlMismoTiempo(plaza(jugador, partido, 3),
                conJson(post("/api/admin/reservas/" + id + "/cancelacion").header("Authorization", admin()),
                        "{\"motivo\":\"Incidencia\"}"));
        assertThat(estados.getFirst()).isIn(204, 409);
        assertThat(estados.getLast()).isEqualTo(204);
        assertThat(contarPlazas()).isZero();
        api.perform(get("/api/reservas").header("Authorization", jugador)).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void limitesCompartidosEntreReservasOrganizadasYParticipaciones() throws Exception {
        var ana = jugador("Ana");
        var mar = jugador("Mar");
        publicar(ana, MANANA);
        var mismoDia = publicar(mar, "2026-07-02T10:00:00Z");
        api.perform(plaza(ana, mismoDia, 3)).andExpect(status().isConflict());
        var tercero = publicar(mar, "2026-07-03T08:00:00Z");
        api.perform(plaza(ana, tercero, 2)).andExpect(status().isNoContent());
        api.perform(reserva(ana, "dia", "2026-07-03T12:00:00Z")).andExpect(status().isConflict());
        api.perform(reserva(ana, "privada", "2026-07-04T08:00:00Z")).andExpect(status().isCreated());
        var quinto = publicar(mar, "2026-07-05T08:00:00Z");
        api.perform(plaza(ana, quinto, 4)).andExpect(status().isConflict());
        api.perform(abierto(ana, "limite", "2026-07-06T08:00:00Z", 1)).andExpect(status().isConflict());
        api.perform(delete("/api/partidos-abiertos/" + tercero + "/mi-plaza").header("Authorization", ana))
                .andExpect(status().isNoContent());
        api.perform(plaza(ana, quinto, 4)).andExpect(status().isNoContent());
        api.perform(abierto(ana, "limite", "2026-07-06T08:00:00Z", 2)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("La clave ya se usó para otra confirmación"));
    }

    @Test
    void exigeAliasSesionYPosicionValidaYPermiteRetiradaHastaElInicio() throws Exception {
        var sinAlias = vecino();
        api.perform(conJson(put("/api/mi-alias").header("Authorization", sinAlias), "{\"alias\":\"correo@example.test\"}"))
                .andExpect(status().isBadRequest());
        api.perform(abierto(sinAlias, "alias", MANANA, 1)).andExpect(status().isBadRequest());
        assertThat(db.getCollection("reservas").countDocuments()).isZero();
        var ana = jugador("Ana");
        String inicio = "2026-07-01T10:30:00Z";
        var partido = publicar(ana, inicio);
        var id = db.getCollection("reservas").find().first().getString("_id");
        api.perform(delete("/api/reservas/" + id).header("Authorization", ana)).andExpect(status().isConflict());
        api.perform(put("/api/partidos-abiertos/" + partido + "/plazas/2")).andExpect(status().isUnauthorized());
        var cuentaAdmin = admin();
        api.perform(plaza(cuentaAdmin, partido, 2)).andExpect(status().isBadRequest());
        api.perform(conJson(put("/api/mi-alias").header("Authorization", cuentaAdmin), "{\"alias\":\"Admin\"}"))
                .andExpect(status().isNoContent());
        api.perform(plaza(cuentaAdmin, partido, 2)).andExpect(status().isNoContent());
        api.perform(delete("/api/partidos-abiertos/" + partido + "/mi-plaza").header("Authorization", cuentaAdmin))
                .andExpect(status().isNoContent());
        publicar(cuentaAdmin, "2026-07-02T08:00:00Z");
        api.perform(get("/api/reservas").header("Authorization", cuentaAdmin))
                .andExpect(jsonPath("$[0].tipo").value("ORGANIZADOR"));
        api.perform(plaza(sinAlias, partido, 2)).andExpect(status().isBadRequest());
        var participante = jugador("Isabel");
        api.perform(plaza(participante, partido, 5)).andExpect(status().isBadRequest());
        api.perform(plaza(participante, partido, 2)).andExpect(status().isNoContent());
        api.perform(delete("/api/partidos-abiertos/" + partido + "/mi-plaza").header("Authorization", participante))
                .andExpect(status().isNoContent());
        api.perform(get("/api/partidos-abiertos").header("Authorization", vecino())).andExpect(jsonPath("$[0].ocupadas.length()").value(1));
    }

    @Test
    void lasConsultasDePistaDisponibilidadYPartidosExigenSesion() throws Exception {
        var vecino = vecino();
        var admin = admin();
        for (String ruta : List.of("/api/pista", "/api/disponibilidad", "/api/partidos-abiertos")) {
            api.perform(get(ruta).param("fecha", "2026-07-02")).andExpect(status().isUnauthorized());
            api.perform(get(ruta).param("fecha", "2026-07-02").header("Authorization", "Bearer invalido"))
                    .andExpect(status().isUnauthorized());
            for (String token : List.of(vecino, admin)) {
                api.perform(get(ruta).param("fecha", "2026-07-02").header("Authorization", token))
                        .andExpect(status().isOk());
            }
        }
        api.perform(get("/api/admin/reservas").header("Authorization", vecino)).andExpect(status().isForbidden());
        api.perform(get("/api/admin/reservas").header("Authorization", admin)).andExpect(status().isOk());
        api.perform(get("/api/reservas").header("Authorization", admin)).andExpect(status().isOk());
        api.perform(get("/api/reservas").header("Authorization", vecino)).andExpect(status().isOk());
    }

    @Test
    void registroGuardaPerfilSinExponerloEnLaSesion() throws Exception {
        var correo = UUID.randomUUID() + "@example.test";
        api.perform(conJson(post("/api/registro"), """
                {"email":"%s","password":"SoloPruebas2026","nombre":"Ana","apellidos":"García","telefono":"+34 600123456"}
                """.formatted(correo))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.telefono").doesNotExist()).andExpect(jsonPath("$.nombre").doesNotExist());
        assertThat(db.getCollection("usuarios").find(eq("_id", correo)).first().getString("nombre")).isEqualTo("Ana");
        assertThat(db.getCollection("usuarios").find(eq("_id", correo)).first().getString("apellidos")).isEqualTo("García");
        assertThat(db.getCollection("usuarios").find(eq("_id", correo)).first().getString("telefono")).isEqualTo("+34 600123456");
    }

    @Test
    void restablecerPorCorreoInvalidaElEnlaceYLaSesionAnterior() throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        String anterior = registrarVecino(email);
        String solicitud = json.writeValueAsString(java.util.Map.of("email", email));
        api.perform(conJson(post("/api/recuperar-contrasena"), solicitud)).andExpect(status().isNoContent());
        var mensaje = org.mockito.ArgumentCaptor.forClass(org.springframework.mail.SimpleMailMessage.class);
        org.mockito.Mockito.verify(correo).send(mensaje.capture());
        assertThat(mensaje.getValue().getTo()).containsExactly(email);
        String texto = mensaje.getValue().getText();
        assertThat(texto).contains("https://pista.example.test/#restablecer=");
        String token = texto.substring(texto.lastIndexOf('=') + 1);
        var cambio = json.writeValueAsString(java.util.Map.of("token", token, "password", "NuevaDemo2026"));
        api.perform(conJson(post("/api/restablecer-contrasena"), cambio)).andExpect(status().isNoContent());
        api.perform(conJson(post("/api/restablecer-contrasena"), cambio)).andExpect(status().isBadRequest());
        api.perform(get("/api/pista").header("Authorization", anterior)).andExpect(status().isUnauthorized());
        api.perform(conJson(post("/api/login"), json.writeValueAsString(java.util.Map.of(
                "email", email, "password", "SoloPruebas2026")))).andExpect(status().isUnauthorized());
        entrar("/api/login", email, "NuevaDemo2026", 200);
    }

    @Test
    void datosDeCuentaSonPrivadosYSeEditanDesdeLaSesion() throws Exception {
        api.perform(get("/api/mi-cuenta")).andExpect(status().isUnauthorized());
        var token = vecino();
        api.perform(conJson(put("/api/mi-cuenta").header("Authorization", token), """
                {"nombre":"Ana","apellidos":"García","telefono":"600123456"}
                """)).andExpect(status().isNoContent());
        api.perform(get("/api/mi-cuenta").header("Authorization", token))
                .andExpect(jsonPath("$.nombre").value("Ana"))
                .andExpect(jsonPath("$.telefono").value("600123456"))
                .andExpect(jsonPath("$.password").doesNotExist());
        api.perform(get("/api/mi-cuenta").header("Authorization", admin()))
                .andExpect(jsonPath("$.email").value("municipal@example.test"))
                .andExpect(jsonPath("$.telefono").doesNotExist());
    }

    @Test
    void partidoCompetitivoSePublicaYElTipoFormaParteDelReintento() throws Exception {
        var token = jugador("Ana");
        var solicitud = post("/api/reservas").header("Authorization", token).header("Idempotency-Key", "tipo");
        var datos = """
                {"inicio":"2026-07-02T08:00:00Z","modalidad":"ABIERTA","posicion":1,"tipoPartido":"COMPETITIVO"}
                """;
        api.perform(conJson(solicitud, datos)).andExpect(status().isCreated());
        api.perform(conJson(solicitud, datos)).andExpect(status().isCreated());
        api.perform(conJson(solicitud, datos.replace("COMPETITIVO", "AMISTOSO"))).andExpect(status().isConflict());
        api.perform(get("/api/partidos-abiertos").header("Authorization", token))
                .andExpect(jsonPath("$[0].tipoPartido").value("COMPETITIVO"));
    }

    @Test
    void historialIncluyeReservasEnCursoFinalizadasYCanceladasDelTitular() throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        String token = registrarVecino(email);
        sembrarReserva(email, "pasada", "2026-07-01T08:00:00Z", "2026-07-01T08:30:00Z", "ONLINE", null);
        sembrarReserva(email, "en-curso", "2026-07-01T09:30:00Z", "2026-07-01T10:30:00Z", "ONLINE", null);
        var cancelada = sembrarReserva(email, "cancelada", "2026-07-02T08:00:00Z", "2026-07-02T08:30:00Z", "ONLINE", null);
        db.getCollection("reservas").updateOne(eq("_id", cancelada.toString()), set("motivo_cancelacion", "Cancelada"));
        api.perform(get("/api/reservas").header("Authorization", token))
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].cancelable").value(false))
                .andExpect(jsonPath("$[1].cancelable").value(false))
                .andExpect(jsonPath("$[2].motivoCancelacion").value("Cancelada"));
        api.perform(get("/api/reservas").header("Authorization", vecino()))
                .andExpect(jsonPath("$.length()").value(0));
    }

    private int contarPlazas() {
        return db.getCollection("reservas").find().into(new java.util.ArrayList<>()).stream()
                .mapToInt(reserva -> reserva.getList("plazas", Document.class, List.of()).size()).sum();
    }

    private UUID sembrarReserva(String vecino, String clave, String inicio, String fin, String origen, String gestor) {
        UUID id = UUID.randomUUID();
        db.getCollection("reservas").insertOne(new Document("_id", id.toString()).append("vecino", vecino)
                .append("clave", clave).append("inicio", java.util.Date.from(Instant.parse(inicio)))
                .append("fin", java.util.Date.from(Instant.parse(fin))).append("origen", origen)
                .append("gestionado_por", gestor));
        return id;
    }


    private List<Integer> ejecutarAlMismoTiempo(MockHttpServletRequestBuilder primera,
                                                MockHttpServletRequestBuilder segunda) throws Exception {
        var listos = new CountDownLatch(2);
        var iniciar = new CountDownLatch(1);
        try (var ejecutor = Executors.newFixedThreadPool(2)) {
            var uno = ejecutor.submit(() -> peticionSincronizada(primera, listos, iniciar));
            var dos = ejecutor.submit(() -> peticionSincronizada(segunda, listos, iniciar));
            assertThat(listos.await(5, TimeUnit.SECONDS)).isTrue();
            iniciar.countDown();
            return List.of(uno.get(10, TimeUnit.SECONDS), dos.get(10, TimeUnit.SECONDS));
        }
    }

    private int peticionSincronizada(MockHttpServletRequestBuilder peticion, CountDownLatch listos,
                                    CountDownLatch iniciar) throws Exception {
        listos.countDown();
        if (!iniciar.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("No se liberó la barrera");
        return api.perform(peticion).andReturn().getResponse().getStatus();
    }

    private MockHttpServletRequestBuilder reserva(String token, String clave, String inicio) {
        return reserva(token, clave, inicio, 1);
    }

    private MockHttpServletRequestBuilder reserva(String token, String clave, String inicio, int bloques) {
        return conJson(post("/api/reservas").header("Authorization", token).header("Idempotency-Key", clave),
                """
                {"inicio":"%s","bloques":%d}
                """.formatted(inicio, bloques));
    }


    private String vecino() throws Exception {
        return registrarVecino(UUID.randomUUID() + "@example.test");
    }

    private String registrarVecino(String email) throws Exception {
        return entrar("/api/registro", email, "SoloPruebas2026", 201);
    }

    private String admin() throws Exception {
        return entrar("/api/login", "municipal@example.test", "SoloPruebas2026", 200);
    }

    private String entrar(String ruta, String email, String password, int codigo) throws Exception {
        var respuesta = api.perform(conJson(post(ruta), "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().is(codigo)).andReturn().getResponse().getContentAsString();
        return "Bearer " + json.readTree(respuesta).get("token").asText();
    }

    private static MockHttpServletRequestBuilder conJson(MockHttpServletRequestBuilder peticion, String datos) {
        return peticion.contentType(MediaType.APPLICATION_JSON).content(datos);
    }
}
