package com.banking.clearing.directory;

import com.banking.clearing.common.error.DuplicateTransactionException;
import com.banking.clearing.common.error.NotFoundException;
import com.banking.clearing.common.id.BankId;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** SWIFT BIC 目录，用于跨境支付路由。 */
public final class SwiftBicDirectory {

    private final Map<String, BankId> bankByBic = new LinkedHashMap<>();

    public static SwiftBicDirectory withDefaultBics() {
        SwiftBicDirectory directory = new SwiftBicDirectory();
        directory.register(new SwiftBic("ICBKCNBJ"), BankId.of("ICBC"));
        directory.register(new SwiftBic("ABOCCNBJ"), BankId.of("ABC"));
        directory.register(new SwiftBic("BKCHCNBJ"), BankId.of("BOC"));
        directory.register(new SwiftBic("PCBCCNBJ"), BankId.of("CCB"));
        directory.register(new SwiftBic("COMMCNSH"), BankId.of("BOCOM"));
        directory.register(new SwiftBic("CMBCCNBS"), BankId.of("CMB"));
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
