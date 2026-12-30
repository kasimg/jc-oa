package com.jc.oa.hros.attendance.service;

import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.hros.attendance.service.support.AttendanceFilterRegistrySupport;
import com.jc.oa.hros.attendance.service.support.AttendanceFilterRegistrySupport.LabelLookup;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 考勤管理及基地经营考勤声明式表头筛选/排序/分面列白名单注册表 (1:1 对齐前端列键)。
 */
@Component
@RequiredArgsConstructor
public class AttendanceFilterRegistry {

    public static final String PUNCH_FROM = "hros_att_punch p"
            + " LEFT JOIN hros_employee e ON e.id = p.employee_id AND e.deleted = false";
    public static final String DAILY_FROM = "hros_att_daily d"
            + " LEFT JOIN hros_employee e ON e.id = d.employee_id AND e.deleted = false"
            + " LEFT JOIN hros_att_group g ON g.id = d.group_id AND g.deleted = false";
    public static final String GROUP_FROM = "hros_att_group g"
            + " LEFT JOIN hros_att_shift s ON s.id = g.shift_id AND s.deleted = false"
            + " LEFT JOIN (SELECT group_id, COUNT(*) AS cnt FROM hros_att_group_member"
            + " WHERE deleted = false GROUP BY group_id) mc ON mc.group_id = g.id";
    public static final String HQ_MONTHLY_FROM = "hros_att_monthly m"
            + " LEFT JOIN hros_employee e ON e.id = m.employee_id AND e.deleted = false"
            + " LEFT JOIN hros_att_group_member gm_mem ON gm_mem.employee_id = m.employee_id"
            + " AND gm_mem.deleted = false"
            + " LEFT JOIN hros_att_group_month gm ON gm.group_id = gm_mem.group_id"
            + " AND gm.stat_year = m.stat_year AND gm.stat_month = m.stat_month"
            + " AND gm.deleted = false AND gm.sealed = true";
    public static final String BASE_MONTHLY_FROM = "hros_att_monthly m"
            + " LEFT JOIN hros_employee e ON e.id = m.employee_id AND e.deleted = false"
            + " LEFT JOIN sys_user cu ON cu.id = m.confirmed_by AND cu.deleted = false"
            + " LEFT JOIN (SELECT DISTINCT gm_snap.employee_id, gm_row.stat_year, gm_row.stat_month"
            + " FROM hros_att_group_month gm_row"
            + " JOIN hros_att_group_month_member gm_snap ON gm_snap.group_month_id = gm_row.id"
            + " AND gm_snap.deleted = false"
            + " WHERE gm_row.deleted = false AND gm_row.sealed = true"
            + " AND gm_row.base_id = :base_sealed_base_id) bseal"
            + " ON bseal.employee_id = m.employee_id AND bseal.stat_year = m.stat_year"
            + " AND bseal.stat_month = m.stat_month";
    public static final String SHIFT_FROM = "hros_att_shift s";
    public static final String CARD_POINT_FROM = "hros_att_card_point cp";
    public static final String CARD_WIFI_FROM = "hros_att_card_wifi cw"
            + " LEFT JOIN hros_att_card_point cp ON cp.id = cw.card_point_id AND cp.deleted = false";

    private static final String EMP_NAME_SORT = "NULLIF(BTRIM(e.emp_name), '')";
    private static final String NAME_COL = "name";
    private static final String STAT_YEAR_FIELD = "statYear";
    private static final String WORK_DATE_COL = "workDate";
    private static final String EMP_NAME_COL = "employeeName";
    private static final String EMP_ID_FIELD = "employeeId";
    private static final String SEALED_COL = "sealed";
    private static final String SEALED_AT_FIELD = "sealedAt";
    private static final String ENABLED_COL = "enabled";
    private static final String CREATED_AT_COL = "createdAt";

