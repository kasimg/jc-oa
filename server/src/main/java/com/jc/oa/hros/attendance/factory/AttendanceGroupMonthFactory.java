package com.jc.oa.hros.attendance.factory;

import com.jc.oa.hros.attendance.entity.AttendanceGroupMonthEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMonthMemberEntity;
import org.springframework.stereotype.Component;

/**
 * 考勤组×月封账造行单源 (红线 E20 new + set 住 factory/): 封账行与名单快照行。
 * 封账态/时间/操作人由写服务在流程内落值 (与月报封账留痕同口径)。
 */
@Component
public class AttendanceGroupMonthFactory {

    /** 封账行 (sealed 等流程列由 AttendanceGroupMonthWriteService 置值; baseId 固化基地归属) */
    public AttendanceGroupMonthEntity groupMonth(Long groupId, int statYear, int statMonth, Long baseId) {
        AttendanceGroupMonthEntity row = new AttendanceGroupMonthEntity();
        row.setGroupId(groupId);
        row.setStatYear(statYear);
        row.setStatMonth(statMonth);
        row.setBaseId(baseId);
        row.setSealed(Boolean.FALSE);
        return row;
    }

    /** 名单快照行 (封账时刻在册口径内一人一行) */
    public AttendanceGroupMonthMemberEntity snapshotMember(Long groupMonthId, Long employeeId) {
        AttendanceGroupMonthMemberEntity row = new AttendanceGroupMonthMemberEntity();
        row.setGroupMonthId(groupMonthId);
        row.setEmployeeId(employeeId);
        return row;
    }
}