package com.minibanco.account.config;

import com.minibanco.account.event.TransferCompletedEvent;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/**
 * Topico Kafka usado pelo account-service.
 *
 * <p>O KafkaAdmin do Spring Boot le os beans {@link NewTopic} e cria o
 * topico na inicializacao (se ainda nao existir). Um topico explicito evita
 * depender da criacao automatica do broker.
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
