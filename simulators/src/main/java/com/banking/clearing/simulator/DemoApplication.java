package com.banking.clearing.simulator;

import com.banking.clearing.common.config.ClearingConfig;
import com.banking.clearing.common.error.ConfigurationException;
import com.banking.clearing.common.id.AccountId;
import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.id.BranchId;
import com.banking.clearing.common.id.TransactionId;
import com.banking.clearing.common.money.Money;
import com.banking.clearing.engine.ClearingInstruction;
import com.banking.clearing.engine.ClearingResult;
import com.banking.clearing.interbank.InterbankPaymentCommand;
import com.banking.clearing.interbank.InterbankPaymentReceipt;
import com.banking.clearing.interbranch.BranchPosition;
import com.banking.clearing.interbranch.InterBranchTransferCommand;
import com.banking.clearing.intrabank.TransferCommand;
import com.banking.clearing.persistence.ClearingRepository;
import com.banking.clearing.persistence.SqliteDatabase;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.ThreadContext;

/**
 * 命令行演示：行内转账、支行往来、跨行 RTGS 与多边轧差。
 *
 * <p>运行：{@code mvn -q -pl simulators exec:java} 或通过 IDE 启动。</p>
 *
 * <p>账户、机构、金额、批次与清分指令全部来自 {@code clearing.properties}，
 * 可用 {@code -Dclearing.config=<文件路径>} 覆盖；日志滚动规则见
 * {@code simulators/src/main/resources/log4j2.xml}。</p>
 */
public final class DemoApplication {

    private static final Logger LOG = LogManager.getLogger(DemoApplication.class);

    private DemoApplication() {
    }

    public static void main(String[] args) {
        ThreadContext.put("traceId", "demo-" + Long.toHexString(System.currentTimeMillis()));
        long startedAt = System.nanoTime();
        try {
            ClearingConfig config = ClearingConfig.load();
            LOG.info("clearing demo started, config={}", config.source());
            Path databasePath = Path.of(config.require("db.path"));
            boolean recreate = config.flag("db.recreate", false);
            try (SqliteDatabase database = SqliteDatabase.open(databasePath, recreate)) {
                LOG.info("sqlite database ready: path={}, recreate={}", database.path(), recreate);
                runDemo(config, database);
            }
            LOG.info("clearing demo finished, elapsedMs={}",
                    (System.nanoTime() - startedAt) / 1_000_000);
        } catch (RuntimeException e) {
            LOG.error("clearing demo failed, elapsedMs={}",
                    (System.nanoTime() - startedAt) / 1_000_000, e);
            throw e;
        } finally {
            ThreadContext.clearAll();
        }
    }

