package com.miguelgalende.pista_municipal.migracion;

import com.mongodb.client.MongoClients;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.bson.Document;

import static com.mongodb.client.model.Filters.eq;

public class ImportarH2 {
    public static void main(String[] args) throws Exception {
        if (args.length != 2 || !List.of("--simular", "--importar", "--verificar").contains(args[0])) {
            throw new IllegalArgumentException("Uso: --simular|--importar|--verificar ruta/al/respaldo.mv.db");
        }
        var copia = Path.of(args[1]).toRealPath();
        String ruta = copia.toString().replace('\\', '/');
        if (!copia.getFileName().toString().startsWith("respaldo-") ||
                !ruta.endsWith(".mv.db") || ruta.indexOf(';') >= 0 || !Files.isRegularFile(copia)) {
            throw new IllegalArgumentException("Indica un respaldo H2 llamado respaldo-*.mv.db");
        }
        String jdbc = "jdbc:h2:file:" + ruta.substring(0, ruta.length() - 6) + ";IFEXISTS=TRUE;ACCESS_MODE_DATA=r";
        Map<String, List<Document>> datos;
        try (var origen = DriverManager.getConnection(jdbc, variable("PISTA_DB_USER", "sa"),
                variable("PISTA_DB_PASSWORD", ""))) {
            datos = preparar(origen);
        }
        if (args[0].equals("--simular")) {
            System.out.println("Simulación completada; referencias verificadas.");
            return;
        }

        boolean importar = args[0].equals("--importar");
        String nombre = requerida("MONGODB_DATABASE");
        try (var cliente = MongoClients.create(requerida("MONGODB_URI")); var sesion = cliente.startSession()) {
            var destino = cliente.getDatabase(nombre);
            for (String tabla : datos.keySet()) {
                if (importar && !destino.listCollectionNames().into(new ArrayList<>()).contains(tabla)) destino.createCollection(tabla);
            }
            sesion.withTransaction(() -> {
                for (var entrada : datos.entrySet()) {
                    String tabla = entrada.getKey();
                    var coleccion = destino.getCollection(tabla);
                    for (Document documento : entrada.getValue()) {
                        var id = documento.get("_id");
                        var existente = coleccion.find(sesion, eq("_id", id)).first();
                        if (existente == null && importar) coleccion.insertOne(sesion, documento);
                        else if (!documento.equals(existente)) {
                            throw incompatible(tabla, existente == null ? "falta un documento" : "documento existente distinto");
                        }
                    }
                    if (coleccion.countDocuments(sesion) != entrada.getValue().size()) {
                        throw incompatible(tabla, "recuento distinto; usa una base de migración dedicada");
                    }
                    for (Document documento : entrada.getValue()) {
                        if (!documento.equals(coleccion.find(sesion, eq("_id", documento.get("_id"))).first())) {
                            throw incompatible(tabla, "verificación de contenido fallida");
                        }
                    }
                }
                return null;
            }, com.mongodb.TransactionOptions.builder().readConcern(com.mongodb.ReadConcern.SNAPSHOT)
                    .writeConcern(com.mongodb.WriteConcern.MAJORITY).build());
            var reservas = destino.getCollection("reservas").find().into(new ArrayList<>());
            long plazas = reservas.stream().mapToLong(r -> r.getList("plazas", Document.class, List.of()).size()).sum();
            long partidos = reservas.stream().filter(r -> r.getString("partido_publico") != null).count();
            long plazasEsperadas = datos.get("reservas").stream()
                    .mapToLong(r -> r.getList("plazas", Document.class, List.of()).size()).sum();
            long partidosEsperados = datos.get("reservas").stream().filter(r -> r.getString("partido_publico") != null).count();
            if (plazas != plazasEsperadas || partidos != partidosEsperados) {
                throw incompatible("reservas", "recuento de partidos o plazas distinto");
            }
            for (var tabla : datos.keySet()) {
                System.out.printf("MongoDB %s: %d%n", tabla, destino.getCollection(tabla).countDocuments());
            }
            System.out.printf("MongoDB partidos: %d, plazas: %d%n", partidos, plazas);
        }
    }

