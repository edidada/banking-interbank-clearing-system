package com.banking.clearing.directory;

import com.banking.clearing.common.config.ClearingConfig;
import com.banking.clearing.common.error.ConfigurationException;
import com.banking.clearing.common.error.DuplicateTransactionException;
import com.banking.clearing.common.id.BankId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * 卡 BIN 注册表。按最长前缀优先匹配，模拟 BIN Directory + BIN Cache。
 */
public final class BinRegistry {

    private final List<BinEntry> entries = new ArrayList<>();

    /** 从 classpath 默认配置装配。 */
    public static BinRegistry withDefaultBins() {
        return from(ClearingConfig.load());
    }

    /** 按配置中的 {@code bin.prefixes} 与 {@code bin.<prefix>.*} 装配。 */
    public static BinRegistry from(ClearingConfig config) {
        BinRegistry registry = new BinRegistry();
        for (String prefix : config.list("bin.prefixes")) {
            String key = "bin." + prefix + ".";
            registry.register(new BinEntry(prefix, config.get(key + "rangeTo", prefix),
                    BankId.of(config.require(key + "issuer")),
                    cardType(config, key + "cardType"),
                    config.get(key + "country", "CN")));
        }
        return registry;
    }

    private static CardType cardType(ClearingConfig config, String key) {
        String raw = config.require(key);
        try {
            return CardType.valueOf(raw.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new ConfigurationException(
                    "config key '" + key + "' is not a valid card type: '" + raw + "'", exception);
        }
    }

    public synchronized void register(BinEntry entry) {
        boolean duplicated = entries.stream()
                .anyMatch(existing -> existing.rangeFrom().equals(entry.rangeFrom())
                        && existing.rangeTo().equals(entry.rangeTo())
                        && existing.issuer().equals(entry.issuer()));
        if (duplicated) {
            throw new DuplicateTransactionException("BIN entry already registered: " + entry.rangeFrom());
        }
        entries.add(entry);
        entries.sort(Comparator.comparingInt(BinEntry::rangeLength)
                .reversed()
                .thenComparing(BinEntry::rangeFrom));
    }

    /** 返回最长匹配的 BIN 条目。 */
    public synchronized Optional<BinEntry> lookup(String cardNumber) {
        return entries.stream().filter(entry -> entry.matches(cardNumber)).findFirst();
    }

    public Optional<BankId> resolveIssuer(String cardNumber) {
        return lookup(cardNumber).map(BinEntry::issuer);
    }

    public synchronized List<BinEntry> entries() {
        return List.copyOf(entries);
    }
}
