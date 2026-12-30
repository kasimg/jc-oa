package com.jc.oa.hros.personnel.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 员工回收站快照 (V137 hros_emp_recycle)。
 * 删除员工时落一行快照 (原站回收站行的 15 键口径), 还原只改员工逻辑删位;
 * 租户侧无彻底删除入口, 删除满 30 天由应用调度物理清 (PersonnelFlowWriteService)。
 */
@Getter
@Setter
@TableName("hros_emp_recycle")
public class PersonnelEmpRecycleEntity extends BaseEntity {

    private Long employeeId;

    private String empName;

    private String mobile;

    private String email;

    private Long depId;

    /** 删除时部门名快照 (部门后续改名不影响回收站展示) */
    private String depName;

    /** 删除时岗位名快照 */
    private String jobTitleName;

    private LocalDate hireDate;

    /** 裸状态码 (原站回收站行不回 {id,name} 包装) */
    private Integer workStatus;

    private Integer workType;

    /** 删除时刻 (毫秒时间戳出参, 30 天清理判据) */
    private LocalDateTime deleteDt;

    private Long openUserId;

    private String openid;

    private String weworkUserId;
}
