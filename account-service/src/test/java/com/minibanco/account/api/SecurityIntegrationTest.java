package com.minibanco.account.api;

import com.minibanco.account.domain.Account;
import com.minibanco.account.repository.AccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mssqlserver.MSSQLServerContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Testes HTTP de autenticacao e autorizacao por dono.
 *
 * <p>O JWT e injetado pelo spring-security-test ({@code jwt()}): nao precisa
 * de Keycloak rodando. O banco e SQL Server real via Testcontainers.
 */
@SpringBootTest(properties = {
        "spring.datasource.password=testcontainers",
        // Nenhum teste aqui deve publicar evento no Kafka.
        "spring.kafka.admin.auto-create=false",
        // Sem o publicador do outbox: estes testes nao tem broker Kafka.
        "outbox.publisher.enabled=false"
})
@AutoConfigureMockMvc
@Testcontainers
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
class SecurityIntegrationTest {

    private static final String OWNER = "user-1";
    private static final String OTHER = "user-2";

    @Container
    @ServiceConnection
    static final MSSQLServerContainer SQL_SERVER =
            new MSSQLServerContainer(DockerImageName.parse("mcr.microsoft.com/mssql/server:2022-latest"));

    private final MockMvc mockMvc;
    private final AccountRepository accountRepository;
    private final JsonMapper jsonMapper;

    SecurityIntegrationTest(MockMvc mockMvc,
                            AccountRepository accountRepository,
                            JsonMapper jsonMapper) {
        this.mockMvc = mockMvc;
        this.accountRepository = accountRepository;
        this.jsonMapper = jsonMapper;
    }

    @BeforeEach
    void cleanDatabase() {
        accountRepository.deleteAll();
    }

    @Test
    void shouldReturn401WithoutToken() throws Exception {
        mockMvc.perform(get("/accounts"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(content().string(containsString("Authentication is required")));
    }

    @Test
    void shouldAllowCorsPreflightFromFrontendOrigin() throws Exception {
        mockMvc.perform(options("/accounts")
                        .header("Origin", "http://localhost:4200")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers",
                                "authorization,content-type,idempotency-key"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:4200"))
                .andExpect(header().string("Access-Control-Allow-Methods", containsString("POST")));
    }

    @Test
    void shouldRejectCorsPreflightFromAnotherOrigin() throws Exception {
        mockMvc.perform(options("/accounts")
                        .header("Origin", "http://evil.example")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test
    void shouldCreateAccountForTokenSubjectAndAllowOwnerToDeposit() throws Exception {
        long accountId = createAccount(OWNER, "Paulo Gustavo");

        mockMvc.perform(post("/accounts/{id}/deposits", accountId)
                        .with(tokenFor(OWNER))
                        .header("Idempotency-Key", "deposit-owner")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 25.50}"))
                .andExpect(status().isOk());

        Account account = accountRepository.findById(accountId).orElseThrow();
        assertEquals(OWNER, account.getOwnerSubject());
        assertEquals(0, new BigDecimal("25.50").compareTo(account.getBalance()));
    }

    @Test
    void shouldReturn403WhenOperatingSomeoneElsesAccount() throws Exception {
        long accountId = createAccount(OWNER, "Paulo Gustavo");

        MvcResult readResult = mockMvc.perform(get("/accounts/{id}", accountId)
                        .with(tokenFor(OTHER)))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andReturn();
        JsonNode problem = jsonMapper.readTree(readResult.getResponse().getContentAsByteArray());
        assertEquals("Forbidden", problem.get("title").asString());

        mockMvc.perform(post("/accounts/{id}/deposits", accountId)
                        .with(tokenFor(OTHER))
                        .header("Idempotency-Key", "deposit-other")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 10.00}"))
                .andExpect(status().isForbidden());

        MvcResult listResult = mockMvc.perform(get("/accounts")
                        .with(tokenFor(OTHER)))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode accounts = jsonMapper.readTree(listResult.getResponse().getContentAsByteArray());
        assertEquals(0, accounts.size());

        Account account = accountRepository.findById(accountId).orElseThrow();
        assertEquals(0, BigDecimal.ZERO.compareTo(account.getBalance()));
    }

    @Test
    void shouldReturn403WhenTransferringFromSomeoneElsesAccount() throws Exception {
        long fromId = createAccount(OWNER, "Origem");
        long toId = createAccount(OTHER, "Destino");
        mockMvc.perform(post("/accounts/{id}/deposits", fromId)
                        .with(tokenFor(OWNER))
                        .header("Idempotency-Key", "deposit-from")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 100.00}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/transfers")
                        .with(tokenFor(OTHER))
                        .header("Idempotency-Key", "transfer-from-other")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fromAccountId\":" + fromId
                                + ",\"toAccountId\":" + toId
                                + ",\"amount\": 10.00}"))
                .andExpect(status().isForbidden());

        Account from = accountRepository.findById(fromId).orElseThrow();
        Account to = accountRepository.findById(toId).orElseThrow();
        assertEquals(0, new BigDecimal("100.00").compareTo(from.getBalance()));
        assertEquals(0, BigDecimal.ZERO.compareTo(to.getBalance()));
    }

    private long createAccount(String subject, String holderName) throws Exception {
        MvcResult result = mockMvc.perform(post("/accounts")
                        .with(tokenFor(subject))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"holderName\":\"" + holderName + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode body = jsonMapper.readTree(result.getResponse().getContentAsByteArray());
        assertEquals(subject, body.get("ownerSubject").asString());
        return body.get("id").asLong();
    }

    private static RequestPostProcessor tokenFor(String subject) {
        return jwt().jwt(token -> token.subject(subject));
    }
}
