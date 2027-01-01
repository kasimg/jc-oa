package com.jc.oa.hros.attendance.mapping;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.attendance.AttendanceArchiveConstants;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.dto.AttendanceCardPointView;
import com.jc.oa.hros.attendance.dto.AttendanceCardWifiView;
import com.jc.oa.hros.attendance.dto.AttendanceDailyView;
import com.jc.oa.hros.attendance.dto.AttendanceGroupOptionView;
import com.jc.oa.hros.attendance.dto.AttendanceGroupView;
import com.jc.oa.hros.attendance.dto.AttendanceHolidayView;
import com.jc.oa.hros.attendance.dto.AttendanceShiftView;
import com.jc.oa.hros.attendance.dto.AttendanceSpecialDayView;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveBalanceView;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveBreakdownView;
import com.jc.oa.hros.attendance.dto.AttendanceMemberView;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyConfirmRowView;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyView;
import com.jc.oa.hros.attendance.dto.AttendancePunchView;
import com.jc.oa.hros.attendance.dto.AttendanceSelfView;
import com.jc.oa.hros.attendance.entity.AttendanceCardPointEntity;
import com.jc.oa.hros.attendance.entity.AttendanceCardWifiEntity;
import com.jc.oa.hros.attendance.entity.AttendanceDailyEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupSpecialDayEntity;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveBalanceEntity;
import com.jc.oa.hros.attendance.entity.AttendanceHolidayEntity;
import com.jc.oa.hros.attendance.entity.AttendanceMonthlyEntity;
import com.jc.oa.hros.attendance.entity.AttendancePunchEntity;
import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import com.jc.oa.hros.attendance.enums.AttendanceConfirmStatusEnum;
import com.jc.oa.hros.attendance.enums.AttendanceDailyStatusEnum;
import com.jc.oa.hros.attendance.enums.AttendanceGroupTypeEnum;
import com.jc.oa.hros.attendance.enums.AttendanceHolidayTypeEnum;
import com.jc.oa.hros.attendance.enums.AttendanceLeaveTypeEnum;
import com.jc.oa.hros.attendance.enums.AttendancePunchSourceEnum;
import com.jc.oa.hros.attendance.enums.AttendanceShiftTypeEnum;
import com.jc.oa.hros.attendance.enums.AttendanceSpecialDayTypeEnum;
import com.jc.oa.hros.attendance.enums.AttendancePunchTypeEnum;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper;
import com.jc.oa.hros.attendance.service.support.AttendanceMonthlyGridSupport;
import com.jc.oa.hros.attendance.util.AttendanceStageUtils;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 考勤域读映射单源 (红线 E20: 纯函数单向 entity→view, 跨表反查参数化传入)。
 * 人名/组名由调用方从 RefMapper 全量映射带入, 缺失折空串 (同 ApprovalMapping 口径);
 * 时刻出 LocalTime.toString 词面 (HH:mm), 空值出空串, 视图列恒 string。
 */
public final class AttendanceMapping {

    private AttendanceMapping() {
    }

    /** 组行视图 (列表/详情/写端点回显共用; memberCount 由调用方计数Map带入, 班次行由调用方带出 — V144) */
    public static AttendanceGroupView groupView(AttendanceGroupEntity g, long memberCount,
            AttendanceShiftEntity shift) {
        boolean biweekly = Boolean.TRUE.equals(g.getBiweekly());
        return new AttendanceGroupView(g.getId(), OaTexts.text(g.getName()),
                g.getAttendanceType(), AttendanceGroupTypeEnum.textOf(g.getAttendanceType()),
                g.getShiftId(), shift == null ? OaConstants.EMPTY : OaTexts.text(shift.getName()),
                AttendanceStageUtils.spanText(shift),
                workdayList(g.getWorkdays()),
                biweekly ? workdayList(g.getWorkdays2()) : null,
                biweekly,
                Boolean.TRUE.equals(g.getEnabled()),
                memberCount, parseIdSnapshot(g.getScopeDepartmentIds()),
                parseIdSnapshot(g.getScopeEmployeeIds()), dateTime(g.getCreatedAt()),
                g.getPatchCardMonthlyLimit(), g.getPatchCardDays(),
                parseIdSnapshot(g.getCardPointIds()), g.getBaseId(),
                parseIdSnapshot(g.getSelfShiftIds()));
    }

