package com.jc.oa.hros.attendance.mapping;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.hros.attendance.dto.AttendanceGroupMonthView;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMonthEntity;

/**
 * 考勤组×月封账行视图映射 (V292 整组封账/解封回显单源; 纯函数单向 entity→view)。
 * 解封态不回显上次 sealed_at (当前状态口径 = 未封账, sealedAt 空串)。
 */
public final class AttendanceGroupMonthMapping {

    private AttendanceGroupMonthMapping() {
    }

    public static AttendanceGroupMonthView view(AttendanceGroupMonthEntity row) {
        boolean sealed = Boolean.TRUE.equals(row.getSealed());
        return new AttendanceGroupMonthView(row.getGroupId(), row.getStatYear(), row.getStatMonth(),
                sealed, sealed ? AttendanceMapping.dateTime(row.getSealedAt()) : OaConstants.EMPTY,
                row.getBaseId());
    }
}