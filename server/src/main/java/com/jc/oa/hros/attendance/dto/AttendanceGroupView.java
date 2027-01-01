package com.jc.oa.hros.attendance.dto;

import java.util.List;

/**
 * 考勤组行视图 (列表/详情/写端点回显共用, V144 刀1 改版)。
 * 时刻列由挂接班次带出 (shiftName + shiftSpan 连写词面), 组上不再存时刻;
 * workdays/workdays2 出 1~7 升序列表 (位图在 Mapping 单点展开, workdays2 非双周折 null)。
 */
public record AttendanceGroupView(
        Long id,
        String name,
        Integer attendanceType,
        String attendanceTypeText,
        Long shiftId,
        String shiftName,
        String shiftSpan,
        List<Integer> workdays,
        List<Integer> workdays2,
        Boolean biweekly,
        Boolean enabled,
        long memberCount,
        List<Long> scopeDepartmentIds,
        List<Long> scopeEmployeeIds,
        String createdAt,
        /** 补卡每月次数上限 (G11; 空 = 跟随全局参数, 0 = 不限) */
        Integer patchCardMonthlyLimit,
        /** 可补天数窗口 (G11; 空 = 不限制) */
        Integer patchCardDays,
        /** 适用打卡点 id 集 (V298; 空 = 跟随全局全量) */
        List<Long> cardPointIds,
        /** 归属基地 id (V453 ticket 02; null=总部/保密区考勤组) */
        Long baseId,
        /** 可自选班次 id 集 (V486; 空=全部工作班可选, 仅排班制组生效) */
        List<Long> selfShiftIds) {
}
