package com.jc.oa.settle.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.io.Serializable;
import lombok.Getter;
import lombok.Setter;

/**
 * 结算单↔申请关联 (V15 settle_bill_apply, 纯关联三列无审计字段 —— 脱基类独立映射,
 * reim exp_node/reim_log 无审计列先例同款; uk(apply_id) 一申请只并一单)。
 */
@Getter
@Setter
@TableName("settle_bill_apply")
public class SettleBillApplyEntity implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 结算单 (settle_bill.id) */
    private Long billId;

    /** 结算申请 (settle_apply.id) */
    private Long applyId;
}
