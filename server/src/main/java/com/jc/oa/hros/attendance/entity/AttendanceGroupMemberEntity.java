package com.jc.oa.hros.attendance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 考勤组成员 (V108 hros_att_group_member)。
 * 一人全库至多挂一组 (partial unique employee_id WHERE deleted=FALSE);
 * 换组须先从原组显式摘除 (写侧 ATT-1011, 自研收紧口径见 AttendanceErrorCode 类注释)。
 * 摘除 = 逻辑删, 重挂出新行 (软删行不占唯一位)。
 */
@Getter
@Setter
@TableName("hros_att_group_member")
public class AttendanceGroupMemberEntity extends BaseEntity {

    /** 考勤组 id */
    private Long groupId;

    /** 员工 id (hros_employee) */
    private Long employeeId;
}
