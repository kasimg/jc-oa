package com.jc.oa.supplier.service;

import static com.jc.oa.common.base.OaTexts.hasText;
import static com.jc.oa.common.base.OaTexts.trim;

import com.jc.oa.supplier.SupplierConstants;
import com.jc.oa.supplier.SupplierErrorCode;
import com.jc.oa.supplier.dto.SupplierProfileRequest;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * 供应商收款账户一对多校验器 (红线 I 节 24: 校验规则外置 *Validator 组件).
 */
@Component
public class SupplierAccountValidator {

    /** 校验 1~20 条、必填、同供应商不重号、唯一默认账户 */
    public void validate(List<SupplierProfileRequest.Account> accounts) {
        if (accounts == null) {
            return;
        }
        checkCount(accounts.size());
        Set<String> seenAccts = new HashSet<>();
        int defaults = 0;
        for (SupplierProfileRequest.Account a : accounts) {
            defaults += validateOne(a, seenAccts);
        }
        checkDefaults(accounts, defaults);
    }

    private static void checkCount(int size) {
        if (size == 0) {
            throw SupplierErrorCode.ACCOUNT_MIN_ONE.of();
        }
        if (size > SupplierConstants.ACCOUNT_MAX_COUNT) {
            throw SupplierErrorCode.ACCOUNT_MAX_LIMIT.of(SupplierConstants.ACCOUNT_MAX_COUNT);
        }
    }

    private static void checkDefaults(List<SupplierProfileRequest.Account> accounts, int defaults) {
        boolean singleLegacy = defaults == 0 && accounts.size() == 1 && accounts.get(0).def() == null;
        if (defaults != 1 && !singleLegacy) {
            throw SupplierErrorCode.ACCOUNT_DEFAULT_INVALID.of();
        }
    }

    private static int validateOne(SupplierProfileRequest.Account a, Set<String> seenAccts) {
        if (!hasText(a.bank()) || !hasText(a.acct())) {
            throw SupplierErrorCode.CONTACT_RULE.of();
        }
        String normAcct = trim(a.acct()).replaceAll(SupplierConstants.RE_ANY_SPACE, "");
        if (!seenAccts.add(normAcct)) {
            throw SupplierErrorCode.ACCOUNT_DUP_NO.of(trim(a.acct()));
        }
        return Boolean.TRUE.equals(a.def()) ? 1 : 0;
    }
}
