package com.example.notification_service.config;

import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.common.TopicPartition;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.ExponentialBackOff;

import java.time.Duration;

/**
 * What happens when a listener throws: retry with growing waits, then publish the record to "<topic>.DLT" and move on,
 * so one bad event can never block a topic. Events that cannot succeed however often they are retried (missing fields,
 * wrong types) skip the retries and go straight to the dead-letter topic.
 */
@Configuration
@Slf4j
public class KafkaErrorHandlingConfig {
    static final String DLT_SUFFIX = ".DLT";

    @Bean
    public DefaultErrorHandler kafkaErrorHandler(KafkaOperations<Object, Object> kafka,
                                                 @Value("${notification.retry.max-attempts:4}") int maxAttempts,
                                                 @Value("${notification.retry.initial-interval:1s}") Duration initial,
                                                 @Value("${notification.retry.multiplier:2.0}") double multiplier,
                                                 @Value("${notification.retry.max-interval:10s}") Duration max) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(kafka,
                (record, e) -> new TopicPartition(record.topic() + DLT_SUFFIX, -1)); // -1: let Kafka pick the partition
        recoverer.setFailIfSendResultIsError(true);

        ExponentialBackOff backOff = new ExponentialBackOff(initial.toMillis(), multiplier);
        backOff.setMaxInterval(max.toMillis());
        backOff.setMaxAttempts(maxAttempts);

        DefaultErrorHandler handler = new DefaultErrorHandler((record, e) -> {
            log.error("Giving up on {}-{}@{}: {} -> {}{}", record.topic(), record.partition(), record.offset(), e.getMessage(), record.topic(), DLT_SUFFIX);
            recoverer.accept(record, e);
        }, backOff);
        handler.addNotRetryableExceptions(NullPointerException.class, ClassCastException.class, IllegalArgumentException.class);
        return handler;
    }
}
