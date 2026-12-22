package com.minibanco.account.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.OAuthFlow;
import io.swagger.v3.oas.models.security.OAuthFlows;
import io.swagger.v3.oas.models.security.Scopes;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Metadados da documentacao OpenAPI.
 *
 * <p>O springdoc gera o documento a partir dos controllers automaticamente;
 * este bean define o cabecalho (titulo, versao, descricao) e o esquema de
 * seguranca exibido no botao Authorize do Swagger UI.
 *
 * <p>O esquema e do tipo OAuth2 com o fluxo "password": o Swagger UI mostra
 * campos de usuario e senha, chama o endpoint de token do Keycloak e envia o
 * access token como Bearer. E o fluxo mais simples para desenvolvimento local;
 * em producao o correto e authorization code + PKCE, com o usuario digitando
 * a senha apenas na tela do Keycloak.
 */
@Configuration
public class OpenApiConfig {

    private final String tokenUri;

    public OpenApiConfig(@Value("${keycloak.token-uri}") String tokenUri) {
        this.tokenUri = tokenUri;
    }

    @Bean
    public OpenAPI miniBancoOpenAPI() {
        return new OpenAPI().info(new Info()
                .title("Nexo - Account Service")
                .version("v1")
                .description("""
                        API de contas e transferencias do Nexo.

                        - Valores monetarios sempre com 2 casas decimais.
                        - Erros seguem o padrao ProblemDetail (RFC 7807).
                        - Cada usuario tem uma conta unica, criada no primeiro
                          acesso (POST /accounts/me) com o nome do token.
                        - Deposito, saque e transferencia exigem o header Idempotency-Key,
                          unico por usuario; repetir a chave com o mesmo corpo devolve
                          o resultado original, e com outro corpo retorna 409.
                        - Endpoints de negocio exigem Bearer JWT do Keycloak.
                          A conta fica presa ao claim sub de quem a criou.

                        Para autenticar: clique em Authorize, informe usuario e senha
                        do realm minibanco e confirme. O Swagger UI busca o token no
                        Keycloak sozinho.
                        """))
                .addSecurityItem(new SecurityRequirement().addList("keycloak"))
                .components(new Components().addSecuritySchemes("keycloak",
                        new SecurityScheme()
                                .type(SecurityScheme.Type.OAUTH2)
                                .description("""
                                        Login no realm minibanco do Keycloak.
                                        Fluxo password: destinado apenas ao ambiente local.
                                        """)
                                .flows(new OAuthFlows().password(new OAuthFlow()
                                        .tokenUrl(tokenUri)
                                        .scopes(new Scopes()
                                                .addString("openid", "Identidade do usuario")
                                                .addString("profile", "Nome e dados basicos")
                                                .addString("email", "Email do usuario"))))));
    }
}
