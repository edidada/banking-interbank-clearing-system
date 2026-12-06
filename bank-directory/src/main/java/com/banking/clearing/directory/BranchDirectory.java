package com.banking.clearing.directory;

import com.banking.clearing.common.error.DuplicateTransactionException;
import com.banking.clearing.common.error.NotFoundException;
import com.banking.clearing.common.id.BankId;
import com.banking.clearing.common.id.BranchId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 分支机构目录。 */
public final class BranchDirectory {

    private final Map<BranchId, Branch> branches = new LinkedHashMap<>();

    public static BranchDirectory withDefaultBranches() {
        BranchDirectory directory = new BranchDirectory();
        directory.register(new Branch(
                BranchId.of("ICBC-BJ-001"), BankId.of("ICBC"), "工商银行北京分行",
                new CnapsCode("102100000001"), new SwiftBic("ICBKCNBJ")));
        directory.register(new Branch(
                BranchId.of("ICBC-SH-001"), BankId.of("ICBC"), "工商银行上海分行",
                new CnapsCode("102200000001"), new SwiftBic("ICBKCNBJ")));
        directory.register(new Branch(
                BranchId.of("CCB-BJ-001"), BankId.of("CCB"), "建设银行北京分行",
                new CnapsCode("105100000001"), new SwiftBic("PCBCCNBJ")));
        directory.register(new Branch(
                BranchId.of("CCB-SH-001"), BankId.of("CCB"), "建设银行上海分行",
                new CnapsCode("105200000001"), new SwiftBic("PCBCCNBJ")));
        directory.register(new Branch(
                BranchId.of("BOC-BJ-001"), BankId.of("BOC"), "中国银行北京分行",
                new CnapsCode("104100000001"), new SwiftBic("BKCHCNBJ")));
        directory.register(new Branch(
                BranchId.of("ABC-BJ-001"), BankId.of("ABC"), "农业银行北京分行",
                new CnapsCode("103100000001"), new SwiftBic("ABOCCNBJ")));
        return directory;
    }

    public synchronized void register(Branch branch) {
        if (branches.containsKey(branch.id())) {
            throw new DuplicateTransactionException("branch already registered: " + branch.id());
        }
        branches.put(branch.id(), branch);
    }

    public Optional<Branch> find(BranchId id) {
        return Optional.ofNullable(branches.get(id));
    }

    public Optional<Branch> findByCnaps(String cnaps) {
        return branches.values().stream()
                .filter(branch -> branch.cnaps().value().equals(cnaps))
                .findFirst();
    }

    public Branch require(BranchId id) {
        return find(id).orElseThrow(() -> new NotFoundException("branch not found: " + id));
    }

    public List<Branch> byBank(BankId bank) {
        return branches.values().stream().filter(branch -> branch.bank().equals(bank)).toList();
    }
}
