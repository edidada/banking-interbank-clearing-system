package com.banking.clearing.common.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.banking.clearing.common.error.ConfigurationException;
import com.banking.clearing.common.money.Money;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ClearingConfigTest {

    @Test
    void loadsDefaultConfigIncludingChineseBankNames() {
        ClearingConfig config = ClearingConfig.load();

        assertTrue(config.source().endsWith("clearing.properties"));
        assertEquals(List.of("ICBC", "ABC", "BOC", "CCB", "BOCOM", "CMB", "PBOC"),
                config.list("bank.codes"));
        assertEquals("中国工商银行", config.require("bank.ICBC.name"));
        assertEquals("102", config.require("bank.ICBC.cnapsCategory"));
        assertEquals(Money.cny("1000000.00"), config.money("simulation.bank.ICBC.liquidity"));
    }

    @Test
    void reportsKeyAndSourceWhenKeyIsMissing() {
        ClearingConfig config = ClearingConfig.load();

        ConfigurationException exception = assertThrows(ConfigurationException.class,
                () -> config.require("bank.UNKNOWN.name"));

        assertTrue(exception.getMessage().contains("bank.UNKNOWN.name"));
        assertTrue(exception.getMessage().contains("clearing.properties"));
    }

    @Test
    void readsExternalFileAndTrimsListValues(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("custom.properties");
        Files.writeString(file, String.join("\n",
                "demo.amount=12.34",
                "demo.mode=on",
                "demo.items=a, b ,c"), StandardCharsets.UTF_8);

        ClearingConfig config = ClearingConfig.fromPath(file);

        assertEquals(Money.cny("12.34"), config.money("demo.amount"));
        assertEquals(List.of("a", "b", "c"), config.list("demo.items"));
        assertEquals("on", config.require("demo.mode"));
    }

    @Test
    void rejectsInvalidNumbersAndMissingFiles(@TempDir Path tempDir) throws IOException {
        Path invalid = tempDir.resolve("invalid.properties");
        Files.writeString(invalid, "demo.amount=abc\n", StandardCharsets.UTF_8);
        ClearingConfig config = ClearingConfig.fromPath(invalid);

        assertThrows(ConfigurationException.class, () -> config.money("demo.amount"));
        assertThrows(ConfigurationException.class, () -> config.integer("demo.amount"));
        assertThrows(ConfigurationException.class,
                () -> ClearingConfig.fromPath(tempDir.resolve("absent.properties")));
    }
}