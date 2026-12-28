package com.minibanco.notification;

import com.minibanco.notification.domain.Notification;
import com.minibanco.notification.domain.NotificationRead;
import com.minibanco.notification.event.TransferCompletedEvent;
import com.minibanco.notification.repository.NotificationReadRepository;
import com.minibanco.notification.repository.NotificationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.mssqlserver.MSSQLServerContainer;
import org.testcontainers.utility.DockerImageName;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Fluxo completo do notification-service: evento no Kafka real, consumidor
 * gravando no SQL Server real e API expondo a notificacao. Tambem prova a
 * idempotencia (evento reentregue), o filtro por usuario autenticado e o
 * caminho de retry ate a DLT.
 */
@SpringBootTest(properties = {
        "spring.datasource.password=testcontainers"
})
@Testcontainers
@AutoConfigureMockMvc
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
@Import(NotificationFlowIntegrationTest.DltTestConfig.class)
class NotificationFlowIntegrationTest {

    @Container
    @ServiceConnection
    static final MSSQLServerContainer SQL_SERVER =
            new MSSQLServerContainer(DockerImageName.parse("mcr.microsoft.com/mssql/server:2022-latest"));

    @Container
    @ServiceConnection
    static final KafkaContainer KAFKA =
            new KafkaContainer(DockerImageName.parse("apache/kafka:4.4.0"));

    private final KafkaTemplate<String, TransferCompletedEvent> kafkaTemplate;
    private final NotificationRepository notificationRepository;
    private final NotificationReadRepository notificationReadRepository;
    private final MockMvc mockMvc;
    private final DltTestListener dltTestListener;

    NotificationFlowIntegrationTest(
            KafkaTemplate<String, TransferCompletedEvent> kafkaTemplate,
            NotificationRepository notificationRepository,
            NotificationReadRepository notificationReadRepository,
            MockMvc mockMvc,
            DltTestListener dltTestListener) {
        this.kafkaTemplate = kafkaTemplate;
        this.notificationRepository = notificationRepository;
        this.notificationReadRepository = notificationReadRepository;
        this.mockMvc = mockMvc;
        this.dltTestListener = dltTestListener;
    }

    @BeforeEach
    void setUp() {
        notificationReadRepository.deleteAll();
        notificationRepository.deleteAll();
        dltTestListener.clear();
    }