    private static final String LATE_EARLY_EXPR = "NULLIF(BTRIM(CONCAT_WS(' ',"
            + " CASE WHEN COALESCE(d.late_minutes, 0) > 0 THEN CONCAT('迟到 ', d.late_minutes, ' 分') END,"
            + " CASE WHEN COALESCE(d.early_minutes, 0) > 0 THEN CONCAT('早退 ', d.early_minutes, ' 分') END)), '')";
    private static final String PUNCH_SPAN_EXPR = "NULLIF(CONCAT("
            + "COALESCE(to_char(d.first_punch_at AT TIME ZONE 'Asia/Shanghai', 'YYYY-MM-DD HH24:MI:SS'), '—'),"
            + " ' / ',"
            + " COALESCE(to_char(d.last_punch_at AT TIME ZONE 'Asia/Shanghai', 'YYYY-MM-DD HH24:MI:SS'), '—')), '— / —')";
    private static final String WORKDAYS_EXPR = "NULLIF(CONCAT_WS(',',"
            + " CASE WHEN (g.workdays & 1) <> 0 THEN '周一' END,"
            + " CASE WHEN (g.workdays & 2) <> 0 THEN '周二' END,"
            + " CASE WHEN (g.workdays & 4) <> 0 THEN '周三' END,"
            + " CASE WHEN (g.workdays & 8) <> 0 THEN '周四' END,"
            + " CASE WHEN (g.workdays & 16) <> 0 THEN '周五' END,"
            + " CASE WHEN (g.workdays & 32) <> 0 THEN '周六' END,"
            + " CASE WHEN (g.workdays & 64) <> 0 THEN '周日' END), '')";
    private static final String SHIFT_SPAN_EXPR = "NULLIF(CASE WHEN s.work_start IS NOT NULL"
            + " AND s.work_end IS NOT NULL"
            + " THEN CONCAT(to_char(s.work_start, 'HH24:MI'), '~', to_char(s.work_end, 'HH24:MI'))"
            + " ELSE NULL END, '')";
    private static final String SHIFT_REST_EXPR = "NULLIF(CASE WHEN s.rest_start IS NOT NULL"
            + " AND s.rest_end IS NOT NULL"
            + " THEN CONCAT(to_char(s.rest_start, 'HH24:MI'), ' ~ ', to_char(s.rest_end, 'HH24:MI'))"
            + " ELSE NULL END, '')";
    private static final String SHIFT_CARD_EXPR = "CONCAT("
            + "COALESCE(to_char(s.card_start, 'HH24:MI'), '—'), ' ~ ', COALESCE(to_char(s.card_end, 'HH24:MI'), '—'))";
    private static final String YM_EXPR = "CONCAT(m.stat_year, '-', LPAD(CAST(m.stat_month AS TEXT), 2, '0'))";

    private final AttendanceFilterRegistrySupport support;

    /** 打卡流水列白名单。 */
    public TableFilterRegistry punches(Set<Long> scopedEmployees) {
        LabelLookup emp = support.employeeLabels(scopedEmployees);
        return TableFilterRegistry.builder()
                .longDictCol(EMP_NAME_COL, "p.employee_id", EMP_NAME_SORT, emp.labeler(), emp.matcher(),
                        Set.of(EMP_NAME_COL, EMP_ID_FIELD))
                .dateCol(WORK_DATE_COL, "p.work_date", Set.of(WORK_DATE_COL))
                .intDictCol("punchTypeText", "p.punch_type",
                        AttendanceFilterRegistrySupport::punchTypeLabel,
                        AttendanceFilterRegistrySupport::matchPunchTypes,
                        Set.of("punchTypeText", "punchType"))
                .dateCol("punchedAt", "(p.punched_at AT TIME ZONE 'Asia/Shanghai')", Set.of("punchedAt"))
                .build();
    }

