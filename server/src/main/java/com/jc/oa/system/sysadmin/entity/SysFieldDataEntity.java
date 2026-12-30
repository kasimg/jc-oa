package com.jc.oa.system.sysadmin.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import lombok.Getter;
import lombok.Setter;

/**
 * 通用扩展值行 (V7 sys_field_data, BR-FIELD-1「新增字段零 DDL」)。
 * D-auth 只借用它作本域缺失列的**过渡载体** (biz_object 前缀 sysadmin., 与字段配置域 biz_object 互不撞名):
 * sys_role 无 base 列、sys_role_menu 为 append-only 且 uk(role_id,menu_id) 表达不了「取消勾选」
 * → 角色点集以本表 JSON 为权威; sys_user 无留痕表 → 账号 logs 以本表 JSON 为权威。
 * 回 S 线待办见 docs/api-contracts/auth.md §5-C1/§5-C2/§5-C5。
 */
@Getter
@Setter
@TableName(value = "sys_field_data", autoResultMap = true)
public class SysFieldDataEntity extends BaseEntity {

    /** 业务对象标识: sysadmin.role / sysadmin.account */
    private String bizObject;

    /** 宿主主键 (sys_role.id / sys_user.id) */
    private Long bizId;

    /** JSON 载荷 (data 列 jsonb, 读写一律经 JsonbTypeHandler 转字符串) */
    @TableField(value = "data", typeHandler = JsonbTypeHandler.class)
    private String data;
}
