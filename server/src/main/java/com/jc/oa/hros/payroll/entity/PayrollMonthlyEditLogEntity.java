package com.jc.oa.hros.payroll.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * 薪资行级编辑留痕行 (C-2 贴片刀 V240 hros_sal_monthly_edit_log; append-only 值变即落痕不抵消
 * —— 改回原值也是两条记录, 定案 15 留痕多层②)。三来源 PayrollMonthlyEditSourceEnum:
 * direct 固定列/手填部分直改 · override 引擎列覆盖贴片 · revert 恢复 (原因落 reason)。
 * 项目名/计算类型为动作时点快照; 贴片本体 = item_values 列上 overridden/origAmount
 * (PayrollCalcSupport.Column 单源), 本表只承载痕, 与 op_log (模块词面层) 并存不互替。
 */
@Getter
@Setter
@TableName("hros_sal_monthly_edit_log")
public class PayrollMonthlyEditLogEntity extends AppendOnlyEntity {

    /** 薪酬区 (V333/V463: 0 管理区 / 1 保密区 / 2 基地薪酬) */
    private Integer zone;

    /** 所属基地 ID (V463: zone=2 必填, zone=0/1 恒空) */
    private Long baseId;

    /** 月度计薪单 (hros_sal_monthly 逻辑外键) */
    private Long monthlyId;

    /** 员工行 (冗余快照, 按人翻痕迹免 join) */
    private Long employeeId;

    /** 薪资项目 (列) */
    private Long itemId;

    /** 项目名快照 (动作时点, 改名不回写) */
    private String itemName;

    /** 计算类型 (动作时点快照, PayrollItemValueKindEnum) */
    private Integer valueKind;

    /** 变更前生效值 (贴片格 = 覆盖值/直改前值) */
    private BigDecimal oldAmount;

    /** 变更后生效值 */
    private BigDecimal newAmount;

    /** 来源 (PayrollMonthlyEditSourceEnum) */
    private Integer source;

    /** 冲销/恢复原因 (revert 行必填语义; direct/override 空) */
    private String reason;

    /** 操作人昵称快照 (会话取, 禁前端传) */
    private String operatorName;
}
