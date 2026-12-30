package com.jc.oa.settle.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * 客户结算明细快照 (V321 settle_customer_line + V348 计算依据): 保存时按项目客户侧计价组合行顺序生成,
 * 后续改计价配置不影响旧月快照。
 */
@Getter
@Setter
@TableName(value = "settle_customer_line", autoResultMap = true)
public class SettleCustomerLineEntity extends BaseEntity {

    /** 所属客户结算记录 (settle_customer.id) */
    private Long customerId;

    /** 计价行键快照 (5 元组 JSON 数组串; 存量旧行 null) */
    private String pricingKey;

    /** 客户计价行归属快照 (V346 prj_customer_pricing.id; 存量不明者 null) */
    private Long customerPricingId;

    /** 计价组合行 (prj_pricing.id; 计价行组首组合行) */
    private Long combinationRowId;

    /** 客户环节 id 快照 */
    private String customerStageId;

    /** 客户环节名称快照 */
    private String customerStageName;

    /** 执行环节快照 */
    private String stage;

    /** 数据类型快照 */
    private String dataType;

    /** 计价单位快照 */
    private String unit;

    /** 队列快照 */
    private String queue;

    /** 计价备注快照 */
    private String pricingRemark;

    /** 承接价 AR 快照 (可空 = 价未定) */
    private BigDecimal arPrice;

    /** 数量 */
    private BigDecimal qty;

    /** 系数前有效金额 = qty×ar 完整乘积 (不提前舍入; V393 扩为 NUMERIC(28,12)) */
    private BigDecimal amount;

    /** 系数 % (0~100 整数, 缺省 100; V391) */
    private Integer coef;

    /** 奖惩金额 (奖+/罚-, 缺省 0; V391) */
    private BigDecimal bonus;

    /** 最终入账金额 = ROUND(amount×coef/100, 2, HALF_UP) + bonus (V391; 历史行按已落库值保留) */
    private BigDecimal finalAmount;

    /** 行备注 */
    private String remark;

    /** 快照顺序 */
    private Integer sortNo;

    /** 计算规则版本 (V348) */
    private String ruleVersion;

    /** 计算依据 JSONB (V348: 输入/规则版本/舍入前后/最终金额) */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String calcBasis;
}