    static Map<String, List<Document>> preparar(Connection origen) throws SQLException {
        var cuentas = indexar(leer(origen, "usuarios"), "email");
        var reservas = indexar(leer(origen, "reservas"), "id");
        var partidos = new HashMap<String, Document>();
        for (var reserva : reservas.values()) {
            String id = reserva.getString("_id");
            exigirCuenta(cuentas, reserva.getString("vecino"), "reserva " + id);
            if (reserva.getString("gestionado_por") != null) {
                exigirCuenta(cuentas, reserva.getString("gestionado_por"), "gestor de reserva " + id);
            }
            var partido = reserva.getString("partido_publico");
            if (partido != null) {
                if (partidos.put(partido, reserva) != null) throw incompatible("partido " + partido, "referencia duplicada");
                if (reserva.getString("tipo_partido") == null) reserva.put("tipo_partido", "AMISTOSO");
            }
        }
        var plazas = leer(origen, "plazas_partido");
        for (var plaza : plazas) {
            String partido = plaza.getString("partido");
            Integer posicion = plaza.getInteger("posicion");
            String fila = "plaza " + partido + "/" + posicion;
            var reserva = partidos.get(partido);
            if (reserva == null || posicion == null || posicion < 1 || posicion > 4) {
                throw incompatible(fila, "partido o posición inválidos");
            }
            String usuario = plaza.getString("usuario");
            exigirCuenta(cuentas, usuario, fila);
            var ocupadas = reserva.getList("plazas", Document.class, new ArrayList<>());
            if (ocupadas.stream().anyMatch(p -> posicion.equals(p.getInteger("posicion")) || usuario.equals(p.getString("usuario")))) {
                throw incompatible(fila, "posición o participante duplicado");
            }
            ocupadas.add(new Document("posicion", posicion).append("usuario", usuario));
            reserva.put("plazas", ocupadas);
        }
        for (var entrada : partidos.entrySet()) {
            var reserva = entrada.getValue();
            var ocupadas = reserva.getList("plazas", Document.class, List.of());
            if (!ocupadas.isEmpty()) ocupadas.sort(java.util.Comparator.comparingInt(p -> p.getInteger("posicion")));
            if (reserva.getString("motivo_cancelacion") == null && ocupadas.stream().noneMatch(p ->
                    p.getString("usuario").equals(reserva.getString("vecino")) &&
                    p.getInteger("posicion").equals(reserva.getInteger("posicion_organizador")))) {
                throw incompatible("partido " + entrada.getKey(), "falta su plaza de organizador");
            }
        }
        var rechazos = leer(origen, "confirmaciones_rechazadas");
        int fila = 0;
        for (var rechazo : rechazos) {
            exigirCuenta(cuentas, rechazo.getString("vecino"), "rechazo nº " + (++fila));
            rechazo.put("_id", new Document("vecino", rechazo.getString("vecino")).append("clave", rechazo.getString("clave")));
            if (rechazo.getInteger("posicion_organizador") != null && rechazo.getString("tipo_partido") == null) {
                rechazo.put("tipo_partido", "AMISTOSO");
            }
        }

        Map<String, List<Document>> datos = new LinkedHashMap<>();
        datos.put("usuarios", new ArrayList<>(cuentas.values()));
        datos.put("reservas", new ArrayList<>(reservas.values()));
        datos.put("horarios", new ArrayList<>(indexar(leer(origen, "horarios"), "dia", true).values()));
        datos.put("bloqueos", new ArrayList<>(indexar(leer(origen, "bloqueos"), "id").values()));
        datos.put("confirmaciones_rechazadas", rechazos);
        System.out.printf("H2 partidos: %d, plazas: %d%n", partidos.size(), plazas.size());
        return datos;
    }

    private static List<Document> leer(Connection origen, String tabla) throws SQLException {
        try (var consulta = origen.createStatement(); var filas = consulta.executeQuery("SELECT * FROM " + tabla)) {
            List<Document> datos = new ArrayList<>();
            var columnas = filas.getMetaData();
            while (filas.next()) {
                var documento = new Document();
                for (int i = 1; i <= columnas.getColumnCount(); i++) {
                    Object valor = filas.getObject(i);
                    if (valor instanceof OffsetDateTime fecha) {
                        if (fecha.getNano() % 1_000_000 != 0) throw incompatible(tabla + " fila nº " + (datos.size() + 1),
                                "instante con precisión superior al milisegundo");
                        valor = Date.from(fecha.toInstant());
                    } else if (valor instanceof UUID || valor instanceof LocalTime || valor instanceof java.sql.Time) {
                        valor = valor.toString();
                    }
                    documento.put(columnas.getColumnName(i).toLowerCase(Locale.ROOT), valor);
                }
                datos.add(documento);
            }
            System.out.printf("H2 %s: %d%n", tabla, datos.size());
            return datos;
        }
    }

    private static Map<Object, Document> indexar(List<Document> filas, String clave) {
        return indexar(filas, clave, false);
    }

    private static Map<Object, Document> indexar(List<Document> filas, String clave, boolean conservar) {
        Map<Object, Document> indice = new LinkedHashMap<>();
        for (Document fila : filas) {
            var id = conservar ? fila.get(clave) : fila.remove(clave);
            fila.put("_id", id);
            if (id == null || indice.put(id, fila) != null) throw incompatible(clave, "identificador nulo o duplicado");
        }
        return indice;
    }

    private static void exigirCuenta(Map<Object, Document> cuentas, String usuario, String fila) {
        if (!cuentas.containsKey(usuario)) throw incompatible(fila, "referencia a una cuenta inexistente");
    }

    private static IllegalStateException incompatible(String fila, String motivo) {
        return new IllegalStateException(fila + ": " + motivo);
    }

    private static String variable(String nombre, String defecto) {
        return System.getenv().getOrDefault(nombre, defecto);
    }

    private static String requerida(String nombre) {
        String valor = variable(nombre, "");
        if (valor.isBlank()) throw new IllegalArgumentException("Configura " + nombre);
        return valor;
    }
}
