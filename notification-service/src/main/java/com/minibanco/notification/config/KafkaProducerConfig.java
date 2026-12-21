package com.minibanco.notification.config;

import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.Serializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.boot.kafka.autoconfigure.KafkaConnectionDetails;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.support.serializer.DelegatingByTypeSerializer;
import org.springframework.kafka.support.serializer.JacksonJsonSerializer;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Produtor usado pelos topicos de retry e pela DLT.
 *
 * <p>O {@code ErrorHandlingDeserializer} entrega o registro que falhou na
 * desserializacao como {@code byte[]} cru, enquanto um evento que ja foi
 * desserializado e falhou no listener e um objeto Java. Um serializador unico
 * nao atende os dois casos: {@code StringSerializer} quebra com {@code byte[]}
 * e o serializador JSON quebra com bytes crus. Por isso o
 * {@link DelegatingByTypeSerializer} escolhe pelo tipo do valor.
 */
@Configuration
public class KafkaProducerConfig {

    @Bean
    public ProducerFactory<Object, Object> kafkaProducerFactory(KafkaConnectionDetails connectionDetails) {
        Map<Class<?>, Serializer<?>> delegates = new LinkedHashMap<>();
        // JSON quebrado: preserva os bytes originais para a DLT.
        delegates.put(byte[].class, new ByteArraySerializer());
        // Evento desserializado que falhou no listener: volta como JSON.
        delegates.put(Object.class, new JacksonJsonSerializer<>().noTypeInfo());

        // Usa o mesmo endereco do produtor padrao do Spring Boot, inclusive
        // quando os testes sobem o Kafka via Testcontainers/ServiceConnection.
        Map<String, Object> properties = Map.of(
                ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, connectionDetails.getBootstrapServers());

        // O template e tipado como <Object, Object> para servir eventos e bytes;
        // as chaves sao sempre String.
        @SuppressWarnings("unchecked")
        Serializer<Object> keySerializer = (Serializer<Object>) (Serializer<?>) new StringSerializer();

        return new DefaultKafkaProducerFactory<>(
                properties,
                keySerializer,
                new DelegatingByTypeSerializer(delegates, true));
    }
}
