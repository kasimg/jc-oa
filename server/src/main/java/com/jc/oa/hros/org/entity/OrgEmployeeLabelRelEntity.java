package com.jc.oa.hros.org.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 员工×标签绑定 (V158 hros_emp_label_rel; V129 预留落地)。
 * 消费方: 审批路由节点 source=tag 选人集 + 标签页挂员工数现算。
 */
@Getter
@Setter
@TableName("hros_emp_label_rel")
public class OrgEmployeeLabelRelEntity extends BaseEntity {

    /** 标签 (hros_employee_label) */
    private Long labelId;

    /** 员工 (hros_employee) */
    private Long employeeId;
}
