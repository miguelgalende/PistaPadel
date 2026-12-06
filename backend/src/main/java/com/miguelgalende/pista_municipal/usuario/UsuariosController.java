package com.miguelgalende.pista_municipal.usuario;

import jakarta.validation.Valid;
import java.security.Principal;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
class UsuariosController {
    private final Usuarios usuarios;

    UsuariosController(Usuarios usuarios) {
        this.usuarios = usuarios;
    }

    @GetMapping("/mi-cuenta")
    Usuarios.CuentaPropia cuenta(Principal usuario) {
        return usuarios.cuentaPropia(usuario.getName());
    }

    @PutMapping("/mi-cuenta")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void actualizarCuenta(Principal usuario, @Valid @RequestBody Usuarios.DatosCuenta datos) {
        usuarios.actualizarCuenta(usuario.getName(), datos);
    }

    @PutMapping("/mi-alias")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void alias(java.security.Principal usuario, @Valid @RequestBody Usuarios.Alias datos) {
        usuarios.guardarAlias(usuario.getName(), datos);
    }

    @PostMapping("/login")
    Usuarios.Sesion entrar(@Valid @RequestBody Usuarios.Acceso acceso) {
        return usuarios.entrar(acceso);
    }

    @PostMapping("/registro")
    @ResponseStatus(HttpStatus.CREATED)
    Usuarios.Sesion registrar(@Valid @RequestBody Usuarios.Registro datos) {
        return usuarios.registrar(datos);
    }
}
