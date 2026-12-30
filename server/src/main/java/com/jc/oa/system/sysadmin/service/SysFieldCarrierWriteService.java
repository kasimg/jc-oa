package com.jc.oa.system.sysadmin.service;

import com.jc.oa.system.sysadmin.SysadminConstants;
import com.jc.oa.system.sysadmin.SysadminErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * sys_field_data 载体写窄门面 (2026-11-06 数据域清欠期②簇D 拍板): 消费域跨域写系统公共值表的
 * 唯一出口, 现有消费域 fin (银行导入批次行数) / ar (客户结算单附件) / settle (结算明细 stage)
 * 三家 —— 各域不再自备 sys_field_data 写 mapper 直拿 SysFieldDataRowMapper / SysFieldDataEntity。
 * 拒 {@code sysadmin.} 前缀 (角色点集/字段 ACL 等权限权威数据只走本域 {@link SysadminStore});
 * upsert 语义 = 按 (biz_object, biz_id) 查一行, 没有就插 (插前先物理清逻辑删占位行, F9)、
 * 有就 update (只更新 data, updated_at/updated_by 由自动填充刷新) —— 复用 SysadminStore.upsertJson
 * 同款步骤, 不复制第二份。
 */
@Service
@RequiredArgsConstructor
public class SysFieldCarrierWriteService {

    private final SysadminStore store;

    /** 载体 upsert (默认传播 = 与调用方同事务); json 为原文直存, 序列化由调用方负责。
     *  sysadmin. 前缀拒收走 require 单行式 (合法 bizObject 原样过闸, null 即抛 SYS-0121;
     *  校验不积块, 红线 I 24), 正常业务流不可达 —— 只有消费域误传权威命名空间才触发。 */
    @Transactional
    public void upsert(String bizObject, long bizId, String json) {
        requireCarrierObject(bizObject);
        store.upsertJson(bizObject, bizId, json);
    }

    /** 载体物理删 (随消费域实体一起清理, 不留孤儿载体行) */
    @Transactional
    public void delete(String bizObject, long bizId) {
        requireCarrierObject(bizObject);
        store.deleteCarrier(bizObject, bizId);
    }

    private static void requireCarrierObject(String bizObject) {
        SysadminErrorCode.CARRIER_OBJ_LOCKED.require(bizObject != null
                && !bizObject.startsWith(SysadminConstants.STORE_PREFIX) ? bizObject : null);
    }
}
