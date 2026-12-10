package com.minibanco.account.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Metadados da documentacao OpenAPI.
 *
 * <p>O springdoc gera o documento a partir dos controllers automaticamente;
 * este bean apenas define o cabecalho (titulo, versao, descricao) exibido
 * no topo do Swagger UI.
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI miniBancoOpenAPI() {
        return new OpenAPI().info(new Info()
                .title("Mini Banco - Account Service")
                .version("v1")
                .description("""
                        API de contas e transferencias do Mini Banco.

                        - Valores monetarios sempre com 2 casas decimais.
                        - Erros seguem o padrao ProblemDetail (RFC 7807).
                        - Deposite em uma conta antes de transferir.
                        """));
    }
}
