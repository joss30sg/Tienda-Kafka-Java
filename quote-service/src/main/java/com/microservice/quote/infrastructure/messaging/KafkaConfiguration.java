package com.microservice.quote.infrastructure.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.util.backoff.FixedBackOff;

/**
 * Tópicos y manejo de errores del consumidor.
 *
 * <p>Un error transitorio (por ejemplo, la base ocupada) se reintenta con espera fija. Un mensaje inválido
 * (JSON roto o datos obligatorios faltantes) no se reintenta: va directo al DLT para revisarlo, sin
 * bloquear la partición ni perder el mensaje.</p>
 */
@Configuration
@EnableScheduling
@EnableConfigurationProperties(MessagingProperties.class)
public class KafkaConfiguration {

    @Bean
    public NewTopic productsDltTopic(MessagingProperties properties) {
        return TopicBuilder.name(properties.productsDltTopic()).partitions(1).replicas(1).build();
    }

    @Bean
    public NewTopic quotesTopic(MessagingProperties properties) {
        return TopicBuilder.name(properties.quotesTopic()).partitions(properties.partitions()).replicas(1).build();
    }

    @Bean
    public CommonErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> template, MessagingProperties properties) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(template,
                (record, error) -> new TopicPartition(properties.productsDltTopic(), -1));
        // El mensaje del DLT lleva el tipo de error, su causa y el mensaje, pero no el stack trace de Java:
        // expondría clases internas y haría pesado cada mensaje. La traza completa queda en el log del servicio.
        recoverer.excludeHeader(DeadLetterPublishingRecoverer.HeaderNames.HeadersToAdd.EX_STACKTRACE);
        DefaultErrorHandler handler = new DefaultErrorHandler(recoverer,
                new FixedBackOff(properties.retry().intervalMs(), properties.retry().maxAttempts()));
        handler.addNotRetryableExceptions(JsonProcessingException.class, InvalidProductEventException.class);
        return handler;
    }
}
