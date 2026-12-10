package com.banking.clearing.directory;

import com.banking.clearing.common.config.ClearingConfig;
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

    /** 从 classpath 默认配置装配。 */
    public static BranchDirectory withDefaultBranches() {
        return from(ClearingConfig.load());
    }

    /** 按配置中的 {@code branch.codes} 与 {@code branch.<id>.*} 装配。 */
    public static BranchDirectory from(ClearingConfig config) {
        BranchDirectory directory = new BranchDirectory();
        for (String id : config.list("branch.codes")) {
            String prefix = "branch." + id + ".";
            directory.register(new Branch(
                    BranchId.of(id),
                    BankId.of(config.require(prefix + "bank")),
                    config.require(prefix + "name"),
                    new CnapsCode(config.require(prefix + "cnaps")),
                    new SwiftBic(config.require(prefix + "bic"))));
        }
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
