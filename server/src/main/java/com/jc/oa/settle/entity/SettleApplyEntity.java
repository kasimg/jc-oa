package com.jc.oa.settle.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 结算申请 (V15 settle_apply, 五节点状态机 + 已回退)。
 * 列 → 前端键映射单源见 docs/api-contracts/settles.md §1; 前端 id 即本表 code (SA-YYMM-NNN)。
 * status 值域 (V15 列注释): 0 草稿 1 待商务 2 待供应商 3 待总经理 4 待财务 5 已结算 6 已回退
 * (3 号位词面 0924-2 起为「待总经办审批」，见 SettleConstants.STATE_GM；链序即推进序，财务在链尾)。
 */
@Getter
@Setter
@TableName(value = "settle_apply", autoResultMap = true)
public class SettleApplyEntity extends BaseEntity {

    /** 单号 (uk 唯一, 前端 id 直出; 服务端生成 SA-YYMM-NNN 按结算周期月递增) */
    private String code;

    /** 项目 (prj_project, NOT NULL) → 前端 proj = code 反查 */
    private Long projectId;

    /** 项目名快照 (读侧不输出, 前端主档现查) */
    private String projectName;

    /** 供应商 (sup_supplier, NOT NULL) → 前端 sup = "S-" + %04d 编号 (D-sup 口径) */
    private Long supplierId;

    /** 供应商名快照 (读侧不输出) */
    private String supplierName;

    /** 结算周期 YYYY-MM → 前端 month */
    private String period;

    /** 付款月份 YYYY-MM (≥ period, BR-STL-16 / STL-0004) → 前端 payMonth */
    private String payMonth;

    /** 付款方式: 1 月中全付 2 月末全付 3 各半(默认) → 前端 way 中文 */
    private Integer payWay;

    /** 打款公司 (settle_payer, NOT NULL; 全流程必填, 无兜底) — 读侧不输出 */
    private Long payerId;

    /** 打款公司短名快照 → 前端 payer (字典短名逐字) */
    private String payerName;

    /** 状态值域见类注释 → 前端 state 中文 */
    private Integer status;

    /** 版本 (驳回回退 +1) → 前端 ver */
    private Integer version;

    /** Σ(金额+奖惩), service 维护 (permit-issue 服务端重算 settledAmount 用; 读侧不输出) */
    private BigDecimal amountTotal;

    /** Σ奖惩 (读侧不输出, 前端按 lines 现算) */
    private BigDecimal bonusTotal;

    /** 备注 → 前端 note (驳回时同步覆写为驳回意见, 照前端 rejectApply 语义) */
    private String remark;

    /** 最近一轮驳回意见 (读侧不输出, note 已随 remark 覆写) */
    private String rejectNote;

    /** 发起人显示名 → 前端 pm */
    private String initiatorName;

    /** 已结算时点 (pass 推进到已结算落; 读侧不输出) */
    private LocalDateTime settledAt;

    /** 发起批次 (V236 BT-NNN, 批量发起同批; 单张/存量空 → 读侧回退自身单号) */
    private String batchCode;

    /** 申请附件 [{id,name,size,type,path,at,by}] (V309) → 前端 attachments */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String attachFiles;
}
