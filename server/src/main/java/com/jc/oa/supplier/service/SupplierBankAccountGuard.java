package com.jc.oa.supplier.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.supplier.SupplierConstants;
import com.jc.oa.supplier.SupplierErrorCode;
import com.jc.oa.supplier.dto.SupplierProfileRequest;
import com.jc.oa.supplier.entity.SupBankAccountEntity;
import com.jc.oa.supplier.entity.SupExtDataEntity;
import com.jc.oa.supplier.mapper.SupBankAccountMapper;
import com.jc.oa.supplier.mapper.SupExtDataMapper;
import com.jc.oa.supplier.mapper.SupplierDeleteRefMapper;
import com.jc.oa.supplier.mapper.SupplierDeleteRefMapper.OpenBillAccountRef;
import com.jc.oa.supplier.mapping.SupplierMapping;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 供应商收款账户资金防线: 未付清在用结算单绑定的账户核心身份 (开户行/联行号/账号/户名)
 * 不可删除或篡改; 新增其他账户或切换默认标记照常维护; 重写时保持绑定主账户记录不被移位覆盖.
 */
@Component
@RequiredArgsConstructor
public class SupplierBankAccountGuard {

    private final SupBankAccountMapper accountMapper;
    private final SupExtDataMapper extDataMapper;
    private final SupplierDeleteRefMapper deleteRefMapper;

    /** 返回规整后的账户列表 (绑定主账户置首, 保证 sup_bank_account 行不被其它账户覆盖) */
    public List<SupplierProfileRequest.Account> assertMaintainable(long supplierId,
            List<SupplierProfileRequest.Account> accounts) {
        if (accounts == null) {
            return List.of();
        }
        List<OpenBillAccountRef> open = deleteRefMapper.openBillAccounts(supplierId);
        if (open.isEmpty()) {
            return accounts;
        }
        SupBankAccountEntity existing = mainAccount(supplierId);
        Set<String> hits = new LinkedHashSet<>();
        boolean pinMain = scanBills(open, accounts, existing, oldExtras(supplierId), hits);
        if (!hits.isEmpty()) {
            throw SupplierErrorCode.BANK_ACCOUNT_BOUND.of(String.join("、", hits));
        }
        if (pinMain && existing != null) {
            return pinCoreFirst(accounts, existing);
        }
        return accounts;
    }

    private static boolean scanBills(List<OpenBillAccountRef> open,
            List<SupplierProfileRequest.Account> accounts, SupBankAccountEntity existing,
            List<Map<String, Object>> extras, Set<String> hits) {
        boolean pinMain = false;
        for (OpenBillAccountRef bill : open) {
            Identity bound = identityOf(bill, existing, extras);
            boolean kept = bound != null ? containsCore(accounts, bound)
                    : containsBankAcct(accounts, bill.bankSnapshot(), bill.accountSnapshot());
            if (!kept) {
                hits.add(bill.code());
                continue;
            }
            pinMain = pinsExisting(bill, bound, existing) || pinMain;
        }
        return pinMain;
    }

    /** 未付清单绑定账户的旧核心身份: 主账户 id 直取, 否则按快照账号匹配备用账户/主账户 */
    private static Identity identityOf(OpenBillAccountRef bill, SupBankAccountEntity existing,
            List<Map<String, Object>> extras) {
        if (existing != null && bill.accountId() != null && bill.accountId() != 0L
                && bill.accountId().equals(existing.getId())) {
            return Identity.of(existing);
        }
        String snapshot = bill.accountSnapshot();
        for (Map<String, Object> old : extras) {
            String acct = OaTexts.text(old.get(SupplierConstants.ACCT));
            if (sameAcct(snapshot, acct)) {
                return new Identity(OaTexts.text(old.get(SupplierConstants.BANK)),
                        OaTexts.text(old.get(SupplierConstants.BANK_NO)), acct,
                        OaTexts.text(old.get(SupplierConstants.HOLDER)));
            }
        }
        if (existing != null && sameAcct(snapshot, existing.getAccountNoEnc())) {
            return Identity.of(existing);
        }
        return null;
    }

