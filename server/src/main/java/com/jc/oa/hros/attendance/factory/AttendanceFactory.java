package com.jc.oa.hros.attendance.factory;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.dto.AttendanceGroupSaveRequest;
import com.jc.oa.hros.attendance.entity.AttendanceDailyAdjustEntity;
import com.jc.oa.hros.attendance.entity.AttendanceDailyEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceMonthlyEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMemberEntity;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveBalanceEntity;
import com.jc.oa.hros.attendance.entity.AttendancePunchEntity;
import com.jc.oa.hros.attendance.enums.AttendanceAdjustValueEnum;
import com.jc.oa.hros.attendance.enums.AttendanceDailyStatusEnum;
import com.jc.oa.hros.attendance.enums.AttendanceGroupTypeEnum;
import com.jc.oa.hros.attendance.enums.AttendancePunchSourceEnum;
import com.jc.oa.hros.attendance.enums.AttendancePunchTypeEnum;
import com.jc.oa.hros.attendance.service.AttendanceDailyMinutesQueryService.DailyMinutes;
import com.jc.oa.hros.attendance.service.support.AttendanceMonthlyAggSupport.MonthlyAgg;
import com.jc.oa.hros.attendance.util.AttendanceStageUtils;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;
import java.math.BigDecimal;

/**
 * 考勤域写路径实体造行单源 (红线 E20: new + set 住 factory/) —— 组/打卡/日结/月报/余额族。
 * 班次/节假日/特殊日期/卡方式族在 {@link AttendanceCalendarFactory} (V144 刀1 拆分, 防 300 行);
 * 封账留痕族在 {@link AttendanceMonthlyFactory} (2026-11-14 拆出, 同防 300 行)。
 * 值域闸 (组类型/工作日位图/打卡来源/班段/id 数字) 在此收口; 名称查重、引用存在性
 * (班次/员工/他组冲突) 等 DB 闸留在 WriteService。
 */
@Component
public class AttendanceFactory {

    /**
     * 考勤组实体 (V144 刀1 改版: 时刻真源在班次, 组只挂 shiftId —— 由 WriteService 解析校验后传入;
     * attendanceType 越界 ATT-1002 族闸在本方法, 空 = 固定班制)。
     */
    public AttendanceGroupEntity group(AttendanceGroupSaveRequest req, Long shiftId) {
        AttendanceGroupTypeEnum type = AttendanceGroupTypeEnum.ofCode(req.attendanceType());
        if (req.attendanceType() != null && type == null) {
            throw AttendanceErrorCode.GROUP_NOT_FOUND.of(req.attendanceType());
        }
        AttendanceGroupEntity g = new AttendanceGroupEntity();
        g.setName(OaTexts.text(OaTexts.trim(req.name())));
        g.setAttendanceType(type == null ? AttendanceGroupTypeEnum.FIXED_SHIFT.code() : type.code());
        g.setShiftId(shiftId);
        g.setWorkdays(AttendanceStageUtils.workdayBitmap(req.workdays()));
        g.setWorkdays2(AttendanceStageUtils.workdayBitmapOptional(req.workdays2()));
        g.setBiweekly(Boolean.TRUE.equals(req.biweekly()));
        g.setEnabled(req.enabled() == null || req.enabled());
        g.setScopeDepartmentIds(OaJsonb.write(idSnapshot(req.departmentIds())));
        g.setScopeEmployeeIds(OaJsonb.write(idSnapshot(req.employeeIds())));
        g.setCardPointIds(cardPointIdsJson(req.cardPointIds()));
        // G11 按组补卡配置: 空 = 跟随全局参数 / 0 = 不限 / NULL days = 不限制窗口; 负值 ATT-1093
        requireNonNegative(req.patchCardMonthlyLimit(), req.patchCardDays());
        g.setPatchCardMonthlyLimit(req.patchCardMonthlyLimit());
        g.setPatchCardDays(req.patchCardDays());
        return g;
    }

