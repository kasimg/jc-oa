package com.jc.oa.supplier.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.supplier.SupplierErrorCode;
import com.jc.oa.supplier.dto.SupplierProfileRequest;
import com.jc.oa.supplier.entity.SupBankAccountEntity;
import com.jc.oa.supplier.mapper.SupBankAccountMapper;
import com.jc.oa.supplier.mapper.SupplierDeleteRefMapper;
import com.jc.oa.supplier.mapper.SupplierDeleteRefMapper.OpenBillAccountRef;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 供应商收款账户资金防线 (一对多 sup_bank_account):
 * 未付清在用结算单绑定的账户核心身份 (收款银行/银行行号/账号/开户名) 不可删除或篡改;
 * 新增其他账户、切换默认标记、修改备注照常维护。
 * 历史快照 (account_id=0/悬空或含掩码) 兜底按账号匹配。
 */
@Component
@RequiredArgsConstructor
public class SupplierBankAccountGuard {

    private final SupBankAccountMapper accountMapper;
    private final SupplierDeleteRefMapper deleteRefMapper;

    /** 校验提交列表保留了所有被未付清在用结算单绑定的账户核心四项 */
    public void assertMaintainable(long supplierId, List<SupplierProfileRequest.Account> accounts) {
        if (accounts == null) {
            return;
        }
        List<OpenBillAccountRef> open = deleteRefMapper.openBillAccounts(supplierId);
        if (open.isEmpty()) {
            return;
        }
        List<SupBankAccountEntity> existing = accountMapper.selectList(
                Wrappers.<SupBankAccountEntity>lambdaQuery()
                        .eq(SupBankAccountEntity::getSupplierId, supplierId)
                        .orderByAsc(SupBankAccountEntity::getId));
        Set<String> hits = new LinkedHashSet<>();
        for (OpenBillAccountRef bill : open) {
            SupBankAccountEntity bound = resolveExisting(bill, existing);
            boolean kept = bound != null
                    ? keptByEntity(accounts, bound)
                    : containsBankAcct(accounts, bill.bankSnapshot(), bill.accountSnapshot());
            if (!kept) {
                hits.add(bill.code());
            }
        }
        if (!hits.isEmpty()) {
            throw SupplierErrorCode.BANK_ACCOUNT_BOUND.of(String.join("、", hits));
        }
    }

    /** 供读侧装载各账户绑定的未付清在用结算单号 (accountId -> [billCode]) */
    static Map<Long, List<String>> boundBillsByAccount(
            List<SupBankAccountEntity> existing, List<OpenBillAccountRef> openBills) {
        Map<Long, List<String>> out = new LinkedHashMap<>();
        if (existing == null || existing.isEmpty() || openBills == null || openBills.isEmpty()) {
            return out;
        }
        for (OpenBillAccountRef bill : openBills) {
            SupBankAccountEntity bound = resolveExisting(bill, existing);
            if (bound != null && bound.getId() != null) {
                out.computeIfAbsent(bound.getId(), k -> new ArrayList<>()).add(bill.code());
            }
        }
        return out;
    }

    /** 按 account_id 优先，再按快照账号 (兼容掩码) 反查在库生效账户行 */
    private static SupBankAccountEntity resolveExisting(OpenBillAccountRef bill,
            List<SupBankAccountEntity> existing) {
        if (bill.accountId() != null && bill.accountId() != 0L) {
            for (SupBankAccountEntity row : existing) {
                if (bill.accountId().equals(row.getId())) {
                    return row;
                }
            }
        }
        String snapshot = bill.accountSnapshot();
        for (SupBankAccountEntity row : existing) {
            if (sameAcct(snapshot, row.getAccountNoEnc())) {
                return row;
            }
        }
        return null;
    }

    /**
     * 提交列表是否完整保留了绑定账户的核心四项:
     * - 若提交项显式携带该账户 id，则该项核心四项必须与库一致；
     * - 否则要求存在至少一条未绑定其他 id 的提交项与库核心四项完全一致。
     */
    private static boolean keptByEntity(List<SupplierProfileRequest.Account> rows,
            SupBankAccountEntity bound) {
        boolean sawId = false;
        for (SupplierProfileRequest.Account row : rows) {
            if (row.id() != null && row.id().equals(bound.getId())) {
                sawId = true;
                if (sameCore(bound, row)) {
                    return true;
                }
            }
        }
        if (sawId) {
            return false;
        }
        for (SupplierProfileRequest.Account row : rows) {
            if (sameCore(bound, row)) {
                return true;
            }
        }
        return false;
    }

    private static boolean sameCore(SupBankAccountEntity bound, SupplierProfileRequest.Account row) {
        return same(bound.getBankName(), row.bank())
                && same(bound.getBranchNo(), row.bankNo())
                && sameAcct(bound.getAccountNoEnc(), row.acct())
                && same(bound.getAccountName(), row.holder());
    }

    /** 历史身份无法还原时的兜底: 仍须同时匹配快照开户行与账号, 不得仅凭账号放行 */
    private static boolean containsBankAcct(List<SupplierProfileRequest.Account> rows,
            String bankSnapshot, String acctSnapshot) {
        if (!OaTexts.hasText(OaTexts.trim(OaTexts.text(acctSnapshot)))) {
            return false;
        }
        boolean hasBank = OaTexts.hasText(OaTexts.trim(OaTexts.text(bankSnapshot)));
        for (SupplierProfileRequest.Account row : rows) {
            if (!sameAcct(acctSnapshot, row.acct())) {
                continue;
            }
            if (!hasBank || same(bankSnapshot, row.bank())) {
                return true;
            }
        }
        return false;
    }

    private static boolean same(String left, String right) {
        return OaTexts.trim(OaTexts.text(left)).equals(OaTexts.trim(OaTexts.text(right)));
    }

    /** 账号比对: 精确相等, 或一方为历史脱敏串时按可见首尾匹配 */
    public static boolean sameAcct(String left, String right) {
        String a = OaTexts.trim(OaTexts.text(left));
        String b = OaTexts.trim(OaTexts.text(right));
        if (a.equals(b)) {
            return true;
        }
        if (!OaTexts.hasText(a) || !OaTexts.hasText(b)) {
            return false;
        }
        if (a.contains("*") && b.contains("*")) {
            String na = a.replaceAll("\\*+", "*");
            String nb = b.replaceAll("\\*+", "*");
            return na.equals(nb) || compatibleMasks(na, nb);
        }
        if (a.contains("*")) {
            return matchesMask(a, b);
        }
        if (b.contains("*")) {
            return matchesMask(b, a);
        }
        return false;
    }

    /** 两侧都是脱敏串时: 可见段足够长才按通配互相匹配 */
    private static boolean compatibleMasks(String a, String b) {
        long visibleA = a.chars().filter(c -> c != '*').count();
        long visibleB = b.chars().filter(c -> c != '*').count();
        if (visibleA < 4 || visibleB < 4) {
            return false;
        }
        return matchesMask(a, b) || matchesMask(b, a);
    }

    private static boolean matchesMask(String mask, String plain) {
        StringBuilder regex = new StringBuilder("^");
        int i = 0;
        while (i < mask.length()) {
            char c = mask.charAt(i);
            if (c == '*') {
                while (i < mask.length() && mask.charAt(i) == '*') {
                    i++;
                }
                regex.append(".*");
            } else {
                regex.append(Pattern.quote(String.valueOf(c)));
                i++;
            }
        }
        return plain.matches(regex.append('$').toString());
    }
}
