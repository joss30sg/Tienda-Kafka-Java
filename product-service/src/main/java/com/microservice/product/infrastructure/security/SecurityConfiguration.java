package com.microservice.product.infrastructure.security;

import com.microservice.product.infrastructure.web.controller.AuthController;
import com.microservice.product.infrastructure.web.controller.HomeController;
import com.microservice.product.infrastructure.web.controller.ProductController;
import com.microservice.product.infrastructure.web.error.JsonErrorWriter;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.ReactiveAuthenticationManager;
import org.springframework.security.authentication.UserDetailsRepositoryReactiveAuthenticationManager;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.core.userdetails.MapReactiveUserDetailsService;
import org.springframework.security.core.userdetails.ReactiveUserDetailsService;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.context.NoOpServerSecurityContextRepository;
import reactor.core.publisher.Mono;

import java.util.Optional;

/**
 * Seguridad stateless con JWT.
 * <pre>
 *  POST   /api/v1/auth/token                 público  (login)
 *  GET    /actuator/health                   público  (healthcheck de Docker)
 *  GET    /actuator/prometheus               público  (métricas para Prometheus)
 *  GET    /                                  público  (redirige a Swagger UI)
 *  GET    /api/v1/products[/{id}]  ROLE_USER o ROLE_ADMIN
 *  POST/PUT/DELETE /api/v1/products/**  solo ROLE_ADMIN
 *  cualquier otra ruta                       autenticado
 * </pre>
 * 401 y 403 se responden con el mismo {@code ErrorResponse} que el resto de la API.
 */
@Configuration
@EnableWebFluxSecurity
@EnableConfigurationProperties(SecurityProperties.class)
public class SecurityConfiguration {

    public static final String ROLE_ADMIN = "ADMIN";
    public static final String ROLE_USER = "USER";
    static final String[] DOCS_PATHS = {
            "/swagger-ui.html", "/swagger-ui/**", "/webjars/swagger-ui/**", "/v3/api-docs", "/v3/api-docs/**"};

    @Bean
    public SecurityWebFilterChain securityWebFilterChain(
            ServerHttpSecurity http,
            Converter<Jwt, Mono<AbstractAuthenticationToken>> jwtAuthenticationConverter,
            JsonErrorWriter errorWriter) {
        return http
                // API REST sin sesión ni cookies: CSRF, login por formulario y basic no aplican
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                .logout(ServerHttpSecurity.LogoutSpec::disable)
                .securityContextRepository(NoOpServerSecurityContextRepository.getInstance())
                // Las cabeceras de seguridad las aplica SecurityHeadersFilter (también en errores)
                .headers(ServerHttpSecurity.HeaderSpec::disable)
                .authorizeExchange(exchanges -> exchanges
                        .pathMatchers(HttpMethod.POST, AuthController.TOKEN_PATH).permitAll()
                        .pathMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**").permitAll()
                        // Métricas para Prometheus (en producción irían en un puerto interno, no expuesto)
                        .pathMatchers(HttpMethod.GET, "/actuator/prometheus").permitAll()
                        // Documentación (solo existe si springdoc está activo; apagada en el perfil docker)
                        .pathMatchers(HttpMethod.GET, DOCS_PATHS).permitAll()
                        // Raíz: redirige a Swagger UI al abrir el servicio en el navegador
                        .pathMatchers(HttpMethod.GET, HomeController.ROOT_PATH).permitAll()
                        .pathMatchers(HttpMethod.GET, ProductController.BASE_PATH, ProductController.BASE_PATH + "/**")
                        .hasAnyRole(ROLE_USER, ROLE_ADMIN)
                        .pathMatchers(ProductController.BASE_PATH, ProductController.BASE_PATH + "/**").hasRole(ROLE_ADMIN)
                        .anyExchange().authenticated())
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter))
                        .authenticationEntryPoint(errorWriter::write)
                        .accessDeniedHandler(errorWriter::write))
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(errorWriter::write)
                        .accessDeniedHandler(errorWriter::write))
                .build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    /** Usuarios configurados en {@code app.security.users}; las contraseñas se guardan cifradas (BCrypt). */
    @Bean
    public MapReactiveUserDetailsService userDetailsService(SecurityProperties properties, PasswordEncoder encoder) {
        return new MapReactiveUserDetailsService(properties.users().stream()
                .map(account -> toUserDetails(account, encoder))
                .toList());
    }

    /** Valida usuario/contraseña en el endpoint de login. */
    @Bean
    public ReactiveAuthenticationManager credentialsAuthenticationManager(
            ReactiveUserDetailsService userDetailsService, PasswordEncoder encoder) {
        UserDetailsRepositoryReactiveAuthenticationManager manager =
                new UserDetailsRepositoryReactiveAuthenticationManager(userDetailsService);
        manager.setPasswordEncoder(encoder);
        return manager;
    }

    private static UserDetails toUserDetails(SecurityProperties.UserAccount account, PasswordEncoder encoder) {
        String password = Optional.of(account.password())
                .filter(value -> value.startsWith("{"))          // ya viene cifrada: {bcrypt}...
                .orElseGet(() -> encoder.encode(account.password()));
        return User.withUsername(account.username())
                .password(password)
                .roles(account.roles().toArray(String[]::new))
                .build();
    }
}
