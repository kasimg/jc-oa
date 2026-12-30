package com.jc.oa.hros.personnel.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 转正单 (V143 hros_emp_formal_task, P2 单据化底座)。
 * 确认制: 0 待确认 / 1 已确认, 待确认在途唯一位 (uk_hros_formal_pending);
 * 确认时快照部门/岗位/职级/试用期, 落员工 formal_dt 与状态 1→2 由写服务收口。
 * approval_form_id 为审批联动引用 (可空, 纯展示不闸: 审批通过不回写人事状态)。
 */
@Getter
@Setter
@TableName("hros_emp_formal_task")
public class PersonnelEmpFormalTaskEntity extends BaseEntity {

    private Long employeeId;

    /** 拟定转正日期 (确认后落 hros_employee.formal_dt) */
    private LocalDate formalDate;

    /** 确认时试用期快照 (月) */
    private Integer probationMonths;

    /** 转正备注 */
    private String note;

    /** 确认时部门快照 */
    private Long departmentId;

    /** 确认时岗位快照 */
    private Long positionId;

    /** 确认时职级快照 */
    private Long jobLevelId;

    /** 关联审批单 id (可空) */
    private Long approvalFormId;

    /** 0 待确认 / 1 已确认 */
    private Integer status;
}
