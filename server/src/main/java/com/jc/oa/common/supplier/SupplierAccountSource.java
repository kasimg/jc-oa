package com.jc.oa.common.supplier;

import java.util.List;

/**
 * 供应商账号归属单源: 门户账号 (s00xx) ∪ {@code sup_contact.user_id} 绑定。
 *
 * <p>为什么是接口: {@code system} 域要在账号列表展示所属供应商, 但不能反向依赖
 * {@code supplier} 域 (域间无环); 实现落在 supplier 域, 消费方只拿接口。</p>
 */
public interface SupplierAccountSource {

    /** 账号归属行 (userId → 供应商; code = S-00xx, 与前端供应商编号同形) */
    record SupplierRef(long userId, long id, String code, String name) {
    }

    /** 该供应商当前可收通知的启用账号 (s00xx ∪ 联系人绑定, 去重保序) */
    List<Long> accountUserIds(long supplierId);

    /** 全部供应商标识账号的归属行 (内部账号不在结果里) */
    List<SupplierRef> supplierRefs();
}
