package com.jc.oa.hros.org.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

/**
 * 租户级组织开关 (V135 hros_org_switch) —— 原站 GET /api/v1/employee/switchs/ 的 7 键只读配置。
 * 配置表无审计列 / 逻辑删语义, 故不继承 BaseEntity; 主键是开关键本身 (自然键)。
 * 原站写口不可观测 (POST/PUT 405), 本表不提供任何写端点。
 */
@Getter
@Setter
@TableName("hros_org_switch")
public class OrgSwitchEntity {

    /** 开关键 (原站 snake_case: used_job_group 等 7 键) */
    @TableId(type = IdType.INPUT)
    private String switchKey;

    /** 开关值; 缺行时读口按 false 兜底 */
    private Boolean switchValue;
}
