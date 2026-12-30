package com.jc.oa.accounting.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 经营核算状态人工确认项 (V387 prj_accounting_confirm): 无相应业务发生时明确确认
 * 「收入/供应商成本/其他费用已确认（含确认无此项）」, 与业务事实自动确认取并集。
 */
@Getter
@Setter
@TableName("prj_accounting_confirm")
public class AccountingConfirmEntity extends AppendOnlyEntity {

    private Long projectId;
    private String item;
    private String basis;
    private String operatorName;
}
