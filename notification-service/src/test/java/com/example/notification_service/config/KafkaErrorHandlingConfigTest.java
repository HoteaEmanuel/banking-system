package com.example.notification_service.config;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.MessageListenerContainer;
import org.springframework.kafka.support.SendResult;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class KafkaErrorHandlingConfigTest {
    @SuppressWarnings("unchecked")
    private final KafkaOperations<Object, Object> kafka = mock(KafkaOperations.class);
    private final Consumer<?, ?> consumer = mock(Consumer.class);
    private final MessageListenerContainer container = mock(MessageListenerContainer.class);
    private final ConsumerRecord<Object, Object> record = new ConsumerRecord<>("transaction.otp.generated", 0, 42L, "t1", "payload");
    private DefaultErrorHandler handler;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        when(kafka.send(any(ProducerRecord.class))).thenReturn(CompletableFuture.completedFuture(mock(SendResult.class)));
        when(container.isRunning()).thenReturn(true);
        handler = new KafkaErrorHandlingConfig().kafkaErrorHandler(kafka, 3, Duration.ofMillis(1), 2.0, Duration.ofMillis(5));
    }

    @Test
    void aTemporaryFailureIsRetriedAndNotDeadLettered() {
        boolean recovered = handler.handleOne(new IllegalStateException("smtp down"), record, consumer, container);

        assertThat(recovered).isFalse(); // not given up: the record will be redelivered after the backoff
        verify(kafka, never()).send(any(ProducerRecord.class));
    }

    @Test
    void afterTheRetriesAreUsedUpTheRecordGoesToTheDeadLetterTopic() {
        for (int i = 0; i < 4; i++) handler.handleOne(new IllegalStateException("smtp down"), record, consumer, container);

        ArgumentCaptor<ProducerRecord<Object, Object>> sent = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(kafka).send(sent.capture());
        assertThat(sent.getValue().topic()).isEqualTo("transaction.otp.generated.DLT");
        assertThat(sent.getValue().partition()).isNull(); // Kafka picks, so it works however many partitions the source has
    }

    @Test
    void aMalformedEventSkipsTheRetriesAndGoesStraightToTheDeadLetterTopic() {
        boolean recovered = handler.handleOne(new NullPointerException("no accountNumber"), record, consumer, container);

        assertThat(recovered).isTrue();
        ArgumentCaptor<ProducerRecord<Object, Object>> sent = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(kafka).send(sent.capture());
        assertThat(sent.getValue().topic()).isEqualTo("transaction.otp.generated.DLT");
    }
}