    /** 考勤组候选行 (数据源单源刀): 窄投影直投, memberCount 调用方带入, 班次快照/圈定范围不带 */
    public static AttendanceGroupOptionView groupOptionView(AttendanceGroupEntity g, long memberCount) {
        return new AttendanceGroupOptionView(g.getId(), OaTexts.text(g.getName()),
                g.getAttendanceType(), AttendanceGroupTypeEnum.textOf(g.getAttendanceType()),
                Boolean.TRUE.equals(g.getEnabled()), memberCount, g.getBaseId());
    }

    /** 班次行视图 (列表/写端点回显共用; V220 企微式区间模型, 工时/连写词面 StageUtils 单源) */
    public static AttendanceShiftView shiftView(AttendanceShiftEntity s) {
        return new AttendanceShiftView(s.getId(), OaTexts.text(s.getName()),
                s.getShiftType(), AttendanceShiftTypeEnum.textOf(s.getShiftType()),
                time(s.getWorkStart()), time(s.getWorkEnd()),
                time(s.getRestStart()), time(s.getRestEnd()),
                time(s.getCardStart()), time(s.getCardEnd()),
                s.getGraceMinutes(), s.getWorkHours(),
                AttendanceStageUtils.spanText(s),
                OaTexts.text(s.getColor()), Boolean.TRUE.equals(s.getIsDefault()),
                dateTime(s.getCreatedAt()));
    }

    /** 节假日行视图 (按年列表 — V144) */
    public static AttendanceHolidayView holidayView(AttendanceHolidayEntity h) {
        return new AttendanceHolidayView(h.getId(), date(h.getHolidayDate()),
                h.getDayType(), AttendanceHolidayTypeEnum.textOf(h.getDayType()),
                OaTexts.text(h.getName()), dateTime(h.getCreatedAt()));
    }

    /** 打卡地点行视图 (台账/门户选择 — V144) */
    public static AttendanceCardPointView cardPointView(AttendanceCardPointEntity p) {
        return new AttendanceCardPointView(p.getId(), OaTexts.text(p.getName()),
                OaTexts.text(p.getAddressName()), p.getCardRangeM(),
                decimalText(p.getLongitude()), decimalText(p.getLatitude()),
                p.getWorkPlaceId(), dateTime(p.getCreatedAt()));
    }

    /** 打卡 WiFi 行视图 (台账/门户选择 — V144) */
    public static AttendanceCardWifiView cardWifiView(AttendanceCardWifiEntity w) {
        return new AttendanceCardWifiView(w.getId(), OaTexts.text(w.getSsid()),
                OaTexts.text(w.getMac()), w.getCardPointId(), dateTime(w.getCreatedAt()));
    }

    /** 组级特殊日期行视图 (组详情侧栏 — V144) */
    public static AttendanceSpecialDayView specialDayView(AttendanceGroupSpecialDayEntity d) {
        return new AttendanceSpecialDayView(d.getId(), d.getGroupId(), date(d.getSpecialDate()),
                d.getDayType(), AttendanceSpecialDayTypeEnum.textOf(d.getDayType()));
    }

    /** BigDecimal → 字符串词面 (null → 空串; 经纬度展示位; 命名避让 OaTexts.text 纪律) */
    private static String decimalText(BigDecimal value) {
        return value == null ? OaConstants.EMPTY : value.toPlainString();
    }

    /** 成员行视图 */
    public static AttendanceMemberView member(Long employeeId, String employeeName) {
        return new AttendanceMemberView(employeeId, OaTexts.text(employeeName));
    }

    /** 打卡流水行视图 (V144: 增班段/来源列; source 文案走 AttendancePunchSourceEnum) */
    public static AttendancePunchView punchView(AttendancePunchEntity p, String employeeName) {
        return new AttendancePunchView(p.getId(), p.getEmployeeId(), OaTexts.text(employeeName),
                date(p.getWorkDate()), p.getPunchType(),
                AttendancePunchTypeEnum.textOf(p.getPunchType()),
                p.getStageNo(), p.getSource(), AttendancePunchSourceEnum.textOf(p.getSource()),
                dateTime(p.getPunchedAt()));
    }

