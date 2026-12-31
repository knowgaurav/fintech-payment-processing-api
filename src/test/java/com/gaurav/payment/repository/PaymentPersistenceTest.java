package com.gaurav.payment.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gaurav.payment.TestcontainersConfig;
import com.gaurav.payment.entity.OutboxEvent;
import com.gaurav.payment.entity.OutboxStatus;
import com.gaurav.payment.entity.Payment;
import com.gaurav.payment.entity.PaymentEventType;
import com.gaurav.payment.entity.PaymentMethod;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class PaymentPersistenceTest {

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Test
    void paymentsTable_shouldEnforceUniqueIdempotencyKey() {
        Payment first = Payment.create(
                "PAY-UNIQ-1", "ORD-1", "CUST-1", new BigDecimal("100.00"), "USD",
                PaymentMethod.CARD, "same-idem-key", "hash-1"
        );
        paymentRepository.saveAndFlush(first);

        Payment duplicate = Payment.create(
                "PAY-UNIQ-2", "ORD-1", "CUST-1", new BigDecimal("100.00"), "USD",
                PaymentMethod.CARD, "same-idem-key", "hash-1"
        );

        assertThatThrownBy(() -> paymentRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void outboxQuery_shouldGatePerAggregateOrderingAndEnforceLeaseTokenOnPublish() {
        Instant now = Instant.now();
        OutboxEvent seq1 = outboxEventRepository.saveAndFlush(OutboxEvent.pending(
                "evt-seq-1", "PAY-ORDER-1", 1L, PaymentEventType.PAYMENT_CREATED, 1, "{}", now.minusSeconds(2)
        ));
        OutboxEvent seq2 = outboxEventRepository.saveAndFlush(OutboxEvent.pending(
                "evt-seq-2", "PAY-ORDER-1", 2L, PaymentEventType.PAYMENT_PROCESSING, 1, "{}", now.minusSeconds(1)
        ));

        // Only sequence 1 is claimable while sequence 1 is unpublished
        List<OutboxEvent> firstBatch = outboxEventRepository.findClaimableBatch(now, 10);
        assertThat(firstBatch).extracting(OutboxEvent::getEventId).containsExactly("evt-seq-1");

        // Claim seq1 with token-A
        int claimed = outboxEventRepository.claimEvents(
                List.of(seq1.getId()), "token-A", now.plusSeconds(30), now
        );
        assertThat(claimed).isEqualTo(1);

        // Stale worker with wrong token cannot mark it published
        int staleUpdate = outboxEventRepository.markPublished(seq1.getId(), "stale-token", now);
        assertThat(staleUpdate).isZero();

        // Legitimate worker marks seq1 published
        int published = outboxEventRepository.markPublished(seq1.getId(), "token-A", now);
        assertThat(published).isEqualTo(1);

        // Now seq2 becomes claimable
        List<OutboxEvent> secondBatch = outboxEventRepository.findClaimableBatch(now, 10);
        assertThat(secondBatch).extracting(OutboxEvent::getEventId).containsExactly("evt-seq-2");

        // Reclaim expired lease on seq2
        outboxEventRepository.claimEvents(List.of(seq2.getId()), "token-B", now.minusSeconds(1), now);
        int reclaimed = outboxEventRepository.reclaimExpiredLeases(now);
        assertThat(reclaimed).isEqualTo(1);
        assertThat(outboxEventRepository.countByStatus(OutboxStatus.PENDING)).isEqualTo(1);
    }
}
