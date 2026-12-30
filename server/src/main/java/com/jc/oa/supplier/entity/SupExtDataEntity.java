package com.jc.oa.supplier.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import lombok.Getter;
import lombok.Setter;

/**
 * 供应商域扩展载体 (借用 V7 sys_field_data, BR-FIELD-1「新增字段零 DDL」; sysadmin 同款做法)。
 * biz_object='supplier', 一供应商一行, data JSON 承载 migration 缺列的形状:
 * extraAccounts (accounts[] 第 2 条起, uk_sup_bank_account 单条约束的溢出位)。
 * tags 有 seed/读侧但不进 save 快照 (契约 §2 未列), 同存本载体以便后续开放编辑。
 */
@Getter
@Setter
@TableName(value = "sys_field_data", autoResultMap = true)
public class SupExtDataEntity extends BaseEntity {

    /** 业务对象标识, 恒 "supplier" */
    private String bizObject;

    /** 宿主主键 (sup_supplier.id) */
    private Long bizId;

    /** JSON 载荷 {extraAccounts:[…], tags:[…]} */
    @TableField(value = "data", typeHandler = JsonbTypeHandler.class)
    private String data;
}
