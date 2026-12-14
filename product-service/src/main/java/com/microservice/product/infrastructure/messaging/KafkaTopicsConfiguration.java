package com.microservice.product.infrastructure.messaging;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Declara el tópico de productos (KafkaAdmin lo crea al arrancar si no existe) y activa el relay del outbox. */
@Configuration
@EnableScheduling
@EnableConfigurationProperties(MessagingProperties.class)
public class KafkaTopicsConfiguration {

    @Bean
    public NewTopic productsTopic(MessagingProperties properties) {
        return TopicBuilder.name(properties.productsTopic())
                .partitions(properties.partitions())
                .replicas(1)
                .build();
    }
}
