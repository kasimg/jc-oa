package com.jc.oa.hros.attendance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 封账名单快照 (V292 方案 v2 第二刀 D29; hros_att_group_month_member)。
 * 一行 = 封账时刻在册口径内的一名成员; 解封不删, 重封账先软删旧快照再插新快照。
 * 该月计薪按本快照圈人, 之后挂人/摘人不影响已封账月份。
 */
@Getter
@Setter
@TableName("hros_att_group_month_member")
public class AttendanceGroupMonthMemberEntity extends BaseEntity {

    /** 封账行 (hros_att_group_month.id) */
    private Long groupMonthId;

    /** 员工 id (hros_employee) */
    private Long employeeId;
}