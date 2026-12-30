package com.jc.oa.settle.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import com.jc.oa.common.base.BaseEntity;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 结算单 (V15 settle_bill + V19 成本位 + V31 材料/备注留痕)。
 * status 值域 (V15 列注释): 0 待供应商上传确认 1 待财务确认 2 待付款 3 支付成功
 * (4 支付失败 5 已驳回 本链不用) → 前端 state 中文照 BILL_FLOW。
 * 附件/打款备注留痕 JSONB 直存前端形状 (flow 域同款 JsonbTypeHandler)。
 */
@Getter
@Setter
@TableName(value = "settle_bill", autoResultMap = true)
public class SettleBillEntity extends BaseEntity {

    /** 单号 (uk 供应商×打款公司×付款月×补结算; 前端 id 直出 SB-YYMM-Sxxxx) */
    private String code;

    /** 供应商 (NOT NULL) → 前端 sup = "S-" + %04d */
    private Long supplierId;

    /** 供应商名快照 (读侧不输出) */
    private String supplierName;

    /** 打款公司 (NOT NULL) — 读侧不输出 */
    private Long payerId;

    /** 打款公司短名快照 → 前端 payer */
    private String payerName;

    /** 付款月份 (聚合口径) → 前端 payMonth */
    private String payMonth;

    /** 覆盖的结算周期月列表 → 前端 periods; 前端 month = 首元素 (seed/写侧恒单月) */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String periods;

    /** 结算金额 → 前端 amount */
    private BigDecimal amount;

    /** 奖惩合计 (读侧不输出, 前端按申请现算) */
    private BigDecimal bonus;

    /** 状态值域见类注释 → 前端 state 中文 */
    private Integer status;

    /** 补结算 (二次生成; 本链恒 false) — 读侧不输出 */
    private Boolean isSupplement;

    /** 所选框架协议及成单时的编号、签署日期和日期来源 */
    private Long agreementId;
    private String agreementNo;
    private LocalDate agreementSignedOn;
    private String agreementDateSource;

    /** 盖章件份数 → 前端不直读 (stampFiles 长度现算) */
    private Integer stampCount;

    /** 发票份数 (同上) */
    private Integer invoiceCount;

    /** 生成人 id (读侧不输出) */
    private Long generatedBy;

    /** 生成人显示名 → 前端 genBy (permit-issue 代生成时 = 「（待供应商生成）」照 mock) */
    private String generatedByName;

    /** 收款账户 id */
    private Long accountId;

    /** 银行快照 → 前端 bank */
    private String bankSnapshot;

    /** 账号快照 → 前端 acct */
    private String accountSnapshot;

    /** 开户名快照 (V477) → 前端 holder */
    private String accountHolderSnapshot;

    /** 银行行号快照 (V477) → 前端 bankNo */
    private String branchNoSnapshot;

    /** 月中批金额 → 前端 mid (财务确认时拆批) */
    private BigDecimal amountMid;

    /** 月末批金额 → 前端 end */
    private BigDecimal amountEnd;

    /** 已付合计 (V319, 与 settle_bill_payment 登记同事务累加, = Σ台账) → 前端 paidAmount;
     *  待付 = amount - paidAmount (读侧派生); 月中/月末应付列不动, 缺口滚动为读侧派生 */
    private BigDecimal paidAmount;

    /** 拆批说明 → 前端 batchNote (照 mock 文案: 月中全付/月末全付/月中月末各半) */
    private String batchNote;

    /** 驳回意见 (本链不用, 读侧不输出) */
    private String rejectNote;

    /** 网银打款备注 → 前端 payNote (markPaid 只进 payNoteLogs 不覆写本列, 照 mock) */
    private String payNote;

    /** 支付时点 (markPaid 落; 读侧不输出, 前端用 costAt) */
    private LocalDateTime paidAt;

    /** 版本 (读侧不输出) */
    private Integer version;

    /** 成本挂点 (V19 exp_node.id, markPaid 落 E2-4) → 前端 costNode = exp_node.code 反查 */
    private Long costNodeId;

    /** 成本计入日 (V19 DATE, 支付成功当日) → 前端 costAt (null → "", 契约 §1) */
    private LocalDate costAt;

    /** 发票件 [{id,name,size,type,at,by}] (V31) → 前端 invFiles */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String invFiles;

    /** 盖章件 [{id,name,size,type,at,by}] (V31) → 前端 stampFiles */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String stampFiles;

    /** 打款备注变更留痕 [{at,who,from,to}] (V31) → 前端 payNoteLogs */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String payNoteLogs;

    /** 财务驳回轮次归档 [{ver,at,by,result,note,stampFiles,invFiles}] (V345) → 前端 rounds */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String rounds;
}
