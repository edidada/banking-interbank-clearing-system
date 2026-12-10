package com.banking.clearing.directory;

import com.banking.clearing.common.config.ClearingConfig;
import com.banking.clearing.common.error.DuplicateTransactionException;
import com.banking.clearing.common.error.NotFoundException;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** CNAPS 联行号目录。 */
public final class CnapsDirectory {

    private final Map<String, CnapsCode> codes = new LinkedHashMap<>();

    /** 从 classpath 默认配置装配。 */
    public static CnapsDirectory withDefaultCodes() {
        return from(ClearingConfig.load());
    }

    /** 按配置中的 {@code cnaps.codes} 装配。 */
    public static CnapsDirectory from(ClearingConfig config) {
        CnapsDirectory directory = new CnapsDirectory();
        for (String code : config.list("cnaps.codes")) {
            directory.register(new CnapsCode(code));
        }
        return directory;
    }

    public synchronized void register(CnapsCode code) {
        if (codes.containsKey(code.value())) {
            throw new DuplicateTransactionException("CNAPS code already registered: " + code.value());
        }
        codes.put(code.value(), code);
    }

    public Optional<CnapsCode> find(String code) {
        return Optional.ofNullable(codes.get(code));
    }

    public CnapsCode require(String code) {
        return find(code).orElseThrow(() -> new NotFoundException("CNAPS code not found: " + code));
    }

    public Optional<CnapsCode> byBankCategory(String category) {
        return codes.values().stream()
                .filter(code -> code.bankCategory().equals(category))
                .findFirst();
    }

    public Collection<CnapsCode> codes() {
        return codes.values().stream().toList();
    }
}