    /** 必填日期闸 (解析失败带原值出 ATT-1030; 重算区间/节假日/特殊日期共用) */
    public LocalDate requireDate(String raw) {
        LocalDate date = OaTime.parseDate(raw);
        if (date == null) {
            throw AttendanceErrorCode.DATE_INVALID.of(OaTexts.text(raw));
        }
        return date;
    }

    /** 年度严闸 (整数 + 值域 1970~2100; 月重算/单人月明细/假期余额写侧共用, ATT-1035) */
    public int requireYear(String raw) {
        int year;
        try {
            year = Integer.parseInt(OaTexts.trim(OaTexts.text(raw)));
        } catch (NumberFormatException e) {
            throw AttendanceErrorCode.PERIOD_YEAR_INVALID.of(OaTexts.text(raw),
                    AttendanceConstants.YEAR_MIN, AttendanceConstants.YEAR_MAX);
        }
        if (year < AttendanceConstants.YEAR_MIN || year > AttendanceConstants.YEAR_MAX) {
            throw AttendanceErrorCode.PERIOD_YEAR_INVALID.of(year,
                    AttendanceConstants.YEAR_MIN, AttendanceConstants.YEAR_MAX);
        }
        return year;
    }

    /** 月份严闸 (1~12; ATT-1036) */
    public int requireMonth(String raw) {
        int month;
        try {
            month = Integer.parseInt(OaTexts.trim(OaTexts.text(raw)));
        } catch (NumberFormatException e) {
            throw AttendanceErrorCode.PERIOD_MONTH_INVALID.of(OaTexts.text(raw));
        }
        if (month < AttendanceConstants.MONTH_MIN || month > AttendanceConstants.MONTH_MAX) {
            throw AttendanceErrorCode.PERIOD_MONTH_INVALID.of(month);
        }
        return month;
    }

    /** 授予天数闸 (0~366 整天〔自研定案: 请假单无半天粒度, V113〕; ATT-1039) */
    public int requireGrantedDays(Integer grantedDays) {
        if (grantedDays == null || grantedDays < 0 || grantedDays > AttendanceConstants.BALANCE_GRANTED_MAX) {
            throw AttendanceErrorCode.BALANCE_DAYS_INVALID.of(grantedDays,
                    AttendanceConstants.BALANCE_GRANTED_MAX);
        }
        return grantedDays;
    }

    /** 补录时刻严格闸 (OaTime.DATE_TIME 单源格式; 空 = 未传出 null, 调用方落服务端时钟) */
    public LocalDateTime optionalDateTime(String raw) {
        if (!OaTexts.hasText(raw)) {
            return null;
        }
        try {
            return LocalDateTime.parse(OaTexts.trim(raw), OaTime.DATE_TIME);
        } catch (DateTimeParseException e) {
            throw AttendanceErrorCode.PUNCH_TIME_INVALID.of(OaTexts.trim(raw));
        }
    }

    /** 圈定 id 列表 → 数值集 (去重保序; 非数字 ATT-1007, 存在性由 WriteService 现查) */
    public Set<Long> idSet(List<String> rawIds) {
        Set<Long> ids = new LinkedHashSet<>();
        for (String raw : (rawIds == null ? List.<String>of() : rawIds)) {
            Long id = OrgIdUtils.parseOrNull(raw);
            if (id == null) {
                throw AttendanceErrorCode.SCOPE_ID_INVALID.of(OaTexts.text(raw));
            }
            ids.add(id);
        }
        return ids;
    }

    /** 成员挂组行 (new + set 收口 Factory, 红线 E20; 审计列由 MetaObjectHandler 填) */
    public AttendanceGroupMemberEntity member(Long groupId, Long employeeId) {
        AttendanceGroupMemberEntity m = new AttendanceGroupMemberEntity();
        m.setGroupId(groupId);
        m.setEmployeeId(employeeId);
        return m;
    }

