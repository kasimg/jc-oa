package com.jc.oa.base.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 任务成员 (V219 base_task_member): 任务×员工区间行, 同任务一行 (退出后重新加入 = 恢复行);
 * 一人可同时挂多任务, 各任务独立计酬。在册 = join_date ≤ d ≤ (quit_date 或 ∞)。
 */
@Getter
@Setter
@TableName("base_task_member")
public class BaseTaskMemberEntity extends BaseEntity {

    /** 任务 id (base_task) */
    private Long taskId;

    /** 员工 id (hros_employee; 跨域软引用) */
    private Long empId;

    /** 员工姓名快照 */
    private String empName;

    /** 加入日 (固定绩效按天折算的区间起点) */
    private LocalDate joinDate;

    /** 退出日 (NULL = 在册) */
    private LocalDate quitDate;
}
