package com.banking.clearing.interbranch;

import com.banking.clearing.common.account.AccountType;
import com.banking.clearing.common.error.ValidationException;
import com.banking.clearing.common.id.AccountId;
import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.id.BranchId;
import com.banking.clearing.common.money.Money;
import com.banking.clearing.ledger.JournalEntry;
import com.banking.clearing.ledger.Ledger;
import com.banking.clearing.ledger.LedgerAccount;
import com.banking.clearing.ledger.LedgerPosting;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 支行内部往来核算。
 *
 * <p>北京支行向上海支行转账时：</p>
 * <pre>
 * 北京支行：借 客户存款，贷 行内往来-应付
 * 上海支行：借 行内往来-应收，贷 客户存款
 * </pre>
 *
 * <p>全行合并后，行内往来应收与应付互相抵销，客户存款总额不变。</p>
 */
public final class InterBranchAccountingService {

    private final Ledger ledger;

    public InterBranchAccountingService(Ledger ledger) {
        this.ledger = ledger;
    }

    public InterBranchTransferReceipt transfer(InterBranchTransferCommand command) {
        LedgerAccount source = ledger.requireAccount(command.sourceAccount());
        LedgerAccount target = ledger.requireAccount(command.targetAccount());

        if (!source.bank().equals(target.bank())) {
            throw new ValidationException("inter-branch accounting requires the same legal entity");
        }
        if (source.branch().equals(target.branch())) {
            throw new ValidationException("accounts belong to the same branch; use intra-bank transfer");
        }
        if (!source.currency().equals(target.currency())) {
            throw new ValidationException("currency mismatch between source and target accounts");
        }

        String currency = source.currency();
        AccountId dueToId = dueAccountId("IB-DUE-TO", source.bank(), source.branch());
        AccountId dueFromId = dueAccountId("IB-DUE-FROM", target.bank(), target.branch());
        LedgerAccount dueTo = ledger.ensureAccount(dueToId,
                "行内往来-应付 " + source.branch(), AccountType.INTERBRANCH_DUE_TO,
                source.bank(), source.branch(), currency);
        LedgerAccount dueFrom = ledger.ensureAccount(dueFromId,
                "行内往来-应收 " + target.branch(), AccountType.INTERBRANCH_DUE_FROM,
                target.bank(), target.branch(), currency);

        Instant postedAt = Instant.now();
        ledger.post(new JournalEntry(command.transactionId(), command.narrative(), List.of(
                LedgerPosting.debit(source.id(), command.amount()),
                LedgerPosting.credit(dueTo.id(), command.amount()),
                LedgerPosting.debit(dueFrom.id(), command.amount()),
                LedgerPosting.credit(target.id(), command.amount())), postedAt));

        return new InterBranchTransferReceipt(command.transactionId(), source.id(), target.id(),
                source.branch(), target.branch(), command.amount(), dueTo.id(), dueFrom.id(), postedAt);
    }

    public BranchPosition position(BranchId branchId) {
        return positions(null).stream()
                .filter(position -> position.branch().equals(branchId))
                .findFirst()
                .orElse(new BranchPosition(branchId, Money.zeroCny(), Money.zeroCny(), Money.zeroCny()));
    }

    /** 汇总某银行（或全部银行）各支行的内部往来头寸。 */
    public List<BranchPosition> positions(BankId bankId) {
        Map<BranchId, Money> dueFrom = new LinkedHashMap<>();
        Map<BranchId, Money> dueTo = new LinkedHashMap<>();
        for (LedgerAccount account : ledger.accounts()) {
            if (bankId != null && !account.bank().equals(bankId)) {
                continue;
            }
            if (account.type() == AccountType.INTERBRANCH_DUE_FROM) {
                dueFrom.merge(account.branch(), account.balance(), Money::add);
            } else if (account.type() == AccountType.INTERBRANCH_DUE_TO) {
                dueTo.merge(account.branch(), account.balance(), Money::add);
            }
        }

        List<BranchPosition> positions = new ArrayList<>();
        dueFrom.keySet().stream().sorted().forEach(branch -> positions.add(buildPosition(branch, dueFrom, dueTo)));
        dueTo.keySet().stream().sorted()
                .filter(branch -> !dueFrom.containsKey(branch))
                .forEach(branch -> positions.add(buildPosition(branch, dueFrom, dueTo)));
        return positions;
    }

    private BranchPosition buildPosition(BranchId branch, Map<BranchId, Money> dueFrom,
                                         Map<BranchId, Money> dueTo) {
        Money from = dueFrom.getOrDefault(branch, Money.zeroCny());
        Money to = dueTo.getOrDefault(branch, Money.zeroCny());
        return new BranchPosition(branch, from, to, from.subtract(to));
    }

    private AccountId dueAccountId(String prefix, BankId bank, BranchId branch) {
        return AccountId.of(prefix + ":" + bank + ":" + branch);
    }
}
