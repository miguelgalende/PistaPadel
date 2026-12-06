package com.miguelgalende.pista_municipal.usuario;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
class RecuperacionController {
    record Solicitud(@NotBlank @Email @Size(max = 254) String email) {}
    record Cambio(@NotBlank @Pattern(regexp = "[0-9a-f]{64}") String token,
                  @NotBlank @Size(min = 8, max = 72) String password) {}

    private final JdbcTemplate db;
    private final PasswordEncoder passwords;
    private final ObjectProvider<JavaMailSender> correo;
    private final String remitente;
    private final String origen;

    RecuperacionController(JdbcTemplate db, PasswordEncoder passwords, ObjectProvider<JavaMailSender> correo,
                           @Value("${PISTA_CORREO_REMITENTE:}") String remitente,
                           @Value("${PISTA_URL_PUBLICA:}") String origen) {
        this.db = db;
        this.passwords = passwords;
        this.correo = correo;
        this.remitente = remitente;
        this.origen = origen.replaceFirst("/+$", "");
    }

    @PostMapping("/recuperar-contrasena")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void solicitar(@Valid @RequestBody Solicitud datos) {
        var servicio = correo.getIfAvailable();
        if (servicio == null || remitente.isBlank() || origen.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "La recuperación por correo todavía no está configurada.");
        }
        var email = datos.email().strip().toLowerCase(Locale.ROOT);
        var token = UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", "");
        var hash = hash(token);
        var ahora = OffsetDateTime.now(ZoneOffset.UTC);
        int actualizadas = db.update("""
                UPDATE usuarios SET recuperacion_hash = ?, recuperacion_expira = ?
                WHERE email = ? AND (recuperacion_expira IS NULL OR recuperacion_expira <= ?)
                """, hash, ahora.plusMinutes(30), email, ahora.plusMinutes(29));
        if (actualizadas == 0) return;

        var mensaje = new SimpleMailMessage();
        mensaje.setFrom(remitente);
        mensaje.setTo(email);
        mensaje.setSubject("Restablece tu contraseña de PistaMunicipal");
        mensaje.setText("Abre este enlace de un solo uso en los próximos 30 minutos:\n"
                + origen + "/#restablecer=" + token);
        try {
            servicio.send(mensaje);
        } catch (MailException fallo) {
            db.update("UPDATE usuarios SET recuperacion_hash = NULL, recuperacion_expira = NULL WHERE recuperacion_hash = ?", hash);
            org.slf4j.LoggerFactory.getLogger(RecuperacionController.class).warn("Falló el envío de recuperación por SMTP");
        }
    }

    @PostMapping("/restablecer-contrasena")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void restablecer(@Valid @RequestBody Cambio datos) {
        Usuarios.validarPassword(datos.password());
        var hash = hash(datos.token());
        var ahora = OffsetDateTime.now(ZoneOffset.UTC);
        if (db.queryForObject("SELECT COUNT(*) FROM usuarios WHERE recuperacion_hash = ? AND recuperacion_expira > ?",
                Integer.class, hash, ahora) == 0) throw enlaceInvalido();
        int actualizadas = db.update("""
                UPDATE usuarios SET password_hash = ?, credencial = ?, recuperacion_hash = NULL, recuperacion_expira = NULL
                WHERE recuperacion_hash = ? AND recuperacion_expira > ?
                """, passwords.encode(datos.password()), UUID.randomUUID().toString(), hash, OffsetDateTime.now(ZoneOffset.UTC));
        if (actualizadas == 0) throw enlaceInvalido();
    }

    private static ResponseStatusException enlaceInvalido() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "El enlace ha caducado o ya se ha utilizado.");
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException fallo) {
            throw new IllegalStateException(fallo);
        }
    }
}
