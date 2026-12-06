package com.miguelgalende.pista_municipal.configuracion;

import com.mongodb.ReadConcern;
import com.mongodb.TransactionOptions;
import com.mongodb.WriteConcern;
import com.mongodb.client.ClientSession;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.UpdateOptions;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.function.Supplier;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import static com.mongodb.client.model.Filters.*;
import static com.mongodb.client.model.Indexes.*;
import static com.mongodb.client.model.Updates.*;

@Component
public class AlmacenMongo {
    private final MongoClient cliente;
    private final String base;
    private final ThreadLocal<ClientSession> sesion = new ThreadLocal<>();

    public AlmacenMongo(MongoClient cliente, @Value("${MONGODB_DATABASE:pista_municipal}") String base) {
        this.cliente = cliente;
        this.base = base;
    }

    private MongoCollection<Document> coleccion(String nombre) {
        return cliente.getDatabase(base).getCollection(nombre);
    }

    public void preparar() {
        coleccion("reservas").createIndex(ascending("vecino", "clave"), new IndexOptions().unique(true));
        coleccion("reservas").createIndex(ascending("partido_publico"), new IndexOptions().unique(true)
                .partialFilterExpression(type("partido_publico", org.bson.BsonType.STRING)));
        coleccion("reservas").createIndex(ascending("inicio", "fin"));
        coleccion("reservas").createIndex(ascending("plazas.usuario"));
        coleccion("bloqueos").createIndex(ascending("inicio", "fin"));
        coleccion("confirmaciones_rechazadas").createIndex(ascending("vecino", "clave"), new IndexOptions().unique(true));
        coleccion("usuarios").createIndex(ascending("recuperacion_hash"), new IndexOptions().unique(true)
                .partialFilterExpression(type("recuperacion_hash", org.bson.BsonType.STRING)));
        coleccion("horarios").createIndex(ascending("dia"), new IndexOptions().unique(true));
        guardar("coordinacion", eq("_id", "pista"), setOnInsert("version", 0), true);
    }

    public <T> T transaccionPista(Supplier<T> operacion) {
        try (var actual = cliente.startSession()) {
            return actual.withTransaction(() -> {
                sesion.set(actual);
                try {
                    if (guardar("coordinacion", eq("_id", "pista"), inc("version", 1), false) != 1) {
                        throw new IllegalStateException("Falta inicializar la coordinación de la pista");
                    }
                    return operacion.get();
                } finally {
                    sesion.remove();
                }
            }, TransactionOptions.builder().readConcern(ReadConcern.SNAPSHOT).writeConcern(WriteConcern.MAJORITY).build());
        }
    }

    public List<Document> buscar(String tabla, Bson filtro, Bson orden) {
        var actual = sesion.get();
        var coleccion = coleccion(tabla);
        var cursor = actual == null ? coleccion.find(filtro) : coleccion.find(actual, filtro);
        return cursor.sort(orden).into(new ArrayList<>());
    }

    public Document uno(String tabla, Bson filtro) {
        var actual = sesion.get();
        return actual == null ? coleccion(tabla).find(filtro).first() : coleccion(tabla).find(actual, filtro).first();
    }

    public long contar(String tabla, Bson filtro) {
        var actual = sesion.get();
        return actual == null ? coleccion(tabla).countDocuments(filtro) : coleccion(tabla).countDocuments(actual, filtro);
    }

    public void insertar(String tabla, Document dato) {
        var actual = sesion.get();
        if (actual == null) coleccion(tabla).insertOne(dato);
        else coleccion(tabla).insertOne(actual, dato);
    }

    public long guardar(String tabla, Bson filtro, Bson cambio, boolean insertar) {
        var actual = sesion.get();
        var opciones = new UpdateOptions().upsert(insertar);
        return (actual == null ? coleccion(tabla).updateOne(filtro, cambio, opciones) :
                coleccion(tabla).updateOne(actual, filtro, cambio, opciones)).getMatchedCount();
    }

    public void borrar(String tabla, Bson filtro) {
        var actual = sesion.get();
        if (actual == null) coleccion(tabla).deleteOne(filtro);
        else coleccion(tabla).deleteOne(actual, filtro);
    }

    public static Date fecha(Instant instante) {
        return Date.from(instante);
    }

    public static Instant instante(Document documento, String campo) {
        return documento.getDate(campo).toInstant();
    }
}