    private static void runDemo(ClearingConfig config, SqliteDatabase database) {
        SimulationContext context = SimulationContext.createPersistent(config,
                config.money("demo.rtgsThreshold"), database);
        Map<String, AccountId> accounts = openAccounts(context, config);

        TransactionId intraTransaction = TransactionId.of(
                config.require("demo.intra.transactionId"));
        AccountId intraFrom = account(accounts, config.require("demo.intra.from"));
        AccountId intraTo = account(accounts, config.require("demo.intra.to"));
        Money intraAmount = config.money("demo.intra.amount");
        context.intraBankTransferService().transfer(new TransferCommand(
                intraTransaction, intraFrom, intraTo, intraAmount,
                config.require("demo.intra.narrative")));
        LOG.info("intra-bank transfer settled: transactionId={}, from={}, to={}, amount={}, "
                        + "fromBalance={}, toBalance={}",
                intraTransaction, intraFrom, intraTo, intraAmount,
                context.ledger().balance(intraFrom), context.ledger().balance(intraTo));

        TransactionId interBranchTransaction = TransactionId.of(
                config.require("demo.interBranch.transactionId"));
        String interBranchFromName = config.require("demo.interBranch.from");
        AccountId interBranchFrom = account(accounts, interBranchFromName);
        AccountId interBranchTo = account(accounts, config.require("demo.interBranch.to"));
        Money interBranchAmount = config.money("demo.interBranch.amount");
        context.interBranchAccountingService().transfer(new InterBranchTransferCommand(
                interBranchTransaction, interBranchFrom, interBranchTo, interBranchAmount,
                config.require("demo.interBranch.narrative")));
        BranchId positionBranch = BranchId.of(
                config.require("demo.account." + interBranchFromName + ".branch"));
        BranchPosition position = context.interBranchAccountingService().position(positionBranch);
        LOG.info("inter-branch transfer settled: transactionId={}, branch={}, dueFrom={}, "
                        + "dueTo={}, netPosition={}",
                interBranchTransaction, position.branch(), position.dueFrom(),
                position.dueTo(), position.netPosition());

        TransactionId rtgsTransaction = TransactionId.of(config.require("demo.rtgs.transactionId"));
        AccountId rtgsFrom = account(accounts, config.require("demo.rtgs.from"));
        AccountId rtgsTo = account(accounts, config.require("demo.rtgs.to"));
        InterbankPaymentReceipt receipt = context.interbankTransferService().pay(
                InterbankPaymentCommand.of(rtgsTransaction, rtgsFrom, rtgsTo,
                        config.money("demo.rtgs.amount")));
        LOG.info("interbank payment settled: transactionId={}, channel={}, status={}, amount={}, "
                        + "sourceBank={}, targetBank={}, settlementId={}",
                receipt.transactionId(), receipt.channel(), receipt.status(), receipt.amount(),
                receipt.sourceBank(), receipt.targetBank(), receipt.settlementId());
        LOG.info("central bank settlement accounts: {}", config.list("demo.balanceBanks").stream()
                .map(code -> code + "=" + context.settlementAccountBook().balance(BankId.of(code)))
                .collect(java.util.stream.Collectors.joining(", ")));

        String batchId = config.require("demo.batchId");
        List<ClearingInstruction> instructions = instructions(config);
        ClearingResult result = context.clearingEngine().clearMultilateral(batchId, instructions);
        LOG.info("multilateral clearing completed: batchId={}, grossAmount={}, instructions={}, "
                        + "settlementTransfers={}, savedTransfers={}",
                result.batchId(), result.grossAmount(), result.instructionCount(),
                result.settlementTransferCount(), result.savedTransfers());
        result.settlementInstructions().forEach(instruction -> LOG.info(
                "settlement instruction generated: batchId={}, debtorBank={}, creditorBank={}, "
                        + "amount={}", result.batchId(), instruction.debtorBank(),
                instruction.creditorBank(), instruction.amount()));

        new ClearingRepository(database).saveBatch(result, instructions);
        LOG.info("clearing batch persisted: batchId={}, instructions={}, netPositions={}, "
                        + "settlementInstructions={}",
                result.batchId(), instructions.size(), result.netPositions().size(),
                result.settlementTransferCount());
    }

    private static Map<String, AccountId> openAccounts(SimulationContext context,
                                                       ClearingConfig config) {
        Map<String, AccountId> accounts = new LinkedHashMap<>();
        for (String name : config.list("demo.accounts")) {
            String prefix = "demo.account." + name + ".";
            AccountId accountId = AccountId.of(config.require(prefix + "id"));
            context.openCustomerAccount(accountId.value(),
                    BankId.of(config.require(prefix + "bank")),
                    BranchId.of(config.require(prefix + "branch")),
                    config.money(prefix + "openingBalance"));
            accounts.put(name, accountId);
        }
        return accounts;
    }

    private static List<ClearingInstruction> instructions(ClearingConfig config) {
        List<ClearingInstruction> instructions = new ArrayList<>();
        String referencePrefix = config.require("demo.referencePrefix");
        for (String id : config.list("demo.instructions")) {
            String prefix = "demo.instruction." + id + ".";
            instructions.add(new ClearingInstruction(id,
                    BankId.of(config.require(prefix + "debtor")),
                    BankId.of(config.require(prefix + "creditor")),
                    config.money(prefix + "amount"),
                    referencePrefix + id,
                    LocalDate.now()));
        }
        return instructions;
    }

    private static AccountId account(Map<String, AccountId> accounts, String name) {
        AccountId accountId = accounts.get(name);
        if (accountId == null) {
            throw new ConfigurationException(
                    "demo account '" + name + "' is referenced but not listed in demo.accounts");
        }
        return accountId;
    }
}