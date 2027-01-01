package com.jc.oa.base.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * 基地任务 (V219 base_task; V233 任务粒度重构): 项目×基地×计价组合唯一 (一任务一条计价配置);
 * 不设总量上限, 实际量以日报为准。方案表 base_task_unit 已退役, 计价组合与保底量上提本体字段;
 * 超量单价归薪酬域 (D 刀 kind 9 config), 固定绩效 = 薪酬域 prjFixed 按项目带出 —— 任务域完全不算钱。
 * 项目侧管理 (建/编/完成/终止/换负责人), 任务负责人执行基地侧业务 (成员/月结)。
 */
@Getter
@Setter
@TableName("base_task")
public class BaseTaskEntity extends BaseEntity {

    /** 项目 id (prj_project; 跨域软引用) */
    private Long projectId;

    /** 基地 id (base_info) */
    private Long baseId;

    /** 任务标题 (可空, 展示回落「项目名×基地名」) */
    private String title;

    /** 状态: 1 进行中 / 2 已完成 / 3 已终止 (BaseTaskStatusEnum) */
    private Integer status;

    /** 计价组合·数据类型 (同 prj_pricing.data_type, 字典 data_type; 三键均可空) */
    private String dataType;

    /** 计价组合·单位 (同 prj_pricing.unit, 字典 unit) */
    private String unit;

    /** 计价组合·项目环节 (同 prj_pricing.stage, 可空) */
    private String stage;

    /** 单日每人保底量 (0 = 无保底, 实际量全按超额计; V238 起不随下发, 任务负责人后设) */
    private BigDecimal floorQty;

    /** 预估量 (V238 定案 20①: 可空仅参考 —— 不设总量上限、不参与计算与闸, 展示「预估 X/已报 Y」) */
    private BigDecimal estQty;

    /** 任务负责人员工 id (基地侧业务执行人; 绑成员/月结/代改日报) */
    private Long leaderEmpId;

    /** 任务负责人姓名快照 */
    private String leaderName;

    /** 备注 */
    private String remark;

    /** 任务类型: LEGACY 老任务 / OPERATING 基地经营任务 (V457) */
    private String taskType;

    /** 关联项目执行计价明细 id (prj_pricing.id, supplier_id IS NULL; OPERATING 任务必填) */
    private Long pricingDetailId;

    /** 是否计算个人项目绩效 (TRUE=计算绩效 / FALSE=不计绩效) */
    private Boolean calcPerf;

    /** 去班组化任务负责人用户/员工 id（V490；为空时兼容回落 leaderEmpId） */
    private Long ownerUserId;

    /** 去班组化任务负责人姓名快照（V490；为空时兼容回落 leaderName） */
    private String ownerName;

    /** 关联绩效规则 id（V490；允许留空推迟补入） */
    private Long perfRuleId;
}