    private record Identity(String bank, String branchNo, String acct, String holder) {
        static Identity of(SupBankAccountEntity row) {
            return new Identity(row.getBankName(), row.getBranchNo(), row.getAccountNoEnc(),
                    row.getAccountName());
        }

        boolean sameAs(SupplierProfileRequest.Account row) {
            return same(bank, row.bank()) && same(branchNo, row.bankNo())
                    && sameAcct(acct, row.acct()) && same(holder, row.holder());
        }
    }

    private static boolean containsCore(List<SupplierProfileRequest.Account> rows, Identity bound) {
        for (SupplierProfileRequest.Account row : rows) {
            if (bound.sameAs(row)) {
                return true;
            }
        }
        return false;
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

    private static boolean pinsExisting(OpenBillAccountRef bill, Identity bound,
            SupBankAccountEntity existing) {
        if (existing == null || bound == null) {
            return false;
        }
        return (bill.accountId() != null && bill.accountId().equals(existing.getId()))
                || bound.sameAs(accountOf(existing));
    }

    private static SupplierProfileRequest.Account accountOf(SupBankAccountEntity existing) {
        return new SupplierProfileRequest.Account(existing.getBankName(), existing.getBranchNo(),
                existing.getAccountNoEnc(), existing.getAccountName(), existing.getIsDefault());
    }

    private SupBankAccountEntity mainAccount(long supplierId) {
        return accountMapper.selectOne(Wrappers.<SupBankAccountEntity>lambdaQuery()
                .eq(SupBankAccountEntity::getSupplierId, supplierId)
                .orderByAsc(SupBankAccountEntity::getId).last(OaConstants.SQL_LIMIT_ONE));
    }

    private static List<SupplierProfileRequest.Account> pinCoreFirst(
            List<SupplierProfileRequest.Account> rows, SupBankAccountEntity existing) {
        Identity bound = Identity.of(existing);
        SupplierProfileRequest.Account hit = null;
        for (SupplierProfileRequest.Account row : rows) {
            if (bound.sameAs(row)) {
                hit = row;
                break;
            }
        }
        if (hit == null) {
            return rows;
        }
        List<SupplierProfileRequest.Account> out = new ArrayList<>();
        out.add(hit);
        for (SupplierProfileRequest.Account row : rows) {
            if (row != hit) {
                out.add(row);
            }
        }
        return out;
    }

    private static boolean same(String left, String right) {
        return OaTexts.trim(OaTexts.text(left)).equals(OaTexts.trim(OaTexts.text(right)));
    }

    /** 账号比对: 精确相等, 或一方为历史脱敏串时按可见首尾匹配 (掩码位本身无法核验) */
    private static boolean sameAcct(String left, String right) {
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

    /** 两侧都是脱敏串时: 可见段足够长才按通配互相匹配 (兼容旧脱敏掩码边界, 防过短掩码误判) */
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
        String pattern = regex.append('$').toString();
        return plain.matches(pattern);
    }

    private List<Map<String, Object>> oldExtras(long supplierId) {
        SupExtDataEntity carrier = extDataMapper.selectOne(Wrappers.<SupExtDataEntity>lambdaQuery()
                .eq(SupExtDataEntity::getBizObject, SupplierConstants.EXT_BIZ)
                .eq(SupExtDataEntity::getBizId, supplierId)
                .orderByAsc(SupExtDataEntity::getId).last(OaConstants.SQL_LIMIT_ONE));
        List<Map<String, Object>> out = new ArrayList<>();
        if (carrier == null) {
            return out;
        }
        Object raw = SupplierMapping.parseMap(carrier.getData()).get(SupplierConstants.EXTRA_ACCOUNTS);
        if (raw instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> map) {
                    out.add(castMap(map));
                }
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Map<?, ?> map) {
        return (Map<String, Object>) map;
    }
}
