package com.banking.clearing.intrabank;

import com.banking.clearing.common.error.ValidationException;
import com.banking.clearing.common.id.AccountId;
import com.banking.clearing.common.money.Money;
import com.banking.clearing.ledger.JournalEntry;
import com.banking.clearing.ledger.Ledger;
import com.banking.clearing.ledger.LedgerAccount;
import com.banking.clearing.ledger.LedgerPosting;
import java.time.Instant;
import java.util.List;

/**
 * 行内转账服务。
 *
 * <p>同一法人银行内，客户存款负债总额不变，仅客户账户之间发生借贷。</p>
 */
public final class IntraBankTransferService {

    private final Ledger ledger;

    public IntraBankTransferService(Ledger ledger) {
        this.ledger = ledger;
    }

    public TransferReceipt transfer(TransferCommand command) {
        LedgerAccount source = ledger.requireAccount(command.sourceAccount());
        LedgerAccount target = ledger.requireAccount(command.targetAccount());

        if (!source.bank().equals(target.bank())) {
            throw new ValidationException("intra-bank transfer requires accounts in the same bank");
        }
        if (!source.currency().equals(target.currency())) {
            throw new ValidationException("currency mismatch between source and target accounts");
        }

        Instant postedAt = Instant.now();
        ledger.post(new JournalEntry(
                command.transactionId(),
                command.narrative(),
                List.of(
                        LedgerPosting.debit(source.id(), command.amount()),
                        LedgerPosting.credit(target.id(), command.amount())),
                postedAt));

        return new TransferReceipt(
                command.transactionId(),
                source.id(),
                target.id(),
                command.amount(),
                source.balance(),
                target.balance(),
                postedAt);
    }

    public Money balance(AccountId accountId) {
        return ledger.balance(accountId);
    }
}
