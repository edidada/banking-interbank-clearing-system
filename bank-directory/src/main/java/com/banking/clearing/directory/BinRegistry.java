package com.banking.clearing.directory;

import com.banking.clearing.common.error.DuplicateTransactionException;
import com.banking.clearing.common.id.BankId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * 卡 BIN 注册表。按最长前缀优先匹配，模拟 BIN Directory + BIN Cache。
 */
public final class BinRegistry {

    private final List<BinEntry> entries = new ArrayList<>();

    public static BinRegistry withDefaultBins() {
        BinRegistry registry = new BinRegistry();
        registry.register(BinEntry.exact("622202", BankId.of("ICBC"), CardType.DEBIT));
        registry.register(BinEntry.exact("622848", BankId.of("ABC"), CardType.DEBIT));
        registry.register(BinEntry.exact("621661", BankId.of("BOC"), CardType.CREDIT));
        registry.register(BinEntry.exact("622700", BankId.of("CCB"), CardType.DEBIT));
        registry.register(BinEntry.exact("622260", BankId.of("BOCOM"), CardType.DEBIT));
        registry.register(BinEntry.exact("622588", BankId.of("CMB"), CardType.DEBIT));
        return registry;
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
