package com.banking.clearing.interbank;

import com.banking.clearing.common.account.AccountType;
import com.banking.clearing.common.error.InsufficientFundsException;
import com.banking.clearing.common.error.NotFoundException;
import com.banking.clearing.common.error.ValidationException;
import com.banking.clearing.common.id.AccountId;
import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.id.TransactionId;
import com.banking.clearing.common.money.Money;
import com.banking.clearing.engine.ClearingEngine;
import com.banking.clearing.engine.ClearingInstruction;
import com.banking.clearing.engine.ClearingResult;
import com.banking.clearing.engine.SettlementInstruction;
import com.banking.clearing.ledger.JournalEntry;
import com.banking.clearing.ledger.Ledger;
import com.banking.clearing.ledger.LedgerAccount;
import com.banking.clearing.ledger.LedgerPosting;
import com.banking.clearing.routing.Channel;
import com.banking.clearing.routing.PaymentRequest;
import com.banking.clearing.routing.PaymentRoutingEngine;
import com.banking.clearing.routing.RouteDecision;
import com.banking.clearing.settlement.SettlementBatchReceipt;
import com.banking.clearing.settlement.SettlementEngine;
import com.banking.clearing.settlement.SettlementReceipt;
import com.banking.clearing.settlement.account.SettlementAccountBook;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 跨行支付编排服务。
 *
 * <p>RTGS 走实时逐笔路径；DNS 先记账并冻结客户可用资金，日终批量多边轧差后统一结算。
 * 账务失败或结算失败时通过反向分录/反向净头寸补偿。</p>
 */
public final class InterbankTransferService {

    private final Ledger ledger;
    private final PaymentRoutingEngine routingEngine;
    private final ClearingEngine clearingEngine;
    private final SettlementEngine settlementEngine;
    private final SettlementAccountBook settlementAccounts;

    private final Map<String, List<PendingPayment>> pendingBatches = new LinkedHashMap<>();
    private final Map<AccountId, Money> pendingDebits = new LinkedHashMap<>();

    public InterbankTransferService(Ledger ledger, PaymentRoutingEngine routingEngine,
                                    ClearingEngine clearingEngine, SettlementEngine settlementEngine,
                                    SettlementAccountBook settlementAccounts) {
        this.ledger = ledger;
        this.routingEngine = routingEngine;
        this.clearingEngine = clearingEngine;
        this.settlementEngine = settlementEngine;
        this.settlementAccounts = settlementAccounts;
    }

    public synchronized InterbankPaymentReceipt pay(InterbankPaymentCommand command) {
        LedgerAccount source = ledger.requireAccount(command.sourceAccount());
        LedgerAccount target = ledger.requireAccount(command.targetAccount());
        if (source.bank().equals(target.bank())) {
            throw new ValidationException("accounts belong to the same bank; use intra-bank transfer");
        }
        if (!source.currency().equals(target.currency())) {
            throw new ValidationException("cross-bank payment requires identical currency");
        }

        RouteDecision route = routingEngine.route(PaymentRequest.domestic(
                command.transactionId(), source.bank(), target.bank(), command.amount()));

        return switch (route.channel()) {
            case INTERBANK_RTGS -> settleRtgs(new PendingPayment(command, source, target, route));
            case INTERBANK_DNS -> queueDns(new PendingPayment(command, source, target, route));
            default -> throw new ValidationException(
                    "interbank transfer service does not support channel " + route.channel());
        };
    }

    public synchronized DnsBatchResult flushDns(String batchId) {
        List<PendingPayment> batch = pendingBatches.get(batchId);
        if (batch == null || batch.isEmpty()) {
            throw new NotFoundException("no pending DNS batch: " + batchId);
        }

        Instant completedAt = Instant.now();
        List<ClearingInstruction> instructions = toClearingInstructions(batch);
        ClearingResult clearingResult = clearingEngine.clearMultilateral(batchId, instructions);
        SettlementBatchReceipt settlementReceipt = settlementEngine.settleDns(clearingResult);

        List<InterbankPaymentReceipt> receipts = new ArrayList<>();
        List<PendingPayment> posted = new ArrayList<>();
        try {
            for (PendingPayment payment : batch) {
                postInterbankJournal(payment, payment.command.transactionId());
                posted.add(payment);
                receipts.add(new InterbankPaymentReceipt(payment.command.transactionId(),
                        payment.route.channel(), PaymentStatus.SETTLED,
                        payment.source.bank(), payment.target.bank(), payment.command.amount(),
                        clearingResult.settlementInstructions().isEmpty() ? null
                                : clearingResult.settlementInstructions().get(0).id(),
                        batchId, completedAt));
            }
        } catch (RuntimeException exception) {
            posted.forEach(this::reverseJournalQuietly);
            reverseSettlementQuietly(clearingResult, exception);
            throw exception;
        }

        pendingBatches.remove(batchId);
        batch.forEach(payment -> releaseReservation(payment.command.sourceAccount(),
                payment.command.amount()));
        return new DnsBatchResult(batchId, clearingResult, settlementReceipt, receipts, completedAt);
    }

    public synchronized int pendingPaymentCount(String batchId) {
        return pendingBatches.getOrDefault(batchId, List.of()).size();
    }

    public synchronized Set<String> pendingBatchIds() {
        return new LinkedHashSet<>(pendingBatches.keySet());
    }

    public synchronized Money reservedDebit(AccountId accountId) {
        return pendingDebits.getOrDefault(accountId, Money.zeroCny());
    }

