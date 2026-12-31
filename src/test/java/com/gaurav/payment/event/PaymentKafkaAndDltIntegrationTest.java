package com.gaurav.payment.event;

import static org.assertj.core.api.Assertions.assertThat;

import com.gaurav.payment.TestcontainersConfig;
import com.gaurav.payment.config.KafkaProperties;
import com.gaurav.payment.entity.PaymentEventType;
import com.gaurav.payment.entity.PaymentMethod;
import com.gaurav.payment.entity.PaymentStatus;
import com.gaurav.payment.repository.ConsumedPaymentEventRepository;
import com.gaurav.payment.support.DatabaseCleaner;
import io.micrometer.core.instrument.MeterRegistry;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class PaymentKafkaAndDltIntegrationTest {

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    private KafkaProperties kafkaProperties;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private ConsumedPaymentEventRepository consumedPaymentEventRepository;

    @Autowired
    private MeterRegistry meterRegistry;

    @Autowired
    private DatabaseCleaner databaseCleaner;

    @BeforeEach
    void setUp() {
        databaseCleaner.clean();
    }

    @Test
    void duplicatePaymentEvent_whenRedeliveredToKafka_shouldBeDeduplicatedByUniqueEventId() throws Exception {
        double consumedBefore = counterValue("payment.events.consumed");
        double duplicatesBefore = counterValue("payment.events.duplicate");

        String eventId = UUID.randomUUID().toString();
        var envelope = new PaymentEventEnvelope(
                eventId,
                PaymentEventType.PAYMENT_CREATED,
                1,
                Instant.now(),
                100L,
                "PAY-DEDUP-1",
                "ORD-DEDUP-1",
                "CUST-1",
                new BigDecimal("499.00"),
                "USD",
                PaymentMethod.CARD,
                PaymentStatus.CREATED,
                1,
                null
        );
        String payload = jsonMapper.writeValueAsString(envelope);
        String topic = kafkaProperties.topics().paymentEvents();

        kafkaTemplate.send(topic, "PAY-DEDUP-1", payload).get();
        awaitCondition(Duration.ofSeconds(15), () -> counterValue("payment.events.consumed") >= consumedBefore + 1.0);

        // Deliver the exact same eventId a second time
        kafkaTemplate.send(topic, "PAY-DEDUP-1", payload).get();
        awaitCondition(Duration.ofSeconds(15), () -> counterValue("payment.events.duplicate") >= duplicatesBefore + 1.0);

        assertThat(consumedPaymentEventRepository.findByEventId(eventId)).isPresent();
        assertThat(consumedPaymentEventRepository.count()).isEqualTo(1);
        assertThat(counterValue("payment.events.consumed")).isEqualTo(consumedBefore + 1.0);
    }

    @Test
    void poisonMessage_whenMalformedJsonPublished_shouldRouteToDeadLetterTopic() throws Exception {
        double dltBefore = counterValue("payment.events.dlt");

        kafkaTemplate.send(kafkaProperties.topics().paymentEvents(), "PAY-POISON", "{malformed-json").get();

        awaitCondition(Duration.ofSeconds(15), () -> counterValue("payment.events.dlt") >= dltBefore + 1.0);
        assertThat(counterValue("payment.events.dlt")).isGreaterThanOrEqualTo(dltBefore + 1.0);
    }

    private double counterValue(String name) {
        var counter = meterRegistry.find(name).counter();
        return counter != null ? counter.count() : 0.0;
    }

    private void awaitCondition(Duration timeout, BooleanSupplier condition) throws InterruptedException {
        Instant deadline = Instant.now().plus(timeout);
        while (Instant.now().isBefore(deadline)) {
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(100);
        }
        assertThat(condition.getAsBoolean()).as("Condition was not met within %s", timeout).isTrue();
    }
}
