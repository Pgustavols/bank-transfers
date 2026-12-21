package com.minibanco.notification;

import com.minibanco.notification.event.TransferCompletedEvent;
import com.minibanco.notification.repository.NotificationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Fluxo completo do notification-service: evento no Kafka real, consumidor
 * gravando no SQL Server real e API expondo a notificacao. Tambem prova a
 * idempotencia (evento reentregue) e o caminho de retry ate a DLT.
 */
@SpringBootTest(properties = {
        "spring.datasource.password=testcontainers",
        // O notification-service e consumidor; nos testes ele tambem produz o evento.
        "spring.kafka.producer.value-serializer=org.springframework.kafka.support.serializer.JacksonJsonSerializer",
        "spring.kafka.producer.properties.spring.json.add.type.headers=false"
})
@Testcontainers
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
    private final WebApplicationContext webApplicationContext;
    private final DltTestListener dltTestListener;
    private MockMvc mockMvc;

    NotificationFlowIntegrationTest(
            KafkaTemplate<String, TransferCompletedEvent> kafkaTemplate,
            NotificationRepository notificationRepository,
            WebApplicationContext webApplicationContext,
            DltTestListener dltTestListener) {
        this.kafkaTemplate = kafkaTemplate;
        this.notificationRepository = notificationRepository;
        this.webApplicationContext = webApplicationContext;
        this.dltTestListener = dltTestListener;
    }

    @BeforeEach
    void setUp() {
        notificationRepository.deleteAll();
        dltTestListener.clear();
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext).build();
    }

    @Test
    void shouldConsumeTransferCompletedAndExposeItOnNotificationsEndpoint() throws Exception {
        Instant occurredAt = Instant.parse("2026-12-17T12:00:00Z");
        TransferCompletedEvent event = new TransferCompletedEvent(
                42L, 1L, 2L, new BigDecimal("30.00"), occurredAt);

        kafkaTemplate.send(TransferCompletedEvent.TOPIC, "42", event);

        awaitNotificationCount(1);

        assertEquals(1, notificationRepository.count());
        assertEquals(42L, notificationRepository.findAll().getFirst().getTransferId());
        mockMvc.perform(get("/notifications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].transferId").value(42))
                .andExpect(jsonPath("$[0].fromAccountId").value(1))
                .andExpect(jsonPath("$[0].toAccountId").value(2))
                .andExpect(jsonPath("$[0].amount").value(30.0))
                .andExpect(jsonPath("$[0].occurredAt").value("2026-12-17T12:00:00Z"));
    }

    @Test
    void shouldRecordOnlyOneNotificationWhenSameEventIsDeliveredTwice() throws Exception {
        Instant occurredAt = Instant.parse("2026-12-17T12:00:00Z");
        TransferCompletedEvent duplicated = new TransferCompletedEvent(
                43L, 1L, 2L, new BigDecimal("15.00"), occurredAt);
        TransferCompletedEvent marker = new TransferCompletedEvent(
                44L, 2L, 3L, new BigDecimal("5.00"), occurredAt);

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
                99L, 1L, 2L, new BigDecimal("-1.00"), Instant.now());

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
