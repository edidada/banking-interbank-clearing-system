package com.banking.clearing.simulator;

import com.banking.clearing.common.account.AccountType;
import com.banking.clearing.common.config.ClearingConfig;
import com.banking.clearing.common.id.AccountId;
import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.id.BranchId;
import com.banking.clearing.common.id.TransactionId;
import com.banking.clearing.common.money.Money;
import com.banking.clearing.crossborder.CrossBorderTransferService;
import com.banking.clearing.directory.BankDirectory;
import com.banking.clearing.directory.BinRegistry;
import com.banking.clearing.directory.BranchDirectory;
import com.banking.clearing.directory.CnapsDirectory;
import com.banking.clearing.directory.SwiftBicDirectory;
import com.banking.clearing.engine.ClearingEngine;
import com.banking.clearing.interbank.InterbankTransferService;
import com.banking.clearing.interbranch.InterBranchAccountingService;
import com.banking.clearing.intrabank.IntraBankTransferService;
import com.banking.clearing.ledger.InMemoryLedger;
import com.banking.clearing.ledger.JournalEntry;
import com.banking.clearing.ledger.Ledger;
import com.banking.clearing.ledger.LedgerAccount;
import com.banking.clearing.ledger.LedgerPosting;
import com.banking.clearing.liquidity.LiquidityManagementService;
import com.banking.clearing.persistence.SqliteDatabase;
import com.banking.clearing.persistence.SqliteLedger;
import com.banking.clearing.persistence.SqliteSettlementAccountBook;
import com.banking.clearing.reconciliation.ReconciliationService;
import com.banking.clearing.routing.PaymentRoutingEngine;
import com.banking.clearing.settlement.SettlementEngine;
import com.banking.clearing.settlement.account.SettlementAccountBook;
import com.banking.clearing.settlement.account.InMemorySettlementAccountBook;
import java.util.List;

/**
 * 标准演示环境：默认机构目录、央行清算账户、账务引擎与各业务服务。
 */
public final class SimulationContext {

    private final BankDirectory bankDirectory;
    private final BinRegistry binRegistry;
    private final CnapsDirectory cnapsDirectory;
    private final SwiftBicDirectory swiftBicDirectory;
    private final BranchDirectory branchDirectory;
    private final Ledger ledger;
    private final SettlementAccountBook settlementAccountBook;
    private final ClearingEngine clearingEngine;
    private final SettlementEngine settlementEngine;
    private final PaymentRoutingEngine routingEngine;
    private final IntraBankTransferService intraBankTransferService;
    private final InterBranchAccountingService interBranchAccountingService;
    private final InterbankTransferService interbankTransferService;
    private final LiquidityManagementService liquidityManagementService;
    private final ReconciliationService reconciliationService;
    private final CrossBorderTransferService crossBorderTransferService;

    private SimulationContext(PaymentRoutingEngine routingEngine, BankDirectory bankDirectory,
                              BinRegistry binRegistry, CnapsDirectory cnapsDirectory,
                              SwiftBicDirectory swiftBicDirectory, BranchDirectory branchDirectory,
                              Ledger ledger, SettlementAccountBook settlementAccountBook) {
        this.routingEngine = routingEngine;
        this.bankDirectory = bankDirectory;
        this.binRegistry = binRegistry;
        this.cnapsDirectory = cnapsDirectory;
        this.swiftBicDirectory = swiftBicDirectory;
        this.branchDirectory = branchDirectory;
        this.ledger = ledger;
        this.settlementAccountBook = settlementAccountBook;
        this.clearingEngine = new ClearingEngine();
        this.settlementEngine = new SettlementEngine(settlementAccountBook);
        this.intraBankTransferService = new IntraBankTransferService(ledger);
        this.interBranchAccountingService = new InterBranchAccountingService(ledger);
        this.interbankTransferService = new InterbankTransferService(ledger, routingEngine,
                clearingEngine, settlementEngine, settlementAccountBook);
        this.liquidityManagementService = new LiquidityManagementService(settlementAccountBook);
        this.reconciliationService = new ReconciliationService();
        this.crossBorderTransferService = new CrossBorderTransferService(routingEngine);
    }

    public static SimulationContext create() {
        ClearingConfig config = ClearingConfig.load();
        return create(config, config.money("simulation.rtgsThreshold"));
    }

    public static SimulationContext create(Money rtgsThreshold) {
        return create(ClearingConfig.load(), rtgsThreshold);
    }

    public static SimulationContext create(ClearingConfig config) {
        return create(config, config.money("simulation.rtgsThreshold"));
    }

public static SimulationContext create(ClearingConfig config, Money rtgsThreshold) {
        return create(config, rtgsThreshold, new InMemoryLedger(), new InMemorySettlementAccountBook());
    }

