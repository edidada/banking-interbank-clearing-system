package com.banking.clearing.directory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.banking.clearing.common.config.ClearingConfig;
import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.id.BranchId;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BankDirectoryTest {

    @Test
    void resolvesBankByBinAndCnapsCategory() {
        BankDirectory banks = BankDirectory.withDefaultBanks();
        BinRegistry bins = BinRegistry.withDefaultBins();
        CnapsDirectory cnaps = CnapsDirectory.withDefaultCodes();

        assertEquals(BankId.of("ICBC"), bins.resolveIssuer("6222021234567890").orElseThrow());
        assertEquals(BankId.of("CCB"), bins.resolveIssuer("622700 1234 5678 9012").orElseThrow());
        assertTrue(bins.resolveIssuer("6229991234567890").isEmpty());
        assertEquals(BankId.of("ICBC"), banks.byCnapsCategory("102").orElseThrow().id());
        assertEquals("102", cnaps.require("102100000001").bankCategory());
        assertEquals("1000", new CnapsCode("102100000001").regionCode());
        assertFalse(CnapsCode.isStructurallyValid("10210000000"));
    }

    @Test
    void prefersLongestBinPrefix() {
        BinRegistry registry = new BinRegistry();
        registry.register(BinEntry.exact("622202", BankId.of("ICBC"), CardType.DEBIT));
        registry.register(new BinEntry(
                "62220200", "62220209", BankId.of("CCB"), CardType.CREDIT, "CN"));

        assertEquals(BankId.of("CCB"), registry.resolveIssuer("6222020012345678").orElseThrow());
        assertEquals(BankId.of("ICBC"), registry.resolveIssuer("6222029912345678").orElseThrow());
    }

    @Test
    void validatesSwiftBic() {
        assertTrue(SwiftBic.isValid("ICBKCNBJ"));
        assertTrue(SwiftBic.isValid("ICBKCNBJXXX"));
        assertFalse(SwiftBic.isValid("ICBKCNB"));
        assertFalse(SwiftBic.isValid("12CKCNBJ"));
        assertEquals("ICBK", new SwiftBic("ICBKCNBJXXX").bankCode());
        assertEquals("XXX", new SwiftBic("ICBKCNBJ").branchCode());
    }

    @Test
    void findsBranchByCnapsCode() {
        BranchDirectory branches = BranchDirectory.withDefaultBranches();
        Branch branch = branches.require(BranchId.of("ICBC-BJ-001"));

        assertEquals(BranchId.of("ICBC-BJ-001"), branch.id());
        assertEquals(branch, branches.findByCnaps("102100000001").orElseThrow());
        assertEquals(2, branches.byBank(BankId.of("ICBC")).size());
        assertThrows(IllegalArgumentException.class, () -> new SwiftBic("BAD"));
    }

    @Test
    void assemblesAllDirectoriesFromProvidedConfig(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("directory.properties");
        Files.writeString(file, String.join("\n",
                "bank.codes=TBANK",
                "bank.TBANK.name=测试银行",
                "bank.TBANK.shortName=测试",
                "bank.TBANK.cnapsCategory=999",
                "bank.TBANK.bic=TESTCNBJ",
                "bin.prefixes=990001",
                "bin.990001.issuer=TBANK",
                "bin.990001.cardType=CREDIT",
                "cnaps.codes=999100000001",
                "branch.codes=TBANK-BJ-001",
                "branch.TBANK-BJ-001.bank=TBANK",
                "branch.TBANK-BJ-001.name=测试银行北京分行",
                "branch.TBANK-BJ-001.cnaps=999100000001",
                "branch.TBANK-BJ-001.bic=TESTCNBJ"), StandardCharsets.UTF_8);
        ClearingConfig config = ClearingConfig.fromPath(file);

        BankDirectory banks = BankDirectory.from(config);
        BinRegistry bins = BinRegistry.from(config);
        CnapsDirectory cnaps = CnapsDirectory.from(config);
        SwiftBicDirectory bics = SwiftBicDirectory.from(config);
        BranchDirectory branches = BranchDirectory.from(config);

        assertEquals("测试银行", banks.require(BankId.of("TBANK")).name());
        assertEquals(BankId.of("TBANK"), bins.resolveIssuer("9900011234567890").orElseThrow());
        assertEquals(CardType.CREDIT, bins.lookup("9900011234567890").orElseThrow().cardType());
        assertEquals("999", cnaps.require("999100000001").bankCategory());
        assertEquals(BankId.of("TBANK"), bics.find("TESTCNBJ").orElseThrow());
        assertEquals(BranchId.of("TBANK-BJ-001"), branches.require(BranchId.of("TBANK-BJ-001")).id());
        assertEquals(branches.require(BranchId.of("TBANK-BJ-001")),
                branches.findByCnaps("999100000001").orElseThrow());
    }
}
