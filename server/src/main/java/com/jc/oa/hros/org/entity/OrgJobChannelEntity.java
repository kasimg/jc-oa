package com.jc.oa.hros.org.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 职级通道 (V127 hros_job_channel) —— 职级三层之首 (通道 → 分组 → 职级)。
 * 行上 is_group 是「分组开关」而非约束 (原站实测 false 也可建分组, §7.5);
 * current_level_count 是读侧现数, 不落表。
 */
@Getter
@Setter
@TableName("hros_job_channel")
public class OrgJobChannelEntity extends BaseEntity {

    /** 通道名称 (未删行内唯一) */
    private String name;

    /** 分组开关 (仅 UI 引导, 服务端不据此拦截建分组) */
    private Boolean isGroup;

    /** 排序 (原站新建默认 99 尾置) */
    private Integer sort;
}
