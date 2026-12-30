package com.jc.oa.project.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 项目日报 (V25 daily_report): 唯一行约束 (project, supplier, date)。
 * 完成量不在本表落 done 列 —— 读侧 done = prj_pricing.base_done + Σ本表 qty (契约 §5-B, 日报即真相)。
 */
@Getter
@Setter
@TableName(value = "daily_report", autoResultMap = true)
public class DailyReportEntity extends BaseEntity {

    private Long projectId;

    private Long supplierId;

    /** 日报日期 (写端点校验 ≤ 今天, 否则 PRJ-0004) */
    private LocalDate reportDate;

    /**
     * 产量 JSONB, 本仓存储形状 {"quality":<合格率|''>,"items":[{type,unit,qty}]} —— 契约 §1 拆成
     * quality + items 两键还原。quality 无专列 (V25 缺), 嵌入 qty JSONB 属 schema 冲突的绕行,
     * 未动 migration (最终报告已列)。
     */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String qty;

    /** 投产人力 JSONB {环节: 人数} → 前端 heads (键=验收环节文案) */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String people;

    /** 填报人 (会话 nickname) → 前端 by */
    private String byName;

    /** 最后编辑人 / 编辑时间 (本域写端点未开编辑口, 预留) */
    private String editByName;

    private LocalDateTime editAt;
}