    private InterbankPaymentReceipt settleRtgs(PendingPayment payment) {
        Money amount = payment.command.amount();
        if (ledger.balance(payment.source.id()).compareTo(amount) < 0) {
            throw new InsufficientFundsException("customer funds insufficient: " + payment.source.id());
        }
        if (settlementAccounts.available(payment.source.bank()).compareTo(amount) < 0) {
            throw new InsufficientFundsException(
                    "settlement liquidity insufficient: " + payment.source.bank());
        }

        postInterbankJournal(payment, payment.command.transactionId());
        SettlementReceipt settlement;
        try {
            settlement = settlementEngine.settleRtgs(new SettlementInstruction(
                    "SI-RTGS-" + payment.command.transactionId().value(),
                    payment.source.bank(),
                    payment.target.bank(),
                    amount,
                    payment.command.batchId(),
                    payment.command.valueDate()));
        } catch (RuntimeException exception) {
            reverseJournalQuietly(payment);
            throw exception;
        }

        return new InterbankPaymentReceipt(payment.command.transactionId(), payment.route.channel(),
                PaymentStatus.SETTLED, payment.source.bank(), payment.target.bank(), amount,
                settlement.instructionId(), payment.command.batchId(), Instant.now());
    }

    private InterbankPaymentReceipt queueDns(PendingPayment payment) {
        Money alreadyReserved = pendingDebits.getOrDefault(payment.command.sourceAccount(),
                Money.zero(payment.command.amount().currency()));
        Money usable = ledger.balance(payment.source.id()).subtract(alreadyReserved);
        if (usable.compareTo(payment.command.amount()) < 0) {
            throw new InsufficientFundsException(
                    "customer funds insufficient after pending DNS debits: " + payment.source.id());
        }
        pendingBatches.computeIfAbsent(payment.command.batchId(), key -> new ArrayList<>()).add(payment);
        pendingDebits.merge(payment.command.sourceAccount(), payment.command.amount(), Money::add);
        return new InterbankPaymentReceipt(payment.command.transactionId(), payment.route.channel(),
                PaymentStatus.PENDING, payment.source.bank(), payment.target.bank(),
                payment.command.amount(), null, payment.command.batchId(), Instant.now());
    }

    private List<ClearingInstruction> toClearingInstructions(List<PendingPayment> batch) {
        List<ClearingInstruction> instructions = new ArrayList<>(batch.size());
        for (PendingPayment payment : batch) {
            instructions.add(new ClearingInstruction(
                    "CI-" + payment.command.transactionId().value(),
                    payment.source.bank(),
                    payment.target.bank(),
                    payment.command.amount(),
                    payment.command.reference(),
                    payment.command.valueDate()));
        }
        return instructions;
    }

    private void postInterbankJournal(PendingPayment payment, TransactionId transactionId) {
        LedgerAccount sourceDueFrom = ensureCentralBankDueFrom(payment.source);
        LedgerAccount targetDueFrom = ensureCentralBankDueFrom(payment.target);
        ledger.post(new JournalEntry(transactionId,
                "interbank payment " + payment.route.channel() + " " + payment.command.reference(),
                List.of(
                        LedgerPosting.debit(payment.source.id(), payment.command.amount()),
                        LedgerPosting.credit(sourceDueFrom.id(), payment.command.amount()),
                        LedgerPosting.debit(targetDueFrom.id(), payment.command.amount()),
                        LedgerPosting.credit(payment.target.id(), payment.command.amount())),
                Instant.now()));
    }

    private void reverseJournalQuietly(PendingPayment payment) {
        try {
            LedgerAccount sourceDueFrom = ensureCentralBankDueFrom(payment.source);
            LedgerAccount targetDueFrom = ensureCentralBankDueFrom(payment.target);
            TransactionId reversalId = TransactionId.of(
                    payment.command.transactionId().value() + "-REV");
            ledger.post(new JournalEntry(reversalId,
                    "reversal of " + payment.command.transactionId(),
                    List.of(
                            LedgerPosting.credit(payment.source.id(), payment.command.amount()),
                            LedgerPosting.debit(sourceDueFrom.id(), payment.command.amount()),
                            LedgerPosting.credit(targetDueFrom.id(), payment.command.amount()),
                            LedgerPosting.debit(payment.target.id(), payment.command.amount())),
                    Instant.now()));
        } catch (RuntimeException ignored) {
            // 补偿失败需进入人工/自动对账队列；演示系统不吞掉原始异常。
        }
    }

    private void reverseSettlementQuietly(ClearingResult clearingResult, RuntimeException original) {
        try {
            Map<BankId, Money> reversed = new LinkedHashMap<>();
            clearingResult.netPositions().forEach(
                    (bank, amount) -> reversed.put(bank, amount.negate()));
            settlementAccounts.settleNetPositions(reversed);
        } catch (RuntimeException compensationFailure) {
            original.addSuppressed(compensationFailure);
        }
    }

    private LedgerAccount ensureCentralBankDueFrom(LedgerAccount bankAccount) {
        AccountId accountId = AccountId.of("CB-DUE-FROM:" + bankAccount.bank());
        return ledger.ensureAccount(accountId, "存放央行款项 " + bankAccount.bank(),
                AccountType.CENTRAL_BANK_DUE_FROM, bankAccount.bank(), bankAccount.branch(),
                bankAccount.currency());
    }

    private void releaseReservation(AccountId accountId, Money amount) {
        Money remaining = pendingDebits.getOrDefault(accountId, Money.zero(amount.currency()))
                .subtract(amount);
        if (remaining.isZero()) {
            pendingDebits.remove(accountId);
        } else {
            pendingDebits.put(accountId, remaining);
        }
    }

    private record PendingPayment(InterbankPaymentCommand command, LedgerAccount source,
                                  LedgerAccount target, RouteDecision route) {
    }
}
