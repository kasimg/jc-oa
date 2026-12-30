package com.jc.oa.supplier.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 供应商联系人 (V9 sup_contact + V31 is_main/wechat)。
 * phone NOT NULL 且 uk_sup_contact_phone 全局唯一 (生效行) —— 写侧一律先校验非空 (SUP-0006)
 * 再整单重写, 避免 NOT NULL/撞号在 SQL 层炸 500。
 */
@Getter
@Setter
@TableName("sup_contact")
public class SupContactEntity extends BaseEntity {

    private Long supplierId;

    /** 姓名 */
    private String name;

    /** 职位 → 前端 title */
    private String position;

    /** 手机号 (全局唯一生效行; 门户登录账号与手机号解绑, 仅作联系方式) */
    private String phone;

    private String email;

    /** 微信号 (V31) */
    private String wechat;

    /** 1 主对接人 2 备用对接人 3 普通 → 前端 role 中文 */
    private Integer contactRole;

    /** 主对接人标志 (V31; 与 contact_role=1 同步维护) */
    private Boolean isMain;

    /** 对应 sys_user 账号 (BR-SUP-19 旧设计; 本仓账号按供应商 s00xx, 主联系人确认时回填) */
    private Long userId;
}
