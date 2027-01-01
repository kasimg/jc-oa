package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.attendance.AttendanceScheduleConstants;
import com.jc.oa.hros.attendance.entity.AttendanceCardPointEntity;
import com.jc.oa.hros.attendance.entity.AttendancePunchEntity;
import com.jc.oa.hros.attendance.entity.AttendanceScheduleEntity;
import com.jc.oa.hros.attendance.entity.AttendanceCardWifiEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import com.jc.oa.hros.attendance.enums.AttendanceShiftTypeEnum;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendancePunchMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceScheduleMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceCardPointMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceCardWifiMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceShiftMapper;
import com.jc.oa.hros.attendance.service.support.AttendanceEmployeeSource;
import com.jc.oa.hros.attendance.util.AttendanceLeaveUtils;
import com.jc.oa.hros.attendance.util.AttendanceStageUtils;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * checkin 联动只读窗口 (数据域清欠期④ 包B 打卡联动窗口, 2026-11-07; 期2 包A 数据面收口):
 * checkin 域考勤联动的唯一读口 —— 消费方只见本类嵌套 record, 不再 import 考勤实体/mapper/util/enum。
 * 合成与判定照原链纯搬迁不改语义: 员工身份 {@link AttendanceEmployeeSource#findBySysUserId}
 * (保留合并人事离职窗口口径); 组/班次锚 = 挂组行 {@link AttendanceQueryService#memberOfEmployee}
 * → 单行组 {@link AttendanceQueryService#findGroupOrNull} → 班次锚
 * {@link AttendanceCalendarService#shiftFor} (与日结判定同源, V186); 打卡点台账单源读
 * (id 升序, 已删行由 @TableLogic 排除, 不另建 CheckinCardPointRefMapper —— 同一读口径只留一处);
 * 免卡段委托 {@link AttendanceLeaveDurationQuery#leaveFreeSlotOf}。只读, 禁写 ——
 * 写侧联动走 {@link AttendanceCheckinPunchWriteService}。
 */
@Service
@RequiredArgsConstructor
public class AttendanceCheckinQuery {

    private final AttendanceQueryService queryService;
    private final AttendanceCalendarService calendarService;
    private final AttendanceEmployeeSource employeeSource;
    private final AttendanceCardPointMapper cardPointMapper;
    private final AttendanceCardWifiMapper cardWifiMapper;
    private final AttendanceLeaveDurationQuery leaveDurationQuery;
    private final AttendanceScheduleMapper scheduleMapper;
    private final AttendancePunchMapper punchMapper;
    private final AttendancePeriodService periodService;
    private final AttendanceGroupMonthQueryService groupMonthQueryService;
    private final AttendanceShiftMapper shiftMapper;

    /** 员工身份行 (checkin 自助闸消费; 未绑定 = null 由消费方 require; V303 扩姓名供可疑卡通知) */
    public record EmployeeIdentityRow(long employeeId, int workStatus, Long sysUserId, String employeeName) {
    }

    /** 单段窗口 (段序 + 起 + 止词面; V220 起恒单窗口, 段序恒 1) */
    public record StageWindow(int no, String start, String end) {
    }

    /**
     * 今日班次锚 (组已删/未挂组 = 方法返回 null; 有组无班次 = restDay 灰条形态
     * (name/shiftType/窗口/宽限/卡段全 null 空表); 休息班 restDay=true 班名词面保留)。
     * 时刻已词面化 (HH:mm, 空列折空串) —— 原 CheckinMapping 词面转换搬入窗口保卡保真。
     */
    public record ShiftAnchor(String name, Integer shiftType, boolean restDay,
            List<StageWindow> stages, Integer graceMinutes, String cardStart,
            String cardEnd) {
    }

    /** 自助选班可选项 (排班制组配置过滤后的工作班; span 为连写时段词面) */
    public record SelfShiftOption(Long id, String name, String span) {
    }

    /** 自助选班状态 (排班制组当天空/本人自选可改选; 已有人工排班/休息班/封账/已有打卡流水 = 不可编辑) */
    public record SelfShiftState(boolean scheduledGroup, Integer attendanceType, boolean blank,
            boolean selfSelected, Long selfShiftId, boolean selfEditable,
            List<SelfShiftOption> selfShiftOptions) {
    }

    /** 打卡点行 (checkin 判定/就近选择/总览拼名消费六列) */
    public record CardPointRow(Long id, String name, String addressName, Integer cardRangeM,
            BigDecimal longitude, BigDecimal latitude) {
    }

    /** 打卡 WiFi 行 (checkin WiFi 匹配消费三列; V297 一地点多 WiFi) */
    public record CardWifiRow(Long cardPointId, String ssid, String mac) {
    }

    /**
     * 自助选班状态: 排班制组当天无有效排班行 = 空 (可自选), 或有效行为本人自选 (source=4)
     * 且当天无考勤打卡流水 = 可改选/清空; 保密区排班制组周期封账 = 不可编辑; 其他一律不可编辑。
     */
    @Transactional(readOnly = true)
    public SelfShiftState selfShiftState(Long employeeId, LocalDate date) {
        var member = queryService.memberOfEmployee(employeeId);
        if (member == null) {
            return new SelfShiftState(false, null, false, false, null, false, List.of());
        }
        AttendanceGroupEntity group = queryService.findGroupOrNull(member.getGroupId());
        if (group == null) {
            return new SelfShiftState(false, null, false, false, null, false, List.of());
        }
        boolean scheduled = Integer.valueOf(
                com.jc.oa.hros.attendance.enums.AttendanceGroupTypeEnum.SCHEDULED.code())
                .equals(group.getAttendanceType());
        if (!scheduled) {
            return new SelfShiftState(false, group.getAttendanceType(), false, false, null, false,
                    List.of());
        }
        AttendanceScheduleEntity row = scheduleMapper.selectOne(
                Wrappers.<AttendanceScheduleEntity>lambdaQuery()
                        .eq(AttendanceScheduleEntity::getEmployeeId, employeeId)
                        .eq(AttendanceScheduleEntity::getWorkDate, date)
                        .last(OaConstants.SQL_LIMIT_ONE));
        boolean selfSelected = row != null && Integer.valueOf(
                AttendanceScheduleConstants.SOURCE_SELF).equals(row.getSource());
        YearMonth label = periodService.labelOfDate(group, date);
        boolean sealed = periodService.isSpecialGroup(group)
                && groupMonthQueryService.isSealed(group.getId(), label.getYear(),
                        label.getMonthValue());
        long punches = punchMapper.selectCount(Wrappers.<AttendancePunchEntity>lambdaQuery()
                .eq(AttendancePunchEntity::getEmployeeId, employeeId)
                .eq(AttendancePunchEntity::getWorkDate, date));
        boolean editable = !sealed && punches == 0 && (row == null || selfSelected);
        return new SelfShiftState(true, group.getAttendanceType(), row == null, selfSelected,
                selfSelected ? row.getShiftId() : null, editable, selfShiftOptionsOf(group));
    }

    /** 组可自选班次候选: 配置空 = 全部未删工作班; 非空按配置集精确过滤 (配置全失效则空表, fail-closed) */
    private List<SelfShiftOption> selfShiftOptionsOf(AttendanceGroupEntity group) {
        List<String> raw = OaJsonb.readStrList(OaTexts.text(group.getSelfShiftIds()));
        Set<Long> allowed = new LinkedHashSet<>();
        for (String item : raw) {
            Long id = OrgIdUtils.parseOrNull(item);
            if (id != null) {
                allowed.add(id);
            }
        }
        boolean unrestricted = raw.isEmpty();
        return shiftMapper.selectList(Wrappers.<AttendanceShiftEntity>lambdaQuery()
                        .eq(AttendanceShiftEntity::getShiftType, AttendanceShiftTypeEnum.WORK.code())
                        .orderByAsc(AttendanceShiftEntity::getId)).stream()
                .filter(s -> unrestricted || allowed.contains(s.getId()))
                .map(s -> new SelfShiftOption(s.getId(), OaTexts.text(s.getName()),
                        AttendanceStageUtils.spanText(s)))
                .toList();
    }

    /** 员工身份读口 (EmployeeRow 投影; null = 未绑定, 绑定闸留消费方) */
    @Transactional(readOnly = true)
    public EmployeeIdentityRow identityOfSysUser(long sysUserId) {
        AttendanceEmployeeRefMapper.EmployeeRow row = employeeSource.findBySysUserId(sysUserId);
        return row == null ? null
                : new EmployeeIdentityRow(row.employeeId(), row.workStatus(), row.sysUserId(), row.empName());
    }

    /**
     * 员工×日期班次锚合成 (原 CheckinQueryService.shiftOfToday 三步合成收编):
     * 未挂组或组已删 = null; 有组无班次 (排班制无排班行/固定制非工作日) = 灰条形态
     * (卡段词面 null, 与实体分支的空串词面保持原接口差异); 休息班折 restDay=true
     * (AttendanceShiftTypeEnum 留在窗口内)。
     */
    @Transactional(readOnly = true)
    public ShiftAnchor shiftAnchorOf(Long employeeId, LocalDate date) {
        var member = queryService.memberOfEmployee(employeeId);
        if (member == null) {
            return null;
        }
        AttendanceGroupEntity group = queryService.findGroupOrNull(member.getGroupId());
        if (group == null) {
            return null;
        }
        AttendanceShiftEntity shift = calendarService.shiftFor(group, employeeId, date);
        if (shift == null) {
            return new ShiftAnchor(null, null, true, List.of(), null, null, null);
        }
        boolean restDay = Integer.valueOf(AttendanceShiftTypeEnum.REST.code())
                .equals(shift.getShiftType());
        List<StageWindow> stages = AttendanceStageUtils.windows(shift).stream()
                .map(w -> new StageWindow(w.no(), timeText(w.start()), timeText(w.end())))
                .toList();
        return new ShiftAnchor(shift.getName(), shift.getShiftType(), restDay, stages,
                shift.getGraceMinutes(), timeText(shift.getCardStart()),
                timeText(shift.getCardEnd()));
    }

    /** LocalTime → HH:mm 词面 (LocalTime.toString 秒为零时自省略, 越界折空; 原 CheckinMapping 同款) */
    private static String timeText(LocalTime time) {
        return time == null ? OaTexts.text(null) : time.toString();
    }

    /** 打卡点台账 (id 升序; 已删行由 @TableLogic 排除; 与日结/考勤读同一台账单源) */
    @Transactional(readOnly = true)
    public List<CardPointRow> cardPoints() {
        return cardPointMapper.selectList(Wrappers.<AttendanceCardPointEntity>lambdaQuery()
                        .orderByAsc(AttendanceCardPointEntity::getId)).stream()
                .map(p -> new CardPointRow(p.getId(), p.getName(), p.getAddressName(),
                        p.getCardRangeM(), p.getLongitude(), p.getLatitude()))
                .toList();
    }

    /** 打卡 WiFi 台账 (id 升序; 已删行由 @TableLogic 排除; 仅取已挂打卡点的行供 App WiFi 匹配, V297) */
    @Transactional(readOnly = true)
    public List<CardWifiRow> cardWifis() {
        return cardWifiMapper.selectList(Wrappers.<AttendanceCardWifiEntity>lambdaQuery()
                        .isNotNull(AttendanceCardWifiEntity::getCardPointId)
                        .orderByAsc(AttendanceCardWifiEntity::getId)).stream()
                .map(w -> new CardWifiRow(w.getCardPointId(), w.getSsid(), w.getMac()))
                .toList();
    }

    /** 员工适用打卡点 (V298: 所属组绑定集过滤; 未挂组/组删/未配 = 回落全局全量) */
    @Transactional(readOnly = true)
    public List<CardPointRow> cardPointsOf(Long employeeId) {
        Set<Long> bound = boundPointIdsOf(employeeId);
        List<CardPointRow> all = cardPoints();
        return bound == null ? all : all.stream().filter(p -> bound.contains(p.id())).toList();
    }

    /** 员工适用打卡 WiFi (V298: 随适用点集同步过滤, 防经未绑定地点 WiFi 绕过; 未配回落全局) */
    @Transactional(readOnly = true)
    public List<CardWifiRow> cardWifisOf(Long employeeId) {
        Set<Long> bound = boundPointIdsOf(employeeId);
        List<CardWifiRow> all = cardWifis();
        return bound == null ? all : all.stream().filter(w -> bound.contains(w.cardPointId())).toList();
    }

    /** 组绑定打卡点 id 集 (member→group→card_point_ids 解析; 未挂组/组删/null/空 = null 表回落全局) */
    private Set<Long> boundPointIdsOf(Long employeeId) {
        var member = queryService.memberOfEmployee(employeeId);
        if (member == null) {
            return null;
        }
        AttendanceGroupEntity group = queryService.findGroupOrNull(member.getGroupId());
        if (group == null) {
            return null;
        }
        Set<Long> ids = new LinkedHashSet<>();
        for (String raw : OaJsonb.readStrList(OaTexts.text(group.getCardPointIds()))) {
            Long id = OrgIdUtils.parseOrNull(raw);
            if (id != null) {
                ids.add(id);
            }
        }
        return ids.isEmpty() ? null : ids;
    }

    /** 归属日已批假免卡段 (V222 G3 提示用; 纯委托免卡段读口不改语义) */
    @Transactional(readOnly = true)
    public int leaveFreeSlotOf(Long sysUserId, LocalDate date) {
        return leaveDurationQuery.leaveFreeSlotOf(sysUserId, date);
    }

    /** 归属日已批假免卡段 + 小时假窗口 (V281 圆钮返岗卡; 带班次锚, 纯委托) */
    @Transactional(readOnly = true)
    public AttendanceLeaveUtils.LeaveFree leaveFreeOf(Long sysUserId, LocalDate date,
            LocalTime workStart, LocalTime workEnd) {
        return leaveDurationQuery.leaveFreeOf(sysUserId, date, workStart, workEnd);
    }

    /** 员工是否已挂考勤组 (G5 未分组拒打卡前置闸; 组已删视同未挂) */
    @Transactional(readOnly = true)
    public boolean grouped(Long employeeId) {
        var member = queryService.memberOfEmployee(employeeId);
        return member != null && queryService.findGroupOrNull(member.getGroupId()) != null;
    }
}
