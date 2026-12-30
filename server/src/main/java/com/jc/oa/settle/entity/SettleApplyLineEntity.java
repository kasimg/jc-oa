package com.jc.oa.settle.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * 结算明细 (V15 settle_apply_line + V31 编辑位 + V348 计算依据)。
 * price 可空 = 待定价 (读侧 price/amount 出 ""); amount 存有效金额 (数量×单价完整乘积或人工覆盖);
 * final_amount 存最终入账金额 (系数取分 + 奖惩), 读侧以它为准 (规则升级不改写历史确认金额)。
 */
@Getter
@Setter
@TableName(value = "settle_apply_line", autoResultMap = true)
public class SettleApplyLineEntity extends BaseEntity {

    /** 所属申请 (settle_apply.id) */
    private Long applyId;

    /** 二级组合行 id (V297 结算行 ↔ 执行计价明细一对一; 已占量按行 id 扣) */
    private Long combinationRowId;

    /** 执行计价明细归属快照 (V346 prj_customer_pricing.id) */
    private Long customerPricingId;

    /** 数据类型 → 前端 lines[].type (V297 起为展示投影, 键口径改 combination_row_id) */
    private String dataType;

    /** 单位 → 前端 lines[].unit */
    private String unit;

    /** 数量 → 前端 lines[].qty (=0 即不结算) */
    private BigDecimal qty;

    /** 定价(含税) 可空=待定 → 前端 lines[].price (null → "") */
    private BigDecimal price;

    /** 金额 = qty×price 可覆盖 → 前端 lines[].amount (待定价行存 0, 读侧随 price 出 "") */
    private BigDecimal amount;

    /** 奖惩 (奖+/罚-) → 前端 lines[].bonus */
    private BigDecimal bonus;

    /** 行备注 → 前端 lines[].note */
    private String remark;

    /** 队列快照 (V307; 提交时取自计价组合行 prj_pricing.queue) → 前端 lines[].queue */
    private String queue;

    /** 计价备注快照 (V307; 提交时取自组合行 prj_pricing.remark) → 前端 lines[].pricingRemark */
    private String pricingRemark;

    /** 结算系数 % 0~100 缺省 100 (V34 , /) → 前端 lines[].coef */
    private Integer coef;

    /** 改前执行价快照 (V34 , /; SRC l.ap 一次写死不追溯) → 前端 lines[].listPrice */
    private BigDecimal listPrice;

    /** 结算取价被手改 (V31 抓包 priceEdited) → 前端 lines[].priceEdited */
    private Boolean priceEdited;

    /** 金额被手改 (V31) → 前端 lines[].amountEdited */
    private Boolean amountEdited;

    /** 最终入账金额 = ROUND(amount×coef/100, 2, HALF_UP)+bonus (V348) */
    private BigDecimal finalAmount;

    /** 计算规则版本 (V348; 规则升级不改写历史确认金额) */
    private String ruleVersion;

    /** 计算依据 JSONB [{规则版本/输入/舍入前后/人工调整/最终金额}] (V348) */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String calcBasis;
}
