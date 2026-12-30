package com.jc.oa.supplier.service;

import com.jc.oa.common.supplier.SupplierAccountSource;
import com.jc.oa.msg.notify.AudienceSource;
import com.jc.oa.msg.notify.NotifyConstants;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * SUPPLIER 受众: 账单所属供应商的门户账号 (s00xx ∪ 联系人绑定)。
 * 收件人口径与系统账号「所属供应商」列同一实现, 不再只认 s00xx。
 */
@Component
@RequiredArgsConstructor
public class SupplierAudienceSource implements AudienceSource {

    private final SupplierAccountSource supplierAccounts;

    @Override
    public String code() {
        return NotifyConstants.AUDIENCE_SUPPLIER;
    }

    @Override
    public List<Long> resolve(String param, Map<String, Object> scope) {
        Object supplierId = scope.get(NotifyConstants.SCOPE_SUPPLIER_ID);
        if (supplierId instanceof Long id) {
            return supplierAccounts.accountUserIds(id);
        }
        return List.of();
    }
}
