package com.jc.oa.common.permission;

/**
 * 会话账号 → 供应商档案编号的解析口 (supplier self 白名单的 sid 来源)。
 * 接口落在 common.permission、实现在供应商域 (向内依赖), 收窄链与角色视图只见接口 ——
 * 与 {@link RoleViewSource} 同一套「common 定接口、域包给实现」的套路。
 */
public interface SupplierScopeSource {

    /**
     * 会话账号关联的供应商档案编号 ("S-00xx" 形); 非供应商身份返回 null。
     * 解析两级 (实现侧口径): sup_contact.user_id 反查 (BR-SUP-19 权威链) →
     * 门户/演示账号编号约定 s00xx (user_type=1 守卫)。
     */
    String sidCodeOf(Long userId);
}
