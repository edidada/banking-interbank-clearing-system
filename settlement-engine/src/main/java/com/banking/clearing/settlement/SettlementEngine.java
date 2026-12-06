package com.banking.clearing.settlement;

import com.banking.clearing.engine.ClearingResult;
import com.banking.clearing.engine.SettlementInstruction;
import com.banking.clearing.settlement.account.SettlementAccountBook;

/** 结算引擎门面，统一 RTGS 与 DNS。 */
public final class SettlementEngine {

    private final RtgsSettlementEngine rtgs;
    private final DnsSettlementEngine dns;

    public SettlementEngine(SettlementAccountBook accountBook) {
        this.rtgs = new RtgsSettlementEngine(accountBook);
        this.dns = new DnsSettlementEngine(accountBook);
    }

    public SettlementReceipt settleRtgs(SettlementInstruction instruction) {
        return rtgs.settle(instruction);
    }

    public SettlementBatchReceipt settleDns(ClearingResult clearingResult) {
        return dns.settle(clearingResult);
    }

    public RtgsSettlementEngine rtgs() {
        return rtgs;
    }

    public DnsSettlementEngine dns() {
        return dns;
    }
}