    /** 日汇总行视图 (分页/明细/重算回显共用; V199 网格分钟面随行带出) */
    public static AttendanceDailyView dailyView(AttendanceDailyEntity d, String employeeName,
            String groupName) {
        return new AttendanceDailyView(d.getId(), d.getEmployeeId(), OaTexts.text(employeeName),
                date(d.getWorkDate()), d.getGroupId(), OaTexts.text(groupName),
                d.getStatus(), AttendanceDailyStatusEnum.textOf(d.getStatus()),
                d.getLateMinutes(), d.getEarlyMinutes(),
                dateTime(d.getFirstPunchAt()), dateTime(d.getLastPunchAt()), d.getLeaveFormId(),
                d.getLeavePortion(), d.getShiftMinutes(), d.getLeaveMinutes(), d.getLeaveType(),
                d.getOvertimeMinutes(), d.getTripMinutes(), AttendanceMonthlyGridSupport.dayMark(d));
    }

    /** 月汇总行视图 (含确认人显示名) */
    public static AttendanceMonthlyView monthlyView(AttendanceMonthlyEntity m, String employeeName,
            boolean sealed, LocalDateTime sealedAt) {
        return monthlyView(m, employeeName, sealed, sealedAt, OaConstants.EMPTY);
    }

    public static AttendanceMonthlyView monthlyView(AttendanceMonthlyEntity m, String employeeName,
            boolean sealed, LocalDateTime sealedAt, String confirmedByName) {
        return new AttendanceMonthlyView(m.getId(), m.getEmployeeId(), OaTexts.text(employeeName),
                m.getStatYear(), m.getStatMonth(), m.getShouldDays(), m.getAttendDays(),
                m.getLateCount(), m.getLateMinutes(), m.getEarlyCount(), m.getEarlyMinutes(),
                m.getMissCardCount(), m.getAbsentDays(), m.getLeaveDays(), m.getOvertimeCount(),
                m.getConfirmStatus(), AttendanceConfirmStatusEnum.textOf(m.getConfirmStatus()),
                m.getPersonalLeaveMinutes(), m.getPersonalLeaveDays(), m.getSickLeaveMinutes(),
                m.getSickLeaveDays(), m.getLeaveMinutes(), m.getOvertimeMinutes(),
                m.getOvertimePayMinutes(), m.getTripMinutes(), sealed, dateTime(sealedAt),
                leaveBreakdown(m.getLeaveBreakdown()), nextActions(sealed, m.getConfirmStatus()),
                m.hasException(), m.getConfirmedBy(), OaTexts.text(confirmedByName),
                dateTime(m.getConfirmedAt()));
    }

    /** 行可用动作 (视图与前端按钮同源: 判据 = 组封账态 + 确认态) */
    private static List<String> nextActions(boolean sealed, Integer confirmStatus) {
        return AttendanceArchiveConstants.actionsOf(sealed, confirmStatus);
    }

    /** 全假种聚合列 → 视图行 (jsonb → record 列表; 假种词面走枚举兜底, 字典缺席不炸展示) */
    private static List<AttendanceLeaveBreakdownView> leaveBreakdown(String json) {
        return OaJsonb.readList(json, AttendanceLeaveBreakdownView.class).stream()
                .map(r -> new AttendanceLeaveBreakdownView(r.type(),
                        AttendanceLeaveTypeEnum.textOf(r.type()), r.minutes(), r.days()))
                .toList();
    }

    /**
     * 月度确认状态行 (V117 全局确认读端点投影单源; 出确认态 + V292 组封账态, 数值档走 /monthly)。
     */
    public static AttendanceMonthlyConfirmRowView monthlyConfirmRow(AttendanceMonthlyEntity m,
            String employeeName, boolean sealed) {
        return new AttendanceMonthlyConfirmRowView(m.getEmployeeId(), OaTexts.text(employeeName),
                m.getStatYear(), m.getStatMonth(), m.getConfirmStatus(),
                AttendanceConfirmStatusEnum.textOf(m.getConfirmStatus()), sealed);
    }

    /**
     * 假期余额行视图 (半派生: granted 落表、used 由调用方按「已批假单 FIFO 抵扣」算好传入,
     * remaining = granted - used 本函数现算, 负值 = 显式超休〔自研定案, V113〕)。
     */

