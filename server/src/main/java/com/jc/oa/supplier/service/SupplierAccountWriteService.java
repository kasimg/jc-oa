package com.jc.oa.supplier.service;

import static com.jc.oa.common.base.OaTexts.trim;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.supplier.dto.SupplierProfileRequest;
import com.jc.oa.supplier.entity.SupBankAccountEntity;
import com.jc.oa.supplier.factory.SupplierFactory;
import com.jc.oa.supplier.mapper.SupBankAccountMapper;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 供应商收款账户一对多对账写服务 (校验规则外置 {@link SupplierAccountValidator}).
 */
@Service
@Transactional
@RequiredArgsConstructor
public class SupplierAccountWriteService {

    private final SupBankAccountMapper accountMapper;
    private final SupplierFactory factory;
    private final SupplierBankAccountGuard bankGuard;

    /** 一对多对账重写: id 优先、无 id 按账号对位保留稳定主键; 先删后清默认再写 */
    public void rewrite(long supplierId, List<SupplierProfileRequest.Account> accounts) {
        List<SupplierProfileRequest.Account> rows = normalizeDefaults(accounts);
        bankGuard.assertMaintainable(supplierId, rows);
        List<SupBankAccountEntity> existing = loadExisting(supplierId);
        Set<Long> matchedIds = new HashSet<>();
        List<SupBankAccountEntity> targets = matchTargets(rows, existing, matchedIds);
        deleteUnmatched(existing, matchedIds);
        clearDefaults(supplierId, matchedIds);
        persistTargets(supplierId, rows, targets);
    }

    private List<SupBankAccountEntity> loadExisting(long supplierId) {
        return accountMapper.selectList(Wrappers.<SupBankAccountEntity>lambdaQuery()
                .eq(SupBankAccountEntity::getSupplierId, supplierId)
                .orderByAsc(SupBankAccountEntity::getId));
    }

    private static List<SupBankAccountEntity> matchTargets(List<SupplierProfileRequest.Account> rows,
            List<SupBankAccountEntity> existing, Set<Long> matchedIds) {
        Map<Long, SupBankAccountEntity> byId = new LinkedHashMap<>();
        for (SupBankAccountEntity e : existing) {
            byId.put(e.getId(), e);
        }
        List<SupBankAccountEntity> targets = new ArrayList<>(rows.size());
        for (SupplierProfileRequest.Account a : rows) {
            SupBankAccountEntity hit = (a.id() != null && byId.containsKey(a.id())
                    && matchedIds.add(a.id())) ? byId.get(a.id()) : null;
            targets.add(hit);
        }
        for (int i = 0; i < rows.size(); i++) {
            if (targets.get(i) == null) {
                targets.set(i, findUnmatchedByAcct(existing, matchedIds, rows.get(i).acct()));
            }
        }
        return targets;
    }

    private static SupBankAccountEntity findUnmatchedByAcct(List<SupBankAccountEntity> existing,
            Set<Long> matchedIds, String rawAcct) {
        String acct = trim(rawAcct);
        for (SupBankAccountEntity e : existing) {
            if (!matchedIds.contains(e.getId()) && trim(e.getAccountNoEnc()).equals(acct)) {
                matchedIds.add(e.getId());
                return e;
            }
        }
        return null;
    }

    private void deleteUnmatched(List<SupBankAccountEntity> existing, Set<Long> matchedIds) {
        for (SupBankAccountEntity e : existing) {
            if (!matchedIds.contains(e.getId())) {
                accountMapper.deleteById(e.getId());
            }
        }
    }

    private void clearDefaults(long supplierId, Set<Long> matchedIds) {
        if (!matchedIds.isEmpty()) {
            accountMapper.update(null, new LambdaUpdateWrapper<SupBankAccountEntity>()
                    .eq(SupBankAccountEntity::getSupplierId, supplierId)
                    .set(SupBankAccountEntity::getIsDefault, Boolean.FALSE));
        }
    }

    private void persistTargets(long supplierId, List<SupplierProfileRequest.Account> rows,
            List<SupBankAccountEntity> targets) {
        for (int i = 0; i < rows.size(); i++) {
            SupBankAccountEntity target = targets.get(i);
            SupBankAccountEntity saved = factory.bankAccount(supplierId, target, rows.get(i));
            SupplierUniqueGuard.guard(() -> {
                if (target == null) {
                    accountMapper.insert(saved);
                } else {
                    accountMapper.updateById(saved);
                }
            });
        }
    }

    private static List<SupplierProfileRequest.Account> normalizeDefaults(
            List<SupplierProfileRequest.Account> rows) {
        if (rows.size() == 1 && rows.get(0).def() == null) {
            SupplierProfileRequest.Account a = rows.get(0);
            return List.of(new SupplierProfileRequest.Account(a.id(), a.bank(), a.bankNo(),
                    a.acct(), a.holder(), Boolean.TRUE, a.remark()));
        }
        return rows;
    }
}
