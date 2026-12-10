package com.banking.clearing.directory;

import com.banking.clearing.common.config.ClearingConfig;
import com.banking.clearing.common.error.DuplicateTransactionException;
import com.banking.clearing.common.error.NotFoundException;
import com.banking.clearing.common.id.BankId;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** SWIFT BIC 目录，用于跨境支付路由。 */
public final class SwiftBicDirectory {

    private final Map<String, BankId> bankByBic = new LinkedHashMap<>();

    /** 从 classpath 默认配置装配。 */
    public static SwiftBicDirectory withDefaultBics() {
        return from(ClearingConfig.load());
    }

    /** 按机构目录中配置了 BIC 的银行装配，BIC 与银行一一对应。 */
    public static SwiftBicDirectory from(ClearingConfig config) {
        SwiftBicDirectory directory = new SwiftBicDirectory();
        for (String code : config.list("bank.codes")) {
            config.find("bank." + code + ".bic").ifPresent(bic ->
                    directory.register(new SwiftBic(bic), BankId.of(code)));
        }
        return directory;
    }

    public synchronized void register(SwiftBic bic, BankId bank) {
        String key = bic.value().substring(0, 8);
        if (bankByBic.containsKey(key)) {
            throw new DuplicateTransactionException("SWIFT BIC already registered: " + key);
        }
        bankByBic.put(key, bank);
    }

    public Optional<BankId> find(String bic) {
        if (bic == null || bic.length() < 8) {
            return Optional.empty();
        }
        return Optional.ofNullable(bankByBic.get(bic.toUpperCase().substring(0, 8)));
    }

    public BankId require(String bic) {
        return find(bic).orElseThrow(() -> new NotFoundException("SWIFT BIC not found: " + bic));
    }
}
