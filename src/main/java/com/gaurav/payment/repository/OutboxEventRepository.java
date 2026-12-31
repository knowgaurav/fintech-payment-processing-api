package com.gaurav.payment.repository;

import com.gaurav.payment.entity.OutboxEvent;
import com.gaurav.payment.entity.OutboxStatus;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, Long> {

    @Query("SELECT COALESCE(MAX(e.aggregateSequence), 0) + 1 FROM OutboxEvent e WHERE e.aggregateId = :aggregateId")
    long nextAggregateSequence(@Param("aggregateId") String aggregateId);

    long countByStatus(OutboxStatus status);

    List<OutboxEvent> findByAggregateIdOrderByAggregateSequenceAsc(String aggregateId);

    @Query(
            value = """
                    SELECT e.*
                    FROM outbox_events e
                    WHERE e.status = 'PENDING'
                      AND e.next_attempt_at <= :now
                      AND NOT EXISTS (
                          SELECT 1
                          FROM outbox_events prev
                          WHERE prev.aggregate_id = e.aggregate_id
                            AND prev.status <> 'PUBLISHED'
                            AND prev.aggregate_sequence < e.aggregate_sequence
                      )
                    ORDER BY e.next_attempt_at ASC, e.id ASC
                    LIMIT :limit
                    FOR UPDATE OF e SKIP LOCKED
                    """,
            nativeQuery = true
    )
    List<OutboxEvent> findClaimableBatch(@Param("now") Instant now, @Param("limit") int limit);

    @Modifying
    @Query(
            value = """
                    UPDATE outbox_events
                    SET status = 'PROCESSING',
                        lease_token = :leaseToken,
                        lease_expires_at = :leaseExpiresAt,
                        updated_at = :now
                    WHERE id IN (:ids)
                      AND status = 'PENDING'
                    """,
            nativeQuery = true
    )
    int claimEvents(
            @Param("ids") List<Long> ids,
            @Param("leaseToken") String leaseToken,
            @Param("leaseExpiresAt") Instant leaseExpiresAt,
            @Param("now") Instant now
    );

    @Modifying
    @Query(
            value = """
                    UPDATE outbox_events
                    SET status = 'PENDING',
                        lease_token = NULL,
                        lease_expires_at = NULL,
                        updated_at = :now
                    WHERE status = 'PROCESSING'
                      AND lease_expires_at IS NOT NULL
                      AND lease_expires_at <= :now
                    """,
            nativeQuery = true
    )
    int reclaimExpiredLeases(@Param("now") Instant now);

    @Modifying
    @Query(
            value = """
                    UPDATE outbox_events
                    SET status = 'PUBLISHED',
                        published_at = :publishedAt,
                        lease_token = NULL,
                        lease_expires_at = NULL,
                        last_error = NULL,
                        updated_at = :publishedAt
                    WHERE id = :id
                      AND status = 'PROCESSING'
                      AND lease_token = :leaseToken
                    """,
            nativeQuery = true
    )
    int markPublished(
            @Param("id") Long id,
            @Param("leaseToken") String leaseToken,
            @Param("publishedAt") Instant publishedAt
    );

    @Modifying
    @Query(
            value = """
                    UPDATE outbox_events
                    SET status = 'PENDING',
                        retry_count = :retryCount,
                        next_attempt_at = :nextAttemptAt,
                        lease_token = NULL,
                        lease_expires_at = NULL,
                        last_error = :lastError,
                        updated_at = :now
                    WHERE id = :id
                      AND status = 'PROCESSING'
                      AND lease_token = :leaseToken
                    """,
            nativeQuery = true
    )
    int markForRetry(
            @Param("id") Long id,
            @Param("leaseToken") String leaseToken,
            @Param("retryCount") int retryCount,
            @Param("nextAttemptAt") Instant nextAttemptAt,
            @Param("lastError") String lastError,
            @Param("now") Instant now
    );

    @Modifying
    @Query(
            value = """
                    UPDATE outbox_events
                    SET status = 'FAILED',
                        retry_count = :retryCount,
                        lease_token = NULL,
                        lease_expires_at = NULL,
                        last_error = :lastError,
                        updated_at = :now
                    WHERE id = :id
                      AND status = 'PROCESSING'
                      AND lease_token = :leaseToken
                    """,
            nativeQuery = true
    )
    int markFailed(
            @Param("id") Long id,
            @Param("leaseToken") String leaseToken,
            @Param("retryCount") int retryCount,
            @Param("lastError") String lastError,
            @Param("now") Instant now
    );
}
