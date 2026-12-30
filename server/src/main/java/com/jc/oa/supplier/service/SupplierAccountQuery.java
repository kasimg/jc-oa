package com.jc.oa.supplier.service;

import com.jc.oa.common.supplier.SupplierAccountSource;
import com.jc.oa.supplier.mapper.SupplierAccountRefMapper;
import com.jc.oa.supplier.mapping.SupplierMapping;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 供应商账号归属单源实现: 门户账号 (s00xx) ∪ 联系人 user_id 绑定。
 * 通知受众与系统账号「所属供应商」列共用, 避免两处各算一套归属。
 */
@Component
@RequiredArgsConstructor
public class SupplierAccountQuery implements SupplierAccountSource {

    private final SupplierAccountRefMapper mapper;

    @Override
    @Transactional(readOnly = true)
    public List<Long> accountUserIds(long supplierId) {
        return mapper.accountIdsBySupplier(SupplierMapping.account(supplierId), supplierId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SupplierRef> supplierRefs() {
        Map<Long, String> supplierNames = new LinkedHashMap<>();
        for (SupplierAccountRefMapper.SupplierNameRef row : mapper.suppliers()) {
            supplierNames.put(row.sid(), row.sname());
        }
        Map<Long, Long> supplierByUser = new LinkedHashMap<>();
        for (SupplierAccountRefMapper.ContactRef row : mapper.contacts()) {
            supplierByUser.putIfAbsent(row.uid(), row.sid());
        }
        for (SupplierAccountRefMapper.PortalAccountRef row : mapper.portalAccounts()) {
            Long supplierId = SupplierMapping.parseAccount(row.uname());
            if (supplierId != null) {
                supplierByUser.putIfAbsent(row.uid(), supplierId);
            }
        }
        List<SupplierRef> out = new ArrayList<>();
        for (Map.Entry<Long, Long> entry : supplierByUser.entrySet()) {
            String name = supplierNames.get(entry.getValue());
            if (name != null) {
                out.add(new SupplierRef(entry.getKey(), entry.getValue(),
                        SupplierMapping.code(entry.getValue()), name));
            }
        }
        return out;
    }
}
