package com.jc.oa.settle.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 客户结算财务项目级显式授权 (V381 settle_customer_finance_grant):
 * 仅财务基线角色且命中该项目有效授权的账号，可在项目商务负责人之外录入/更正客户结算。
 * shortcut: 授权记录当前由管理侧直接维护（尚无授权管理接口/页面），后续管理端接入时补写口并留操作人留痕
 */
@Getter
@Setter
@TableName("settle_customer_finance_grant")
public class SettleCustomerFinanceGrantEntity extends BaseEntity {

    /** 项目 (prj_project.id) */
    private Long projectId;

    /** 获授权财务人员 (sys_user.id) */
    private Long userId;

    /** 授权时财务人员显示名快照 */
    private String userName;

    /** 授权操作人 (sys_user.id) */
    private Long grantedBy;

    /** 授权操作人显示名快照 */
    private String grantedByName;
}
