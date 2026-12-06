package com.miguelgalende.pista_municipal.usuario;

import com.miguelgalende.pista_municipal.security.JwtUtil;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class Usuarios {
    record Acceso(@NotBlank @Email @Size(max = 254) String email,
                  @NotBlank @Size(min = 8, max = 72) String password) {}
    record Registro(@NotBlank @Email @Size(max = 254) String email,
                    @NotBlank @Size(min = 8, max = 72) String password,
                    @Size(max = 100) @jakarta.validation.constraints.Pattern(regexp = ".*\\S.*") String nombre,
                    @Size(max = 150) String apellidos,
                    @jakarta.validation.constraints.Pattern(regexp = "(?:[0-9+ ]{9,15})?") String telefono) {}
    record DatosCuenta(@Size(max = 100) @jakarta.validation.constraints.Pattern(regexp = ".*\\S.*") String nombre,
                       @Size(max = 150) String apellidos,
                       @jakarta.validation.constraints.Pattern(regexp = "(?:[0-9+ ]{9,15})?") String telefono) {}
    record CuentaPropia(String email, String nombre, String apellidos, String telefono) {}

    record Sesion(String token, String email, String rol, String aliasPublico) {}
    record Alias(@NotBlank @Size(max = 32)
                 @jakarta.validation.constraints.Pattern(regexp = "[\\p{L}][\\p{L}\\p{M} .’'-]{0,31}") String alias) {}
    private record Cuenta(String email, String hash, String credencial, String rol, String alias) {}

    private final JdbcTemplate db;
    private final PasswordEncoder passwords;
    private final JwtUtil jwt;

    Usuarios(JdbcTemplate db, PasswordEncoder passwords, JwtUtil jwt) {
        this.db = db;
        this.passwords = passwords;
        this.jwt = jwt;
    }

    @Bean
    ApplicationRunner administrador(@Value("${pista.admin-email}") String email,
                                     @Value("${pista.admin-password}") String password) {
        return args -> {
            if (email.isBlank() && password.isBlank()) return;
            if (email.isBlank()) throw new IllegalStateException("Falta PISTA_ADMIN_EMAIL");
            var existente = buscar(normalizar(email));
            if (existente == null) crear(new Registro(email, password, null, null, null), "ADMIN");
            else if (!existente.rol().equals("ADMIN")) {
                throw new IllegalStateException("PISTA_ADMIN_EMAIL pertenece a un vecino");
            }
        };
    }

    Sesion registrar(Registro datos) {
        return sesion(crear(datos, "VECINO"));
    }

    Sesion entrar(Acceso acceso) {
        validarPassword(acceso.password());
        var cuenta = buscar(normalizar(acceso.email()));
        if (cuenta == null || !passwords.matches(acceso.password(), cuenta.hash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Correo o contraseña incorrectos");
        }
        return sesion(cuenta);
    }

    public UserDetails cargarParaToken(String email, String credencial) {
        var cuenta = buscar(email);
        if (cuenta == null || !cuenta.credencial().equals(credencial)) {
            throw new UsernameNotFoundException("Sesión inválida");
        }
        return User.withUsername(cuenta.email()).password(cuenta.hash()).roles(cuenta.rol()).build();
    }

    private Cuenta crear(Registro acceso, String rol) {
        validarPassword(acceso.password());
        var cuenta = new Cuenta(normalizar(acceso.email()), passwords.encode(acceso.password()),
                UUID.randomUUID().toString(), rol, null);
        try {
            db.update("""
                    INSERT INTO usuarios (email, password_hash, credencial, rol, nombre, apellidos, telefono)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """, cuenta.email(), cuenta.hash(), cuenta.credencial(), rol,
                    opcional(acceso.nombre()), opcional(acceso.apellidos()), opcional(acceso.telefono()));
            return cuenta;
        } catch (DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe una cuenta con ese correo");
        }
    }

    CuentaPropia cuentaPropia(String email) {
        return db.queryForObject("SELECT nombre, apellidos, telefono FROM usuarios WHERE email = ?",
                (fila, indice) -> new CuentaPropia(email, fila.getString("nombre"),
                        fila.getString("apellidos"), fila.getString("telefono")), email);
    }

    void actualizarCuenta(String email, DatosCuenta datos) {
        db.update("UPDATE usuarios SET nombre = ?, apellidos = ?, telefono = ? WHERE email = ?",
                opcional(datos.nombre()), opcional(datos.apellidos()), opcional(datos.telefono()), email);
    }

    void guardarAlias(String email, Alias alias) {
        db.update("UPDATE usuarios SET alias_publico = ? WHERE email = ?", alias.alias().strip(), email);
    }

    private Cuenta buscar(String email) {
        return db.query("SELECT * FROM usuarios WHERE email = ?", (row, index) ->
                new Cuenta(row.getString("email"), row.getString("password_hash"),
                        row.getString("credencial"), row.getString("rol"), row.getString("alias_publico")), email).stream().findFirst().orElse(null);
    }

    private Sesion sesion(Cuenta cuenta) {
        return new Sesion(jwt.generarToken(cuenta.email(), cuenta.credencial()), cuenta.email(), cuenta.rol(), cuenta.alias());
    }

    private static String opcional(String valor) {
        return valor == null || valor.isBlank() ? null : valor.strip();
    }

    private static String normalizar(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    static void validarPassword(String password) {
        if (password.length() < 8 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La contraseña debe tener entre 8 caracteres y 72 bytes");
        }
    }
}
