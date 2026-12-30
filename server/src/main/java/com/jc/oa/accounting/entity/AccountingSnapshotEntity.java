package com.jc.oa.accounting.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import lombok.Getter;
import lombok.Setter;

/**
 * 项目经营核算重算快照 (V387 prj_accounting_snapshot): 保存规范化重算结果用于前后比对与
 * 业务时间线留痕; 读侧始终按业务事实实时计算, 不依赖本快照出数。
 */
@Getter
@Setter
@TableName(value = "prj_accounting_snapshot", autoResultMap = true)
public class AccountingSnapshotEntity extends BaseEntity {

    private Long projectId;

    @TableField(typeHandler = JsonbTypeHandler.class)
    private String resultJson;

    private String accountingState;
}