    /** 余额行视图 (V146 流水派生口径: granted/used/remaining 调用方算好传入) */
    public static AttendanceLeaveBalanceView leaveBalanceViewNew(AttendanceLeaveBalanceEntity b,
            String employeeName, BigDecimal grantedDays, BigDecimal usedDays, BigDecimal remaining,
            String leaveTypeText, Integer remainingMinutes) {
        BigDecimal granted = grantedDays == null ? BigDecimal.ZERO : grantedDays;
        BigDecimal used = usedDays == null ? BigDecimal.ZERO : usedDays;
        return new AttendanceLeaveBalanceView(b.getId(), b.getEmployeeId(),
                OaTexts.text(employeeName), b.getLeaveType(), leaveTypeText, b.getStatYear(),
                granted, used, remaining, OaTexts.text(b.getRemark()), remainingMinutes);
    }

    /** 当日是否工作日 (位图单点展开; dayOfWeek 1=周一 .. 7=周日) */
    public static boolean isWorkday(Integer bitmap, LocalDate date) {
        if (bitmap == null || bitmap < AttendanceConstants.WORKDAY_BITMAP_MIN
                || bitmap > AttendanceConstants.WORKDAY_BITMAP_MAX) {
            return false;
        }
        return (bitmap & (1 << (date.getDayOfWeek().getValue() - 1))) != 0;
    }

    /**
     * 门户自助总览行 (纯函数: 身份行 + 可空组 + 班次 + 出勤判定 + 今日流水 → 视图; V144 刀1
     * 班次化 —— 班次时段由挂接班次带出 (上班=一段起, 下班=末段止), 出勤判定由日历服务
     * (特殊日期&gt;节假日&gt;位图) 算好传入; 未挂组班次列折空/false。
     * 上班卡取今日最早上班、下班卡取最晚下班 —— 流水已按时刻升序, 正/倒序首个命中即首末卡)。
     */
    public static AttendanceSelfView selfView(AttendanceEmployeeRefMapper.EmployeeRow row,
            AttendanceGroupEntity group, AttendanceShiftEntity shift, boolean workday,
            LocalDate workDate, List<AttendancePunchEntity> punches) {
        List<AttendanceStageUtils.StageWindow> windows = AttendanceStageUtils.windows(shift);
        AttendanceStageUtils.StageWindow first = windows.isEmpty() ? null : windows.get(0);
        AttendanceStageUtils.StageWindow last = AttendanceStageUtils.lastWindow(shift);
        int on = AttendancePunchTypeEnum.ON_DUTY.code();
        int off = AttendancePunchTypeEnum.OFF_DUTY.code();
        return new AttendanceSelfView(row.employeeId(), OaTexts.text(row.empName()),
                group == null ? null : group.getId(),
                group == null ? OaConstants.EMPTY : OaTexts.text(group.getName()),
                time(first == null ? null : first.start()),
                time(last == null ? null : last.end()),
                workday,
                date(workDate), punchTime(punches, on, true), punchTime(punches, off, false));
    }

    /** 当日指定类型首/末卡时刻 (earliest=true 正序取最早; 无该型卡出空串) */
    private static String punchTime(List<AttendancePunchEntity> punches, int punchType,
            boolean earliest) {
        int n = punches.size();
        for (int i = 0; i < n; i++) {
            AttendancePunchEntity p = punches.get(earliest ? i : n - 1 - i);
            if (Integer.valueOf(punchType).equals(p.getPunchType())) {
                return dateTime(p.getPunchedAt());
            }
        }
        return OaConstants.EMPTY;
    }

    /** 位图 → 周序号升序列表 */
    private static List<Integer> workdayList(Integer bitmap) {
        List<Integer> days = new ArrayList<>();
        int safe = bitmap == null ? 0 : bitmap;
        for (int day = 1; day <= AttendanceConstants.WEEKDAY_MAX; day++) {
            if ((safe & (1 << (day - 1))) != 0) {
                days.add(day);
            }
        }
        return days;
    }

    /** JSONB id 快照 → 数值列表 */
    private static List<Long> parseIdSnapshot(String json) {
        List<Long> ids = new ArrayList<>();
        for (String raw : OaJsonb.readStrList(OaTexts.text(json))) {
            Long id = OrgIdUtils.parseOrNull(raw);
            if (id != null) {
                ids.add(id);
            }
        }
        return ids;
    }

    private static String time(LocalTime value) { return value == null ? OaConstants.EMPTY : value.toString(); }
    private static String date(LocalDate value) { return value == null ? OaConstants.EMPTY : value.format(OaTime.DATE); }
    public static String dateTime(LocalDateTime value) { return value == null ? OaConstants.EMPTY : value.format(OaTime.DATE_TIME); }
}
