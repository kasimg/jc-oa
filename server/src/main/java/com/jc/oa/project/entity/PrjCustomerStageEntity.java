package com.jc.oa.project.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import lombok.Getter;
import lombok.Setter;

/**
 * 客户环节字典 (V297 prj_customer_stage): 全局字典「客户环节名 → 执行环节集合」。
 * 一项目单选一个客户环节, 执行环节一级明细 = stages 合集展开 (条数固定)。
 */
@Getter
@Setter
@TableName(value = "prj_customer_stage", autoResultMap = true)
public class PrjCustomerStageEntity extends BaseEntity {

    /** 客户环节名 (老 stage 拼接, 可改; 在册唯一) */
    private String name;

    /** 执行环节集合 (acceptStage 字典值有序数组 JSONB) */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String stages;

    /** 排序 (字典管理页展示序) */
    private Integer sortNo;
}
