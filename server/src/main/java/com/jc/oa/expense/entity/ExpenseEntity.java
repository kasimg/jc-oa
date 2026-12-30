package com.jc.oa.expense.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 财务费用当前有效记录 (V385 fin_expense): kind = project 项目专项费用 / pending 待归属费用 /
 * public 公司公共费用; 变更/退款/归属调整只更新本行有效值并递增 version, 前后快照落 fin_expense_log。
 */
@Getter
@Setter
@TableName("fin_expense")
public class ExpenseEntity extends BaseEntity {

    /** 费用单号 FY+8 位 (uk_fin_expense_code) */
    private String code;

    /** 费用类别码: project / pending / public */
    private String kind;

    /** 承担项目 id (仅 project 类别) */
    private Long projectId;

    /** 承担项目编号快照 (仅 project 类别) */
    private String projectCode;

    /** 承担项目名称快照 (仅 project 类别) */
    private String projectName;

    /** 费用归属月 yyyy-MM */
    private String attributionMonth;

    /** 费用发生日期 */
    private LocalDate occurredOn;

    /** 当前有效金额 (入账到分) */
    private BigDecimal amount;

    /** 费用类别 (设备采购/软件服务等) */
    private String category;

    /** 对方/收款方 */
    private String payee;

    /** 事由/摘要 */
    private String remark;

    /** 实际收付日期 (现金流按真实日期) */
    private LocalDate paidOn;

    /** 实际收付金额 (空 = 未记录实际收付) */
    private BigDecimal paidAmount;

    /** 有效版本 (每次更正/退款/归属/收付/关联递增) */
    private Integer version;
}
