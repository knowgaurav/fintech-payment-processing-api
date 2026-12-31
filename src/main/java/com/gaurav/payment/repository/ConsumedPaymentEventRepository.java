package com.gaurav.payment.repository;

import com.gaurav.payment.entity.ConsumedPaymentEvent;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConsumedPaymentEventRepository extends JpaRepository<ConsumedPaymentEvent, Long> {

    Optional<ConsumedPaymentEvent> findByEventId(String eventId);

    List<ConsumedPaymentEvent> findByPaymentReferenceOrderByConsumedAtAscIdAsc(String paymentReference);

    Page<ConsumedPaymentEvent> findAllByOrderByConsumedAtDescIdDesc(Pageable pageable);
}