    /**
     * 打卡流水行 (V144 扩参: source 1~4 / stageNo 1~3 / 地点·WiFi 引用; work_date =
     * punchedAt 归属日物化 (G4 凌晨界前下班卡归前一天), 禁前端传)。值域闸: 卡类型 ATT-1021 /
     * 来源 ATT-1060 / 班段 ATT-1051, 越界即拒。
     */
    public AttendancePunchEntity punch(Long employeeId, Integer punchType,
            LocalDateTime punchedAt, Long groupIdSnapshot, int source, Integer stageNo,
            Long cardPointId, Long cardWifiId) {
        AttendancePunchTypeEnum type = AttendanceErrorCode.PUNCH_TYPE_INVALID
                .require(AttendancePunchTypeEnum.ofCode(punchType));
        AttendancePunchSourceEnum src = AttendanceErrorCode.PUNCH_SOURCE_INVALID
                .require(AttendancePunchSourceEnum.ofCode(source));
        if (stageNo == null || stageNo < AttendanceConstants.STAGE_MIN
                || stageNo > AttendanceConstants.STAGE_MAX) {
            throw AttendanceErrorCode.PUNCH_STAGE_INVALID.of(AttendanceConstants.STAGE_MAX);
        }
        AttendancePunchEntity p = new AttendancePunchEntity();
        p.setEmployeeId(employeeId);
        p.setGroupId(groupIdSnapshot);
        p.setWorkDate(AttendanceStageUtils.attributionDate(punchedAt, type.code()));
        p.setPunchType(type.code());
        p.setPunchedAt(punchedAt);
        p.setSource(src.code());
        p.setStageNo(stageNo);
        p.setCardPointId(cardPointId);
        p.setCardWifiId(cardWifiId);
        return p;
    }

    /**
     * 日汇总行 (重算引擎每格调用; new + set 收口 Factory, 红线 E20)。
     * shouldAttend 一期恒 true (仅出勤日生成行); first/last 为任意类型首末卡展示位;
     * status 判定优先级见 AttendanceDailyStatusEnum 类注释 (引擎侧算好后传入);
     * minutes = V199 网格分钟面 (班次全天/请假/入账加班/公差 min + 假种快照, 由 AttendanceDailyMinutesQueryService 派生)。
     */
    public AttendanceDailyEntity daily(Long employeeId, Long groupId, LocalDate workDate,
            LocalDateTime firstPunchAt, LocalDateTime lastPunchAt, int lateMinutes,
            int earlyMinutes, AttendanceDailyStatusEnum status, Long leaveFormId, int leavePortion,
            int leaveFreeSlot, DailyMinutes minutes) {
        AttendanceDailyEntity d = new AttendanceDailyEntity();
        d.setEmployeeId(employeeId);
        d.setGroupId(groupId);
        d.setWorkDate(workDate);
        d.setShouldAttend(true);
        d.setFirstPunchAt(firstPunchAt);
        d.setLastPunchAt(lastPunchAt);
        d.setLateMinutes(lateMinutes);
        d.setEarlyMinutes(earlyMinutes);
        d.setStatus(status.code());
        d.setLeaveFormId(leaveFormId);
        d.setLeavePortion(leavePortion);
        d.setLeaveFreeSlot(leaveFreeSlot);
        d.setShiftMinutes(minutes.shiftMinutes());
        d.setLeaveMinutes(minutes.leaveMinutes());
        d.setLeaveType(minutes.leaveType());
        d.setOvertimeMinutes(minutes.overtimeMinutes());
        d.setTripMinutes(minutes.tripMinutes());
        return d;
    }

