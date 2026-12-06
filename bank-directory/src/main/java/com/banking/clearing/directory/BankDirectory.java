package com.banking.clearing.directory;

import com.banking.clearing.common.error.DuplicateTransactionException;
import com.banking.clearing.common.error.NotFoundException;
import com.banking.clearing.common.id.BankId;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** 银行法人机构目录。 */
public final class BankDirectory {

    private final Map<BankId, Bank> banks = new LinkedHashMap<>();

    public static BankDirectory withDefaultBanks() {
        BankDirectory directory = new BankDirectory();
        directory.register(new Bank(BankId.of("ICBC"), "中国工商银行", "工商银行", "102", "ICBKCNBJ"));
        directory.register(new Bank(BankId.of("ABC"), "中国农业银行", "农业银行", "103", "ABOCCNBJ"));
        directory.register(new Bank(BankId.of("BOC"), "中国银行", "中国银行", "104", "BKCHCNBJ"));
        directory.register(new Bank(BankId.of("CCB"), "中国建设银行", "建设银行", "105", "PCBCCNBJ"));
        directory.register(new Bank(BankId.of("BOCOM"), "交通银行", "交通银行", "301", "COMMCNSH"));
        directory.register(new Bank(BankId.of("CMB"), "招商银行", "招商银行", "308", "CMBCCNBS"));
        directory.register(new Bank(BankId.of("PBOC"), "中国人民银行", "人民银行", "001", "PBOCCNBJ"));
        return directory;
    }

    public synchronized void register(Bank bank) {
        if (banks.containsKey(bank.id())) {
            throw new DuplicateTransactionException("bank already registered: " + bank.id());
        }
        banks.put(bank.id(), bank);
    }

    public Optional<Bank> find(BankId id) {
        return Optional.ofNullable(banks.get(id));
    }

    public Optional<Bank> find(String id) {
        return find(BankId.of(id));
    }

    public Bank require(BankId id) {
        return find(id).orElseThrow(() -> new NotFoundException("bank not found: " + id));
    }

    public Optional<Bank> byCnapsCategory(String category) {
        return banks.values().stream()
                .filter(bank -> bank.cnapsCategory().equals(category))
                .findFirst();
    }

    public Collection<Bank> banks() {
        return Set.copyOf(banks.values());
    }

    public int size() {
        return banks.size();
    }
}
