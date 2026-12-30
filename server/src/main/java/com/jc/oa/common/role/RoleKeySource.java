package com.jc.oa.common.role;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import java.util.Map;

/**
 * 全量账号角色映射单源: userId → 角色码 / 角色显示名 (BR-SYS-8 单级并集解析)。
 *
 * <p>为什么是接口: 角色解析走 {@code SysadminRoleQuery}, 而消费域 (approval) 不能反向依赖
 * system 域 (域间无环 + 19d 注入面闸); 实现落在 system 域, 消费方只拿接口 ——
 * 供应商归属 {@code com.jc.oa.common.supplier.SupplierAccountSource} 同款套路。
 * 出参是具名快照 record (架构闸: service 层禁 Map 出参), 取值走 keyOf/nameOf 门面。</p>
 */
public interface RoleKeySource {

    /** 全量账号角色快照 (单级并集解析; 无角色折空串, 与 directory 行口径一致) */
    RoleKeysSnapshot snapshot();

    /** 角色快照行 (两映射一次性装配; 查缺折空串) */
    record RoleKeysSnapshot(Map<Long, String> keyByUser, Map<Long, String> nameByUser) {

        /** userId → 角色码; 无角色折空串 */
        public String keyOf(Long userId) {
            return userId == null ? EMPTY : keyByUser.getOrDefault(userId, EMPTY);
        }

        /** userId → 角色显示名; 无角色折空串 */
        public String nameOf(Long userId) {
            return userId == null ? EMPTY : nameByUser.getOrDefault(userId, EMPTY);
        }
    }
}