    /**
     * 月汇总行 (重算引擎按员工调用; 聚合由 AttendanceMonthlyAggSupport 自当月日结行 Java 派生、
     * 加班条数由 approval 只读聚合带入、入账加班 min 由调休转入流水回溯带入 (休息日加班无日结行也在内) ——
     * new + set 收口 Factory, 红线 E20)。
     * 封账态三列 (archive_status/archived_at/pay_settled_at) 与折钱列 overtime_pay_minutes 不在此置值:
     * 新建行走 DB DEFAULT (1/null/null/0), 既有行由 WriteService 携带现值防 updateById 覆盖。
     */
    public AttendanceMonthlyEntity monthly(Long employeeId, int statYear, int statMonth,
            MonthlyAgg agg, long overtimeCount, int overtimeMinutes) {
        AttendanceMonthlyEntity m = new AttendanceMonthlyEntity();
        m.setEmployeeId(employeeId);
        m.setStatYear(statYear);
        m.setStatMonth(statMonth);
        m.setShouldDays(agg.shouldDays());
        m.setAttendDays(agg.attendDays());
        m.setLateCount(agg.lateCount());
        m.setLateMinutes(agg.lateMinutes());
        m.setEarlyCount(agg.earlyCount());
        m.setEarlyMinutes(agg.earlyMinutes());
        m.setMissCardCount(agg.missCardCount());
        m.setAbsentDays(agg.absentDays());
        m.setLeaveDays(agg.leaveDays());
        m.setOvertimeCount(Math.toIntExact(overtimeCount));
        m.setPersonalLeaveMinutes(agg.personalLeaveMinutes());
        m.setPersonalLeaveDays(agg.personalLeaveDays());
        m.setSickLeaveMinutes(agg.sickLeaveMinutes());
        m.setSickLeaveDays(agg.sickLeaveDays());
        m.setLeaveMinutes(agg.leaveMinutes());
        m.setOvertimeMinutes(overtimeMinutes);
        m.setTripMinutes(agg.tripMinutes());
        m.setLeaveBreakdown(OaJsonb.write(agg.leaveBreakdown()));
        return m;
    }

    /** 假期余额授予额度行 (新增/编辑共用; remark 空折 null, 整天粒度见 V113) */
    public AttendanceLeaveBalanceEntity leaveBalance(Long employeeId, int leaveTypeCode,
            int statYear, int grantedDays, String remark) {
        AttendanceLeaveBalanceEntity b = new AttendanceLeaveBalanceEntity();
        b.setEmployeeId(employeeId);
        b.setLeaveType(leaveTypeCode);
        b.setStatYear(statYear);
        b.setGrantedDays(grantedDays);
        b.setGrantedDaysNew(BigDecimal.valueOf(grantedDays));
        b.setRemark(OaTexts.blankToNull(OaTexts.trim(OaTexts.text(remark))));
        return b;
    }

    /**
     * 日级调整事实行 (V242 刀 E, append-only; reason 已由四闸闸非空)。
     * derivedStatus = 落行时的原派生值快照 (当日 hros_att_daily.status, 可空 = 当日无日结行),
     * 只作留痕展示不参与重算。
     */
    public AttendanceDailyAdjustEntity dailyAdjust(Long employeeId, LocalDate workDate,
            AttendanceAdjustValueEnum value, Integer derivedStatus, String reason, int source) {
        AttendanceDailyAdjustEntity a = new AttendanceDailyAdjustEntity();
        a.setEmployeeId(employeeId);
        a.setWorkDate(workDate);
        a.setAdjustValue(value.code());
        a.setDerivedStatus(derivedStatus);
        a.setReason(OaTexts.trim(reason));
        a.setSource(source);
        return a;
    }

    /** 补卡配置值域闸 (G11): 负值拒, null/0 各有语义 (跟随全局 / 不限) */
    private static void requireNonNegative(Integer monthlyLimit, Integer days) {
        if ((monthlyLimit != null && monthlyLimit < 0) || (days != null && days < 0)) {
            throw AttendanceErrorCode.GROUP_PATCH_CARD_INVALID.of();
        }
    }

    /** 适用打卡点 id 集 JSON (V298 窄更新与 save 同闸单源; 空集 = "[]" 跟随全局) */
    public String cardPointIdsJson(List<String> rawIds) {
        return OaJsonb.write(idSnapshot(rawIds));
    }

    /** 可自选班次 id 集 JSON (V486; 空集 = 全部工作班可选) */
    public String selfShiftIdsJson(List<String> rawIds) { return OaJsonb.write(idSnapshot(rawIds)); }

    /** scope 快照列落值 (数字校验同 idSet, 出 JSON 字符串数组保 Jackson 稳定) */
    private List<String> idSnapshot(List<String> rawIds) {
        List<String> out = new ArrayList<>();
        for (Long id : idSet(rawIds)) {
            out.add(String.valueOf(id));
        }
        return out;
    }
}
