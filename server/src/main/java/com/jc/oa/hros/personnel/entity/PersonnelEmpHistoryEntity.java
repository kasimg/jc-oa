package com.jc.oa.hros.personnel.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 人事动态 (V137 hros_emp_history): 入转调离每步落一条中文句 + ehr:// 员工详情深链,
 * 读侧按员工倒序出裸数组 (原站 hr_history 口径, 非分页信封的补齐口)。
 */
@Getter
@Setter
@TableName("hros_emp_history")
public class PersonnelEmpHistoryEntity extends BaseEntity {

    private Long employeeId;

    private LocalDateTime addDt;

    private String content;

    private String empDetailUrl;

    private String remark;
}
