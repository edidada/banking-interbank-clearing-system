package com.banking.clearing.simulator;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.banking.clearing.common.config.ClearingConfig;
import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.money.Money;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SimulationContextTest {

    @Test
    void buildsDirectoriesAndSettlementAccountsFromProvidedConfig(@TempDir Path tempDir)
            throws IOException {
        Path file = tempDir.resolve("simulation.properties");
        Files.writeString(file, String.join("\n",
                "bank.codes=TB1,TB2",
                "bank.TB1.name=测试银行一",
                "bank.TB1.shortName=测一",
                "bank.TB1.cnapsCategory=901",
                "bank.TB1.bic=TESTCNB1",
                "bank.TB2.name=测试银行二",
                "bank.TB2.shortName=测二",
                "bank.TB2.cnapsCategory=902",
                "bank.TB2.bic=TESTCNB2",
                "bin.prefixes=990001",
                "bin.990001.issuer=TB1",
                "bin.990001.cardType=DEBIT",
                "cnaps.codes=901100000001",
                "branch.codes=TB1-BJ-001",
                "branch.TB1-BJ-001.bank=TB1",
                "branch.TB1-BJ-001.name=测试银行一北京分行",
                "branch.TB1-BJ-001.cnaps=901100000001",
                "branch.TB1-BJ-001.bic=TESTCNB1",
                "simulation.banks=TB1,TB2",
                "simulation.bank.TB1.branch=TB1-BJ-001",
                "simulation.bank.TB1.liquidity=123456.78",
                "simulation.bank.TB2.branch=TB1-BJ-001",
                "simulation.bank.TB2.liquidity=5000.00",
                "simulation.rtgsThreshold=1000.00"), StandardCharsets.UTF_8);
        ClearingConfig config = ClearingConfig.fromPath(file);

        SimulationContext context = SimulationContext.create(config);

        assertEquals("测试银行二", context.bankDirectory().require(BankId.of("TB2")).name());
        assertEquals(BankId.of("TB1"),
                context.binRegistry().resolveIssuer("9900010000000000").orElseThrow());
        assertEquals(Money.cny("123456.78"),
                context.settlementAccountBook().balance(BankId.of("TB1")));
        assertEquals(Money.cny("5000.00"),
                context.settlementAccountBook().balance(BankId.of("TB2")));
        assertEquals(Money.cny("1000.00"), context.routingEngine().rtgsThreshold());
    }
}