package com.banking.clearing.directory;

import com.banking.clearing.common.error.DuplicateTransactionException;
import com.banking.clearing.common.error.NotFoundException;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** CNAPS 联行号目录。 */
public final class CnapsDirectory {

    private final Map<String, CnapsCode> codes = new LinkedHashMap<>();

    public static CnapsDirectory withDefaultCodes() {
        CnapsDirectory directory = new CnapsDirectory();
        directory.register(new CnapsCode("102100000001")); // 工商银行北京
        directory.register(new CnapsCode("102200000001")); // 工商银行上海
        directory.register(new CnapsCode("103100000001")); // 农业银行北京
        directory.register(new CnapsCode("104100000001")); // 中国银行北京
        directory.register(new CnapsCode("105100000001")); // 建设银行北京
        directory.register(new CnapsCode("105200000001")); // 建设银行上海
        directory.register(new CnapsCode("301100000001")); // 交通银行北京
        directory.register(new CnapsCode("308100000001")); // 招商银行北京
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
