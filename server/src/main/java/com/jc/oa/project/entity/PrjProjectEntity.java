package com.jc.oa.project.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 项目主档 (V10 prj_project + V13 customer_id/pm/insider_count + V31 members + V33 段①
 * pms/biz_owners/biz_owner/assistants)。
 * 列 → 前端键映射单源见 docs/api-contracts/projects.md §1; accuracy 金额类禁 double
 * (ArchUnit §2.6-6), JSON number 输出由读侧 ProjectMapping.outNum 转 Double/Integer。
 */
@Getter
@Setter
@TableName("prj_project")
public class PrjProjectEntity extends BaseEntity {

    /** 项目编号 (BR-PRO-15 系统生成只读; 外部档 PMUxxx 与系统码 project-yyyyMMdd-N 同列) */
    private String code;

    /** 项目名称 → 前端 name */
    private String name;

    /** 开始时间 → 前端 started */
    private LocalDate startOn;

    /** 结束时间 → 前端 deadline (可空, 清空落 null → 读侧 "") */
    private LocalDate endOn;

    /** 验收环节 (字典值有序数组 JSONB) → 前端 stages */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String acceptanceStages;

    /** 项目标签 (字典 tag_project 值数组 JSONB) → 前端 tags */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String tags;

    /** 要求准确率 (%) → 前端 accuracy; null = 未定 → 读侧 "" (抓包混型) */
    private BigDecimal accuracy;

    /** 0 试标中 1 执行中 2 已验收 3 已对账 4 已开票 5 已收款 6 已终止 → 前端 state */
    private Integer status;

    /** 客户 (逻辑引用 cus_customer; 悬空档为 null → 读侧 "") */
    private Long customerId;

    /** 客户对接人 id 字符串数组 (V295 JSONB) → 前端 customerContacts; 读侧现查姓名并过滤悬空 */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String customerContacts;

    /** 项目负责人 (原站为拼接串, 脏数据照抄) */
    private String pm;

    /** 内部成员数 → 前端 insiders */
    private Integer insiderCount;

    /** 项目成员姓名数组 (V31) → 前端 members */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String members;

    /** 项目负责人显示名数组 (V33 段①) → 前端 pms; 单值 pm 恒由本列首位回写 */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String pms;

    /** 项目商务负责人显示名数组 (V33 段①) → 前端 bizOwners; 的商务审批行级资格读这列 */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String bizOwners;

    /** 商务负责人首位单值 (V33 段①) → 前端 bizOwner; 保存时恒由 bizOwners[0] 派生 */
    private String bizOwner;

    /** 项目助理显示名数组 (V33 段①) → 前端 assistants; mine 数据范围谓词消费 */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String assistants;

    /** 客户环节 (V297 prj_customer_stage.id, 老单选兼容位; 首项 = customer_stage_ids[0]) */
    private Long customerStageId;

    /** 客户环节 id 有序数组 (V306 JSONB; 块序 = 勾选顺序) → 前端 customerStageIds */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String customerStageIds;

    /** 客户环节级承接价 AR (V297; 单一价无时段, 客户对账额 = ar × Σ组合 done) */
    private BigDecimal arPrice;
}
