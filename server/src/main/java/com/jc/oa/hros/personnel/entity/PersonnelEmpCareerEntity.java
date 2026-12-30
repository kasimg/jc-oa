package com.jc.oa.hros.personnel.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 任职记录段 (V137 hros_emp_career): record_type 1 入职段 / 2 异动段。
 * 确认入职开段; 异动确认把旧段 end_dt 收口并开新段 (原站 emp_career 口径:
 * 删除异动单不同步删段, 这里同样只增不删)。
 */
@Getter
@Setter
@TableName("hros_emp_career")
public class PersonnelEmpCareerEntity extends BaseEntity {

    private Long employeeId;

    /** 1 入职 / 2 异动 (PersonnelConstants.CAREER_*) */
    private Integer recordType;

    private LocalDate startDt;

    private LocalDate endDt;

    private Long depId;

    private Long positionId;

    private Long jobLevelId;

    private Integer workType;

    private Long workPlaceId;

    private String careerRemark;

    /** 记录发生日 (异动生效日/入职日期) */
    private LocalDate careerDt;
}
