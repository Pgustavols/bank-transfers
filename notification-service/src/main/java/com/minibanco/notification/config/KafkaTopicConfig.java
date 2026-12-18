package com.minibanco.notification.config;

import com.minibanco.notification.event.TransferCompletedEvent;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/**
 * Topico Kafka consumido pelo notification-service.
 *
 * <p>O bean {@link NewTopic} garante que o topico exista antes do listener
 * comecar a consumir. O KafkaAdmin ignora se o topico ja foi criado pelo
 * account-service.
 */
@Configuration
public class KafkaTopicConfig {

    @Bean
    public NewTopic transferCompletedTopic() {
        return TopicBuilder.name(TransferCompletedEvent.TOPIC)
                .partitions(1)
                .replicas(1)
                .build();
    }
}
