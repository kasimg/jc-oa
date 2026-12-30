package com.jc.oa.supplier.service.support;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.supplier.SupplierConstants;
import com.jc.oa.supplier.dto.SupplierProfileRequest;
import com.jc.oa.supplier.mapping.SupplierMapping;
import com.jc.oa.supplier.service.SupplierField;
import java.util.List;
import java.util.Map;
import org.springframework.util.CollectionUtils;

/**
 * 收款账户 diff (与 {@link SupplierContactDiffSupport} 同族的 service/support 纯静态拆分件):
 * 首条账户四子字段对比 (bank/bankNo/acct/holder, label 照 mock 「收款账户 · x」);
 * 无账户 from "—", 账户行 from/to 均经 dashIfBlank。
 */
public final class SupplierAccountDiffSupport {

    /** 收款账户子字段 (取首条账户对比; label 照 mock 「收款账户 · x」) */
    private static final List<String[]> ACCOUNT_KEYS = List.of(
            new String[] {SupplierConstants.BANK, SupplierConstants.LABEL_BANK},
            new String[] {SupplierConstants.BANK_NO, SupplierConstants.LABEL_BANK_NO},
            new String[] {SupplierConstants.ACCT, SupplierConstants.LABEL_ACCT},
            new String[] {SupplierConstants.HOLDER, SupplierConstants.LABEL_HOLDER});

    private SupplierAccountDiffSupport() {
    }

    /** 收款账户: 首条账户四子字段对比 (mock 文案「收款账户 · x」; 无账户 from "—") */
    public static void accounts(SupplierProfileRequest p, Map<String, Object> current,
            List<SupplierField> out) {
        Map<?, ?> oldFirst = current.get(SupplierConstants.ACCOUNTS) instanceof List<?> list && !list.isEmpty()
                && list.get(0) instanceof Map<?, ?> m ? m : Map.of();
        SupplierProfileRequest.Account first = CollectionUtils.isEmpty(p.accounts()) ? null : p.accounts().get(0);
        for (String[] key : ACCOUNT_KEYS) {
            String from = SupplierMapping.dashIfBlank(OaTexts.textOrNull(oldFirst.get(key[0])));
            String to = first == null ? OaConstants.DASH
                    : SupplierMapping.dashIfBlank(pValue(first, key[0]));
            if (!from.equals(to)) {
                out.add(new SupplierField(String.format(SupplierConstants.ACCOUNT_FIELD_TPL, key[0]), key[1], from, to));
            }
        }
    }

    private static String pValue(SupplierProfileRequest.Account a, String key) {
        return switch (key) {
            case SupplierConstants.BANK -> a.bank();
            case SupplierConstants.BANK_NO -> a.bankNo();
            case SupplierConstants.ACCT -> a.acct();
            case SupplierConstants.HOLDER -> a.holder();
            default -> null;
        };
    }
}