    /** 使用 SQLite 账务与清算账户，数据写入 {@code db.path} 指定的文件。 */
    public static SimulationContext createPersistent(ClearingConfig config, SqliteDatabase database) {
        return createPersistent(config, config.money("simulation.rtgsThreshold"), database);
    }

    public static SimulationContext createPersistent(ClearingConfig config, Money rtgsThreshold,
                                                     SqliteDatabase database) {
        return create(config, rtgsThreshold,
                new SqliteLedger(database), new SqliteSettlementAccountBook(database));
    }

    private static SimulationContext create(ClearingConfig config, Money rtgsThreshold,
                                            Ledger ledger, SettlementAccountBook settlement) {
        BankDirectory banks = BankDirectory.from(config);
        BinRegistry bins = BinRegistry.from(config);
        CnapsDirectory cnaps = CnapsDirectory.from(config);
        SwiftBicDirectory swift = SwiftBicDirectory.from(config);
        BranchDirectory branches = BranchDirectory.from(config);

        for (String code : config.list("simulation.banks")) {
            String prefix = "simulation.bank." + code + ".";
            openBank(ledger, settlement, BankId.of(code),
                    BranchId.of(config.require(prefix + "branch")),
                    config.money(prefix + "liquidity"));
        }

        PaymentRoutingEngine routing = new PaymentRoutingEngine(banks, bins, swift, rtgsThreshold);
        return new SimulationContext(routing, banks, bins, cnaps, swift, branches, ledger, settlement);
    }

    private static void openBank(Ledger ledger, SettlementAccountBook settlement, BankId bank,
                                 BranchId branch, Money liquidity) {
        settlement.open(bank, liquidity);
        LedgerAccount dueFrom = ledger.openAccount(AccountId.of("CB-DUE-FROM:" + bank),
                "存放央行款项 " + bank, AccountType.CENTRAL_BANK_DUE_FROM,
                bank, branch, liquidity.currency());
        LedgerAccount equity = ledger.openAccount(AccountId.of("OPENING-EQUITY:" + bank),
                "期初权益 " + bank, AccountType.OPENING_EQUITY, bank, branch, liquidity.currency());
        ledger.post(JournalEntry.of(TransactionId.of("OPEN-" + bank), "opening liquidity " + bank,
                List.of(LedgerPosting.debit(dueFrom.id(), liquidity),
                        LedgerPosting.credit(equity.id(), liquidity))));
    }

    /** 开立客户存款账户，使用期初权益作为演示资金来源。 */
    public LedgerAccount openCustomerAccount(String accountId, BankId bank, BranchId branch,
                                             Money openingBalance) {
        LedgerAccount customer = ledger.openAccount(AccountId.of(accountId), "客户 " + accountId,
                AccountType.CUSTOMER_DEPOSIT, bank, branch, openingBalance.currency());
        LedgerAccount equity = ledger.requireAccount(AccountId.of("OPENING-EQUITY:" + bank));
        ledger.post(JournalEntry.of(TransactionId.of("OPEN-CUST-" + accountId),
                "opening customer balance " + accountId,
                List.of(LedgerPosting.debit(equity.id(), openingBalance),
                        LedgerPosting.credit(customer.id(), openingBalance))));
        return customer;
    }

    public BankDirectory bankDirectory() {
        return bankDirectory;
    }

    public BinRegistry binRegistry() {
        return binRegistry;
    }

    public CnapsDirectory cnapsDirectory() {
        return cnapsDirectory;
    }

    public SwiftBicDirectory swiftBicDirectory() {
        return swiftBicDirectory;
    }

    public BranchDirectory branchDirectory() {
        return branchDirectory;
    }

    public Ledger ledger() {
        return ledger;
    }

    public SettlementAccountBook settlementAccountBook() {
        return settlementAccountBook;
    }

    public ClearingEngine clearingEngine() {
        return clearingEngine;
    }

    public SettlementEngine settlementEngine() {
        return settlementEngine;
    }

    public PaymentRoutingEngine routingEngine() {
        return routingEngine;
    }

    public IntraBankTransferService intraBankTransferService() {
        return intraBankTransferService;
    }

    public InterBranchAccountingService interBranchAccountingService() {
        return interBranchAccountingService;
    }

    public InterbankTransferService interbankTransferService() {
        return interbankTransferService;
    }

    public LiquidityManagementService liquidityManagementService() {
        return liquidityManagementService;
    }

    public ReconciliationService reconciliationService() {
        return reconciliationService;
    }

    public CrossBorderTransferService crossBorderTransferService() {
        return crossBorderTransferService;
    }
}