    @Test
    void shouldConsumeTransferCompletedAndExposeItOnNotificationsEndpoint() throws Exception {
        Instant occurredAt = Instant.parse("2026-12-17T12:00:00Z");
        TransferCompletedEvent event = new TransferCompletedEvent(
                42L, 1L, 2L, "user-1", "user-2", new BigDecimal("30.00"), occurredAt);

        kafkaTemplate.send(TransferCompletedEvent.TOPIC, "42", event);

        awaitNotificationCount(1);

        assertEquals(1, notificationRepository.count());
        assertEquals(42L, notificationRepository.findAll().getFirst().getTransferId());
        mockMvc.perform(get("/notifications").with(jwt().jwt(token -> token.subject("user-1"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].transferId").value(42))
                .andExpect(jsonPath("$[0].fromAccountId").value(1))
                .andExpect(jsonPath("$[0].toAccountId").value(2))
                .andExpect(jsonPath("$[0].amount").value(30.0))
                .andExpect(jsonPath("$[0].occurredAt").value("2026-12-17T12:00:00Z"));
    }

    @Test
    void shouldMarkNotificationAsReadIdempotentlyOnlyForOwner() throws Exception {
        Notification notification = notificationRepository.save(new Notification(
                61L, 1L, 2L, "owner-a", "owner-b", new BigDecimal("20.00"), Instant.now()));
        Long id = notification.getId();

        MvcResult first = mockMvc.perform(patch("/notifications/{id}/read", id)
                        .with(jwt().jwt(token -> token.subject("owner-a"))))
                .andExpect(status().isOk())
                .andReturn();
        String firstReadAt = first.getResponse().getContentAsString();
        String readAtValue = firstReadAt.replaceAll(".*\"readAt\":\"([^\"]+)\".*", "$1");
        assertTrue(firstReadAt.contains("\"readAt\":\"" + readAtValue + "\""));

        MvcResult second = mockMvc.perform(patch("/notifications/{id}/read", id)
                        .with(jwt().jwt(token -> token.subject("owner-a"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.readAt").value(readAtValue))
                .andReturn();
        assertNotNull(second.getResponse().getContentAsString());

        mockMvc.perform(get("/notifications")
                        .with(jwt().jwt(token -> token.subject("owner-b"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(id))
                .andExpect(jsonPath("$[0].readAt").doesNotExist());

        mockMvc.perform(patch("/notifications/{id}/read", id)
                        .with(jwt().jwt(token -> token.subject("owner-b"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.readAt").isNotEmpty());

        mockMvc.perform(patch("/notifications/{id}/read", id)
                        .with(jwt().jwt(token -> token.subject("owner-a"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.readAt").value(readAtValue));

        mockMvc.perform(patch("/notifications/{id}/read", id)
                        .with(jwt().jwt(token -> token.subject("someone-else"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/notifications/{id}/read", 999999L)
                        .with(jwt().jwt(token -> token.subject("owner-a"))))
                .andExpect(status().isNotFound());
    }

    @Test
    void shouldRequireTokenToReadNotifications() throws Exception {
        mockMvc.perform(get("/notifications"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldEchoCorrelationIdOnHttpResponses() throws Exception {
        mockMvc.perform(get("/notifications")
                        .header("X-Correlation-Id", "corr-test-456")
                        .with(jwt().jwt(token -> token.subject("owner-a"))))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .header().string("X-Correlation-Id", "corr-test-456"));
    }

    @Test
    void shouldOpenNotificationStreamOnlyForAuthenticatedUser() throws Exception {
        mockMvc.perform(get("/notifications/stream"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/notifications/stream")
                        .with(jwt().jwt(token -> token.subject("owner-a"))))
                .andExpect(status().isOk())
                .andExpect(request().asyncStarted());
    }

    @Test
    void shouldReturnOnlyNotificationsOfAuthenticatedUser() throws Exception {
        Instant occurredAt = Instant.parse("2026-12-17T12:00:00Z");
        TransferCompletedEvent anaToPaulo = new TransferCompletedEvent(
                51L, 1L, 2L, "ana-sub", "paulo-sub", new BigDecimal("12.00"), occurredAt);
        TransferCompletedEvent brunoToCarla = new TransferCompletedEvent(
                52L, 3L, 4L, "bruno-sub", "carla-sub", new BigDecimal("80.00"), occurredAt);

        kafkaTemplate.send(TransferCompletedEvent.TOPIC, "51", anaToPaulo);
        kafkaTemplate.send(TransferCompletedEvent.TOPIC, "52", brunoToCarla);
        awaitNotificationForTransfer(52L);

        // A origem ve so a propria transferencia.
        mockMvc.perform(get("/notifications").with(jwt().jwt(token -> token.subject("ana-sub"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].transferId").value(51));
        // O destino tambem ve apenas a transferencia em que participa.
        mockMvc.perform(get("/notifications").with(jwt().jwt(token -> token.subject("paulo-sub"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].transferId").value(51));
        // Outro usuario so ve a notificacao dele.
        mockMvc.perform(get("/notifications").with(jwt().jwt(token -> token.subject("bruno-sub"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].transferId").value(52));
        // Quem nao participa de nenhuma transferencia recebe lista vazia.
        mockMvc.perform(get("/notifications").with(jwt().jwt(token -> token.subject("sem-transferencias"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void shouldRecordOnlyOneNotificationWhenSameEventIsDeliveredTwice() throws Exception {
        Instant occurredAt = Instant.parse("2026-12-17T12:00:00Z");
        TransferCompletedEvent duplicated = new TransferCompletedEvent(
                43L, 1L, 2L, "user-1", "user-2", new BigDecimal("15.00"), occurredAt);
        TransferCompletedEvent marker = new TransferCompletedEvent(
                44L, 2L, 3L, "user-2", "user-3", new BigDecimal("5.00"), occurredAt);

        kafkaTemplate.send(TransferCompletedEvent.TOPIC, "43", duplicated);
        // Reentrega do mesmo evento (outbox at-least-once / retry).
        kafkaTemplate.send(TransferCompletedEvent.TOPIC, "43", duplicated);
        // Marcador: como o topico tem 1 particao, chega depois da reentrega.
        kafkaTemplate.send(TransferCompletedEvent.TOPIC, "44", marker);

        awaitNotificationForTransfer(44L);

        assertEquals(2, notificationRepository.count(),
                "a reentrega do mesmo evento nao pode criar uma segunda notificacao");
        assertTrue(notificationRepository.findByTransferId(43L).isPresent());
        assertTrue(notificationRepository.findByTransferId(44L).isPresent());
    }

    @Test
    void shouldMoveEventToDeadLetterTopicAfterRetriesWhenProcessingKeepsFailing() throws Exception {
        // Valor negativo viola CHECK (amount > 0) no banco: toda tentativa falha.
        TransferCompletedEvent poison = new TransferCompletedEvent(
                99L, 1L, 2L, "user-1", "user-2", new BigDecimal("-1.00"), Instant.now());

        kafkaTemplate.send(TransferCompletedEvent.TOPIC, "99", poison);

        TransferCompletedEvent dead = dltTestListener.poll(Duration.ofSeconds(30));
        assertNotNull(dead, "poison event should reach transfer-completed-dlt after retries");
        assertEquals(99L, dead.transferId());
        assertEquals(0, notificationRepository.count());
    }

    private void awaitNotificationCount(long expected) throws InterruptedException {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(30));
        while (Instant.now().isBefore(deadline)) {
            if (notificationRepository.count() == expected) {
                return;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("timed out waiting for " + expected + " notification(s)");
    }

    private void awaitNotificationForTransfer(long transferId) throws InterruptedException {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(30));
        while (Instant.now().isBefore(deadline)) {
            if (notificationRepository.findByTransferId(transferId).isPresent()) {
                return;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("timed out waiting for notification of transfer " + transferId);
    }

    @TestConfiguration
    static class DltTestConfig {

        @Bean
        DltTestListener dltTestListener() {
            return new DltTestListener();
        }
    }

    static class DltTestListener {

        private final BlockingQueue<TransferCompletedEvent> events = new LinkedBlockingQueue<>();

        @KafkaListener(topics = TransferCompletedEvent.TOPIC + "-dlt", groupId = "notification-dlt-test")
        public void onDeadLetter(TransferCompletedEvent event) {
            events.add(event);
        }

        TransferCompletedEvent poll(Duration timeout) throws InterruptedException {
            return events.poll(timeout.toMillis(), TimeUnit.MILLISECONDS);
        }

        void clear() {
            events.clear();
        }
    }
}
