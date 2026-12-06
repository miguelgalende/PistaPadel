package com.miguelgalende.pista_municipal.security;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import com.miguelgalende.pista_municipal.usuario.Usuarios;

import java.io.IOException;

@Component
public class JwtFilter extends OncePerRequestFilter {

    private final JwtUtil jwtUtil;
    private final Usuarios userDetailsService;

    public JwtFilter(JwtUtil jwtUtil, Usuarios userDetailsService) {
        this.jwtUtil = jwtUtil;
        this.userDetailsService = userDetailsService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain)
            throws ServletException, IOException {

        String header = request.getHeader("Authorization");

        if (header != null && header.startsWith("Bearer ")) {
            String token = header.substring(7);

            // Si el token es inválido o ha caducado simplemente no se autentica la
            // petición: las rutas públicas siguen funcionando y las protegidas
            // devolverán 401 gracias al authenticationEntryPoint.
            if (jwtUtil.validarToken(token)) {
                try {
                    UserDetails userDetails = userDetailsService
                            .cargarParaToken(jwtUtil.extraerUsername(token), jwtUtil.versionCredencial(token));

                    UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                            userDetails, null, userDetails.getAuthorities());

                    SecurityContextHolder.getContext().setAuthentication(authentication);
                } catch (UsernameNotFoundException ignorado) {
                    // El usuario del token ya no existe: se trata como no autenticado.
                }
            }
        }

        filterChain.doFilter(request, response);
    }
}