    /** 日汇总列白名单。 */
    public TableFilterRegistry dailies(Set<Long> scopedEmployees) {
        LabelLookup emp = support.employeeLabels(scopedEmployees);
        LabelLookup grp = support.groupLabels();
        return TableFilterRegistry.builder()
                .longDictCol(EMP_NAME_COL, "d.employee_id", EMP_NAME_SORT, emp.labeler(), emp.matcher(),
                        Set.of(EMP_NAME_COL, EMP_ID_FIELD))
                .dateCol(WORK_DATE_COL, "d.work_date", Set.of(WORK_DATE_COL))
                .longDictCol("groupName", "d.group_id", "NULLIF(BTRIM(g.name), '')", grp.labeler(), grp.matcher(),
                        Set.of("groupName", "groupId"))
                .intDictCol("statusText", "d.status",
                        AttendanceFilterRegistrySupport::dailyStatusLabel,
                        AttendanceFilterRegistrySupport::matchDailyStatuses,
                        Set.of("statusText", "status"))
                .textCol("lateEarly", LATE_EARLY_EXPR, Set.of("lateEarly", "lateMinutes", "earlyMinutes"))
                .textCol("punchSpan", PUNCH_SPAN_EXPR, Set.of("punchSpan", "firstPunchAt", "lastPunchAt"))
                .build();
    }

    /** 考勤组列白名单 (总部与基地经营共用)。 */
    public TableFilterRegistry groups(boolean includeCreatedAt) {
        LabelLookup shift = support.shiftLabels();
        TableFilterRegistry.Builder builder = TableFilterRegistry.builder()
                .textCol(NAME_COL, "g.name", Set.of(NAME_COL))
                .intDictCol("attType", "g.attendance_type",
                        AttendanceFilterRegistrySupport::groupTypeLabel,
                        AttendanceFilterRegistrySupport::matchGroupTypes,
                        Set.of("attType", "attendanceType", "attendanceTypeText"))
                .longDictCol("shift", "g.shift_id", "NULLIF(BTRIM(s.name), '')", shift.labeler(), shift.matcher(),
                        Set.of("shift", "shiftId", "shiftName", "shiftSpan"))
                .multiCol("workdays", WORKDAYS_EXPR, Set.of("workdays"))
                .numberCol("memberCount", "COALESCE(mc.cnt, 0)", Set.of("memberCount"))
                .stringDictCol(ENABLED_COL,
                        "CASE WHEN g.enabled = true THEN 'true' ELSE 'false' END", "g.enabled",
                        raw -> AttendanceFilterRegistrySupport.boolLabel(raw,
                                AttendanceFilterRegistrySupport.LABEL_ENABLED,
                                AttendanceFilterRegistrySupport.LABEL_DISABLED),
                        kw -> AttendanceFilterRegistrySupport.matchBinary(kw,
                                AttendanceFilterRegistrySupport.LABEL_ENABLED,
                                AttendanceFilterRegistrySupport.LABEL_DISABLED),
                        Set.of(ENABLED_COL));
        if (includeCreatedAt) {
            builder.dateCol(CREATED_AT_COL, "(g.created_at AT TIME ZONE 'Asia/Shanghai')", Set.of(CREATED_AT_COL));
        }
        return builder.build();
    }

    /** 总部考勤月报列白名单。 */
    public TableFilterRegistry hqMonthlies(Set<Long> scopedEmployees) {
        LabelLookup emp = support.employeeLabels(scopedEmployees);
        TableFilterRegistry.Builder builder = TableFilterRegistry.builder()
                .longDictCol("employee", "m.employee_id", EMP_NAME_SORT, emp.labeler(), emp.matcher(),
                        Set.of("employee", EMP_ID_FIELD, EMP_NAME_COL))
                .monthCol("ym", YM_EXPR, Set.of("ym", STAT_YEAR_FIELD, "statMonth"));
        addCommonMonthlyMetricCols(builder);
        return builder
                .numberCol("tripMinutes", "m.trip_minutes", Set.of("tripMinutes"))
                .intDictCol("confirmStatusText", "m.confirm_status",
                        AttendanceFilterRegistrySupport::confirmStatusLabel,
                        AttendanceFilterRegistrySupport::matchConfirmStatuses,
                        Set.of("confirmStatusText", "confirmStatus"))
                .stringDictCol(SEALED_COL,
                        "CASE WHEN gm.id IS NOT NULL THEN 'true' ELSE 'false' END",
                        "CASE WHEN gm.id IS NOT NULL THEN 'true' ELSE 'false' END",
                        raw -> AttendanceFilterRegistrySupport.boolLabel(raw,
                                AttendanceFilterRegistrySupport.LABEL_SEALED,
                                AttendanceFilterRegistrySupport.LABEL_UNSEALED),
                        kw -> AttendanceFilterRegistrySupport.matchBinary(kw,
                                AttendanceFilterRegistrySupport.LABEL_SEALED,
                                AttendanceFilterRegistrySupport.LABEL_UNSEALED),
                        Set.of(SEALED_COL, SEALED_AT_FIELD))
                .build();
    }

