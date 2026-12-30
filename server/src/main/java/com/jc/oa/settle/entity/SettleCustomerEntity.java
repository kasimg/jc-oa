package com.jc.oa.settle.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 客户结算记录 (V321 settle_customer + V356 归属月/快照 + V433 按月唯一): 项目下按归属月登记,
 * 同项目同一归属月只登记一张 (存量升级前同月多笔保留, 仅按原记录逐笔更正)。
 * 存量仅有结算月份的记录沿用 period 为归属月, startOn/endOn 与快照留空待核实。
 */
@Getter
@Setter
@TableName(value = "settle_customer", autoResultMap = true)
public class SettleCustomerEntity extends BaseEntity {

    /** 项目 (prj_project.id) */
    private Long projectId;

    /** 客户结算归属月 YYYY-MM (商务人工指定) */
    private String period;

    /** 结算期开始日期 (存量仅月份记录为 null → 待核实) */
    private LocalDate startOn;

    /** 结算期结束日期 (存量仅月份记录为 null → 待核实) */
    private LocalDate endOn;

    /** 明细金额合计 Σamount (逐行 HALF_UP 到分后相加) */
    private BigDecimal amountTotal;

    /** 业务发生时客户 id 快照 */
    private Long snapshotCustomerId;

    /** 业务发生时客户名称快照 */
    private String snapshotCustomerName;

    /** 业务发生时客户简称快照 */
    private String snapshotCustomerShort;

    /** 业务发生时项目编号快照 */
    private String snapshotProjectCode;

    /** 业务发生时项目名称快照 */
    private String snapshotProjectName;

    /** 业务发生时行业归属快照 */
    private String snapshotIndustry;

    /** 业务发生时项目标签快照 JSONB */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String snapshotTags;

    /** 业务发生时商务负责人主值快照 */
    private String snapshotOwner;

    /** 业务发生时商务负责人名单快照 JSONB */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String snapshotOwners;

    /** 业务发生时项目负责人快照 */
    private String snapshotPm;

    /** 录入模式 (detail 按客户计价行明细 / gross 含税总额直接登记; 存量默认 detail) */
    private String settlementMode;

    /** 归属快照采集时间 */
    private LocalDateTime snapshotAt;

    /** 单据版本 (更正递增) */
    private Integer version;

    /** CURRENT 新录入 / LEGACY 存量仅月份记录 */
    private String source;

    /** 结算说明 (选填, 更正保留) */
    private String remark;

    /** 创建人显示名快照 (创建时写入, 更正/迁月不改写) */
    private String createdByName;

    /** 升级前同月多笔存量行豁免按月唯一索引 (V433); 迁至空白归属月后复位关闭 */
    private Boolean legacyDupExempt;
}
