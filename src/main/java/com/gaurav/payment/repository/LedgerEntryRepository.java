package com.gaurav.payment.repository;

import com.gaurav.payment.dto.account.AccountStatementEntryResponse;
import com.gaurav.payment.entity.LedgerEntry;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LedgerEntryRepository extends JpaRepository<LedgerEntry, Long> {

    @Query(
            value = """
                    SELECT new com.gaurav.payment.dto.account.AccountStatementEntryResponse(
                        e.id,
                        t.transactionReference,
                        t.transactionType,
                        t.status,
                        e.entryType,
                        e.amount,
                        e.currency,
                        e.balanceAfter,
                        CASE
                            WHEN e.entryType = com.gaurav.payment.entity.LedgerEntryType.DEBIT THEN dst.accountNumber
                            ELSE src.accountNumber
                        END,
                        p.paymentReference,
                        t.description,
                        e.createdAt
                    )
                    FROM LedgerEntry e
                    INNER JOIN e.transaction t
                    INNER JOIN e.account a
                    LEFT JOIN t.sourceAccount src
                    LEFT JOIN t.destinationAccount dst
                    LEFT JOIN t.payment p
                    WHERE a.accountNumber = :accountNumber
                    ORDER BY e.createdAt DESC, e.id DESC
                    """,
            countQuery = """
                    SELECT COUNT(e.id)
                    FROM LedgerEntry e
                    INNER JOIN e.account a
                    WHERE a.accountNumber = :accountNumber
                    """
    )
    Page<AccountStatementEntryResponse> findAccountStatement(
            @Param("accountNumber") String accountNumber,
            Pageable pageable
    );
}
