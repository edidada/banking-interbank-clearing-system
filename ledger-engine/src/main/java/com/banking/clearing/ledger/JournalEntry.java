package com.banking.clearing.ledger;

import com.banking.clearing.common.id.TransactionId;
import com.banking.clearing.common.money.Money;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 平衡的复式记账凭证。
 *
 * <p>同一凭证内按币种校验：借方合计必须等于贷方合计。</p>
 */
public record JournalEntry(TransactionId transactionId, String description,
                           List<LedgerPosting> postings, Instant postedAt) {

    public JournalEntry {
        Objects.requireNonNull(transactionId, "transactionId");
        Objects.requireNonNull(postedAt, "postedAt");
        if (description == null || description.isBlank()) {
            throw new IllegalArgumentException("journal description must not be blank");
        }
        if (postings == null || postings.isEmpty()) {
            throw new IllegalArgumentException("journal must contain at least one posting");
        }
        postings = List.copyOf(postings);
        requireBalanced(postings);
    }

    public static JournalEntry of(TransactionId transactionId, String description,
                                  List<LedgerPosting> postings) {
        return new JournalEntry(transactionId, description, postings, Instant.now());
    }

    private static void requireBalanced(List<LedgerPosting> postings) {
        Map<String, BigDecimal> net = new HashMap<>();
        for (LedgerPosting posting : postings) {
            BigDecimal signed = posting.direction() == Direction.DEBIT
                    ? posting.amount().amount()
                    : posting.amount().amount().negate();
            net.merge(posting.amount().currency(), signed, BigDecimal::add);
        }
        net.forEach((currency, balance) -> {
            if (balance.signum() != 0) {
                throw new IllegalArgumentException(
                        "journal is not balanced for " + currency + ": " + Money.of(balance, currency));
            }
        });
    }
}
