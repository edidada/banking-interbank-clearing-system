package com.banking.clearing.directory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.id.BranchId;
import org.junit.jupiter.api.Test;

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
}
