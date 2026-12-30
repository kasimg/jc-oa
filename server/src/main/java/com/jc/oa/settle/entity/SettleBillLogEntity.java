package com.jc.oa.settle.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 结算单操作留痕 (V15 settle_bill_log, append-only; 前端 logs[])。
 * action 存前端 act 文案逐字 (生成结算单/发起结算单申请/上传材料并确认/财务确认/付款结果;
 * VARCHAR(50) 无 CHECK, 直存中文), detail 即 logs[].detail, operator_name 即 who。
 */
@Getter
@Setter
@TableName("settle_bill_log")
public class SettleBillLogEntity extends AppendOnlyEntity {

    /** 结算单 (settle_bill.id) */
    private Long billId;

    /** 前端 act 文案逐字 */
    private String action;

    /** 留痕详情 → 前端 logs[].detail */
    private String detail;

    /** 操作人显示名快照 → 前端 logs[].who */
    private String operatorName;
}
