package com.jc.oa.hros.org.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 职务字典 (V128 hros_job_position) —— 扁平独立字典, 与岗位/职级零外键交叉 (§7.4)。
 * emp_count 为统计列: 任职记录归人事链, 一期无员工数据可聚合, 恒 0。
 */
@Getter
@Setter
@TableName("hros_job_position")
public class OrgJobPositionEntity extends BaseEntity {

    /** 职务名称 (必填) */
    private String name;

    /** 职务编号 (可空, 原站 serial_no) */
    private String serialNo;

    /** 职务描述 (可空) */
    private String description;

    /** 胜任能力 (可空) */
    private String competence;

    /** 挂职务员工数统计列 (人事链未接入, 一期恒 0) */
    private Integer empCount;

    /** 全局排序 */
    private Integer sort;
}
