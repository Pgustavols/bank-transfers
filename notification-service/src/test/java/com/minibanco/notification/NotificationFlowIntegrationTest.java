package com.minibanco.notification;

import com.minibanco.notification.event.TransferCompletedEvent;
import com.minibanco.notification.repository.NotificationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Fluxo completo da Etapa 8: evento no Kafka real, consumidor gravando no
 * SQL Server real e API expondo a notificacao.
 */
@SpringBootTest(properties = {
        "spring.datasource.password=testcontainers",
        // O notification-service e consumidor; nos testes ele tambem produz o evento.
        "spring.kafka.producer.value-serializer=org.springframework.kafka.support.serializer.JacksonJsonSerializer",
        "spring.kafka.producer.properties.spring.json.add.type.headers=false"
})
@Testcontainers
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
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
    private MockMvc mockMvc;

    NotificationFlowIntegrationTest(
            KafkaTemplate<String, TransferCompletedEvent> kafkaTemplate,
            NotificationRepository notificationRepository,
            WebApplicationContext webApplicationContext) {
        this.kafkaTemplate = kafkaTemplate;
        this.notificationRepository = notificationRepository;
        this.webApplicationContext = webApplicationContext;
    }

    @BeforeEach
    void setUp() {
        notificationRepository.deleteAll();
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
}