    /** 基地经营考勤月报列白名单 (员工维表严格限定在基地当前或快照成员集内)。 */
    public TableFilterRegistry baseMonthlies(Set<Long> scopedEmployees) {
        LabelLookup emp = support.employeeLabels(scopedEmployees);
        LabelLookup user = support.userLabels();
        TableFilterRegistry.Builder builder = TableFilterRegistry.builder()
                .longDictCol(EMP_NAME_COL, "m.employee_id", EMP_NAME_SORT, emp.labeler(), emp.matcher(),
                        Set.of(EMP_NAME_COL, EMP_ID_FIELD))
                .monthCol("statYm", YM_EXPR, Set.of("statYm", STAT_YEAR_FIELD, "statMonth"));
        addCommonMonthlyMetricCols(builder);
        return builder
                .intDictCol("confirmStatus", "m.confirm_status",
                        AttendanceFilterRegistrySupport::confirmStatusLabel,
                        AttendanceFilterRegistrySupport::matchConfirmStatuses,
                        Set.of("confirmStatus", "confirmStatusText"))
                .longDictCol("confirmedByName", "m.confirmed_by",
                        "COALESCE(NULLIF(BTRIM(cu.nickname), ''), NULLIF(BTRIM(cu.username), ''))",
                        user.labeler(), user.matcher(),
                        Set.of("confirmedByName", "confirmedBy"))
                .stringDictCol(SEALED_COL,
                        "CASE WHEN bseal.employee_id IS NOT NULL THEN 'true' ELSE 'false' END",
                        "CASE WHEN bseal.employee_id IS NOT NULL THEN 'true' ELSE 'false' END",
                        raw -> AttendanceFilterRegistrySupport.boolLabel(raw,
                                AttendanceFilterRegistrySupport.LABEL_SEALED,
                                AttendanceFilterRegistrySupport.LABEL_UNSEALED),
                        kw -> AttendanceFilterRegistrySupport.matchBinary(kw,
                                AttendanceFilterRegistrySupport.LABEL_SEALED,
                                AttendanceFilterRegistrySupport.LABEL_UNSEALED),
                        Set.of(SEALED_COL, SEALED_AT_FIELD))
                .build();
    }

    /** 班次管理列白名单。 */
    public TableFilterRegistry shifts() {
        return TableFilterRegistry.builder()
                .textCol("shiftName", "s.name", Set.of("shiftName", NAME_COL, "color"))
                .intDictCol("shiftType", "s.shift_type",
                        AttendanceFilterRegistrySupport::shiftTypeLabel,
                        AttendanceFilterRegistrySupport::matchShiftTypes,
                        Set.of("shiftType", "shiftTypeText"))
                .textCol("span", SHIFT_SPAN_EXPR, Set.of("span", "workStart", "workEnd"))
                .textCol("rest", SHIFT_REST_EXPR, Set.of("rest", "restStart", "restEnd"))
                .textCol("card", SHIFT_CARD_EXPR, Set.of("card", "cardStart", "cardEnd"))
                .numberCol("grace", "s.grace_minutes", Set.of("grace", "graceMinutes"))
                .numberCol("hours", "s.work_hours", Set.of("hours", "workHours"))
                .stringDictCol("isDefault",
                        "CASE WHEN s.is_default = true THEN 'true' ELSE 'false' END", "s.is_default",
                        raw -> AttendanceFilterRegistrySupport.boolLabel(raw,
                                AttendanceFilterRegistrySupport.LABEL_DEFAULT,
                                AttendanceFilterRegistrySupport.LABEL_DASH),
                        kw -> AttendanceFilterRegistrySupport.matchBinary(kw,
                                AttendanceFilterRegistrySupport.LABEL_DEFAULT,
                                AttendanceFilterRegistrySupport.LABEL_DASH),
                        Set.of("isDefault"))
                .build();
    }

