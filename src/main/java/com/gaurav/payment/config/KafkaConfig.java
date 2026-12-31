package com.gaurav.payment.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;

@Configuration
public class KafkaConfig {

    @Bean
    NewTopic paymentEventsTopic(KafkaProperties kafkaProperties) {
        return TopicBuilder.name(kafkaProperties.topics().paymentEvents())
                .partitions(3)
                .replicas(1)
                .build();
    }

    @Bean
    NewTopic paymentEventsDltTopic(KafkaProperties kafkaProperties) {
        return TopicBuilder.name(kafkaProperties.topics().paymentEventsDlt())
                .partitions(1)
                .replicas(1)
                .build();
    }

    @Bean
    CommonErrorHandler kafkaErrorHandler(
            KafkaOperations<Object, Object> kafkaOperations,
            KafkaProperties kafkaProperties
    ) {
        String dltTopic = kafkaProperties.topics().paymentEventsDlt();
        var recoverer = new DeadLetterPublishingRecoverer(
                kafkaOperations,
                (record, ex) -> new TopicPartition(dltTopic, 0)
        );

        var retryConfig = kafkaProperties.consumer().retry();
        var backOff = new ExponentialBackOffWithMaxRetries(retryConfig.maxAttempts());
        backOff.setInitialInterval(retryConfig.initialIntervalMs());
        backOff.setMultiplier(retryConfig.multiplier());
        backOff.setMaxInterval(retryConfig.maxIntervalMs());

        var errorHandler = new DefaultErrorHandler(recoverer, backOff);
        // Permanent contract/deserialization errors route straight to DLT without futile retries
        errorHandler.addNotRetryableExceptions(IllegalArgumentException.class);
        return errorHandler;
    }
}
