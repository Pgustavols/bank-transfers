package com.minibanco.account.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtDecoders;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.util.StringUtils;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import tools.jackson.databind.json.JsonMapper;

import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.time.Duration;
import java.util.List;

/**
 * A API e um resource server: nao ha sessao nem tela de login.
 *
 * <p>O Keycloak emite o JWT. Aqui so aceitamos o token, no header
 * {@code Authorization: Bearer}. Sem token a resposta e 401. O 403 de
 * "conta de outra pessoa" nao nasce neste filtro: o servico compara o
 * {@code sub} com {@code owner_subject} e o handler global traduz a excecao.
 */
@Configuration
public class SecurityConfig {

    private final JsonMapper jsonMapper;

    public SecurityConfig(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                // CSRF protege cookie de sessao. Esta API nao tem sessao:
                // o browser de outro site nao consegue colocar o header Authorization.
                .csrf(AbstractHttpConfigurer::disable)
                // CORS: o frontend Angular roda em outra origem (localhost:4200)
                // e o browser so libera a resposta se a API responder os headers.
                // O bean corsConfigurationSource define a origem permitida.
                .cors(Customizer.withDefaults())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**").permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, ex) ->
                                writeProblem(response, HttpStatus.UNAUTHORIZED, "Unauthorized",
                                        "Authentication is required"))
                        .accessDeniedHandler((request, response, ex) ->
                                writeProblem(response, HttpStatus.FORBIDDEN, "Forbidden",
                                        "Access is denied")));
        return http.build();
    }

    /**
     * Lista de origens permitidas vem de {@code app.cors.allowed-origins}
     * (padrao: apenas o dev server do Angular). Nunca usar {@code *}:
     * com credenciais/token, curinga e proibido e abriria a API para
     * qualquer site.
     */
    @Bean
    CorsConfigurationSource corsConfigurationSource(
            @Value("${app.cors.allowed-origins}") List<String> allowedOrigins) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(allowedOrigins);
        config.setAllowedMethods(List.of("GET", "POST", "PATCH", "OPTIONS"));
        // Authorization leva o JWT; Idempotency-Key e exigida nos POSTs de dinheiro;
        // X-Correlation-Id acompanha a requisicao ate o Kafka.
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "Idempotency-Key", "X-Correlation-Id"));
        config.setExposedHeaders(List.of("X-Correlation-Id"));
        config.setMaxAge(Duration.ofHours(1));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    /**
     * {@code JwtDecoders.fromIssuerLocation} fala com o Keycloak na hora de
     * criar o bean. Adiamos isso para o primeiro token, senao a API nao sobe
     * enquanto o Keycloak estiver desligado.
     *
     * <p>Quando {@code jwk-set-uri} esta configurado (Docker/Kubernetes), o
     * issuer publico continua sendo o do token, mas as chaves publicas sao
     * buscadas pelo endereco interno do Keycloak.
     */
    @Bean
    JwtDecoder jwtDecoder(
            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuer,
            @Value("${spring.security.oauth2.resourceserver.jwt.jwk-set-uri:}") String jwkSetUri) {
        return new JwtDecoder() {
            private final Object lock = new Object();
            private volatile JwtDecoder delegate;

            @Override
            public org.springframework.security.oauth2.jwt.Jwt decode(String token) {
                JwtDecoder current = delegate;
                if (current == null) {
                    synchronized (lock) {
                        current = delegate;
                        if (current == null) {
                            current = createDecoder(issuer, jwkSetUri);
                            delegate = current;
                        }
                    }
                }
                return current.decode(token);
            }
        };
    }

    private static JwtDecoder createDecoder(String issuer, String jwkSetUri) {
        if (!StringUtils.hasText(jwkSetUri)) {
            return JwtDecoders.fromIssuerLocation(issuer);
        }
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(jwkSetUri).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(issuer));
        return decoder;
    }

    private void writeProblem(HttpServletResponse response,
                              HttpStatus status, String title, String detail) throws IOException {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        response.setStatus(status.value());
        if (status == HttpStatus.UNAUTHORIZED) {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        }
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        // JsonMapper do Spring Boot ja traz o mixin que achata properties no
        // JSON do ProblemDetail (RFC 7807), como o controller advice faz.
        jsonMapper.writeValue(response.getOutputStream(), problem);
    }
}
