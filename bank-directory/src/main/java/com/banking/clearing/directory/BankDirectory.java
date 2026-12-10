package com.banking.clearing.directory;

import com.banking.clearing.common.config.ClearingConfig;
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

    /** 从 classpath 默认配置装配。 */
    public static BankDirectory withDefaultBanks() {
        return from(ClearingConfig.load());
    }

    /** 按配置中的 {@code bank.codes} 与 {@code bank.<code>.*} 装配。 */
    public static BankDirectory from(ClearingConfig config) {
        BankDirectory directory = new BankDirectory();
        for (String code : config.list("bank.codes")) {
            String prefix = "bank." + code + ".";
            directory.register(new Bank(BankId.of(code),
                    config.require(prefix + "name"),
                    config.require(prefix + "shortName"),
                    config.require(prefix + "cnapsCategory"),
                    config.get(prefix + "bic", null)));
        }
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