    /** 打卡地点列白名单。 */
    public TableFilterRegistry cardPoints() {
        return TableFilterRegistry.builder()
                .textCol(NAME_COL, "cp.name", Set.of(NAME_COL))
                .textCol("addressName", "cp.address_name", Set.of("addressName"))
                .numberCol("cardRangeM", "cp.card_range_m", Set.of("cardRangeM"))
                .numberCol("longitude", "cp.longitude", Set.of("longitude"))
                .numberCol("latitude", "cp.latitude", Set.of("latitude"))
                .build();
    }

    /** 打卡 WiFi 列白名单。 */
    public TableFilterRegistry cardWifis() {
        LabelLookup point = support.cardPointLabels();
        return TableFilterRegistry.builder()
                .textCol("ssid", "cw.ssid", Set.of("ssid"))
                .textCol("mac", "cw.mac", Set.of("mac"))
                .longDictCol("cardPointId", "cw.card_point_id", "NULLIF(BTRIM(cp.name), '')",
                        point.labeler(), point.matcher(),
                        Set.of("cardPointId"))
                .dateCol(CREATED_AT_COL, "(cw.created_at AT TIME ZONE 'Asia/Shanghai')", Set.of(CREATED_AT_COL))
                .build();
    }

    /** 假期余额列白名单 (校验与字段 ACL 闸用)。 */
    public TableFilterRegistry leaveBalances(Set<Long> scopedEmployees) {
        LabelLookup emp = support.employeeLabels(scopedEmployees);
        LabelLookup type = support.leaveTypeLabels();
        return TableFilterRegistry.builder()
                .longDictCol(EMP_NAME_COL, EMP_NAME_COL, null, emp.labeler(), emp.matcher(),
                        Set.of(EMP_NAME_COL, EMP_ID_FIELD))
                .intDictCol("leaveType", "leaveType", type.labeler(), type.matcher(),
                        Set.of("leaveType", "leaveTypeText"))
                .numberCol(STAT_YEAR_FIELD, STAT_YEAR_FIELD, Set.of(STAT_YEAR_FIELD))
                .numberCol("grantedDays", "grantedDays", Set.of("grantedDays"))
                .numberCol("usedDays", "usedDays", Set.of("usedDays"))
                .numberCol("remaining", "remaining", Set.of("remaining", "remainingDays"))
                .textCol("remark", "remark", Set.of("remark"))
                .build();
    }

    private static void addCommonMonthlyMetricCols(TableFilterRegistry.Builder builder) {
        builder
                .numberCol("shouldDays", "m.should_days", Set.of("shouldDays"))
                .numberCol("attendDays", "m.attend_days", Set.of("attendDays"))
                .numberCol("late", "m.late_count", Set.of("late", "lateCount", "lateMinutes"))
                .numberCol("early", "m.early_count", Set.of("early", "earlyCount", "earlyMinutes"))
                .numberCol("missCardCount", "m.miss_card_count", Set.of("missCardCount"))
                .numberCol("absentDays", "m.absent_days", Set.of("absentDays"))
                .numberCol("leaveMinutes", "m.leave_minutes", Set.of("leaveMinutes"))
                .numberCol("overtimeMinutes", "m.overtime_minutes", Set.of("overtimeMinutes"));
    }
}
