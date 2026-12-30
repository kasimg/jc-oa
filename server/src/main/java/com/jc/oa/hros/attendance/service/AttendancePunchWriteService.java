package com.jc.oa.hros.attendance.service;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.dto.AttendancePunchRecordRequest;
import com.jc.oa.hros.attendance.dto.AttendancePunchView;
import com.jc.oa.hros.attendance.dto.AttendanceSimulatePunchRequest;
import com.jc.oa.hros.attendance.dto.AttendanceSelfPunchRequest;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMemberEntity;
import com.jc.oa.hros.attendance.entity.AttendancePunchEntity;
import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import com.jc.oa.hros.attendance.enums.AttendancePunchSourceEnum;
import com.jc.oa.hros.attendance.enums.AttendancePunchTypeEnum;
import com.jc.oa.hros.attendance.factory.AttendanceFactory;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendancePunchMapper;
import com.jc.oa.hros.attendance.mapping.AttendanceMapping;
import com.jc.oa.hros.attendance.util.AttendanceStageUtils;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 打卡写服务 (V144 刀1 扩卡方式): 来源 1管理端补录 / 2门户自助 / 3地点 / 4WiFi
 * (AttendancePunchSourceEnum; 5补卡审批走 writeBackPatchCard, 6App人脸走 mirrorFromAppFace;
 *  硬件考勤机/企微/钉钉三族仍复刻排除, attendance.md §6)。
 * 口径:
 * ① punchedAt 空 = 服务端当前时刻 (OaTime.now 单点), 传值走 Factory ATT-1022 严格格式闸;
 * ② 同员工同刻重复卡显式拒 (ATT-1020) —— 不静默幂等吞写 (差异④, 避免「打上了」错觉);
 * ②b 门户自助打卡另有间隔闸 ATT-1105 (缺陷 F12, {@link AttendancePunchIntervalValidator}, 阈值与
 *    App 打卡同源 oa.checkin.punch-interval-sec; 补录/补卡回写/App 镜像不挂);
 * ③ 未挂组拒打卡 (G5 企微口径, 门户自助与 App 双侧; 管理补录同闸), group_id 仅落打卡时刻在册组快照 (可空);
 *    管理补录/模拟打卡校验班次可打卡时段 (card_start~card_end, 止≤起 = 次日语义, 越窗 ATT-1050),
 *    门户自助不设时段闸 (G6 企微口径: 时段外照落流水, 异常交日结); 班次锚 =
 *    当天班次 (2026-11-01 缺陷 F3: 排班取当天排班、固定取日历, 无班退组挂接班次) 同日结;
 * ④ work_date 由 punchedAt 归属日物化 (G4: 04:00 前下班卡归前一天), 禁前端传 (红线 8b); stage_no 1~3 (ATT-1051)。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AttendancePunchWriteService {

    private final AttendancePunchMapper punchMapper;
    private final AttendanceQueryService queryService;
    private final AttendanceCalendarService calendarService;
    private final AttendanceMonthLockValidator monthLock;
    private final AttendancePunchGroupValidator punchGroupValidator;
    private final AttendancePunchIntervalValidator punchIntervalValidator;
    private final AttendanceFactory factory;

    /** 补录打卡 (管理面): 员工存在闸 → 无组闸 → 同刻重复闸 → 可打卡时段闸 → 落流水; 回显流水行 */
    @Transactional
    public AttendancePunchView record(AttendancePunchRecordRequest req) {
        Long employeeId = OrgIdUtils.parseOrNull(req.employeeId());
        Map<Long, AttendanceEmployeeRefMapper.EmployeeRow> employees = employeeRows();
        AttendanceEmployeeRefMapper.EmployeeRow employee =
                AttendanceErrorCode.EMPLOYEE_NOT_FOUND.require(employeeId == null ? null
                        : employees.get(employeeId));
        // 无组闸 (2026-11-05 F-D7): 口述规则「未分组拒打卡」收编管理补录口, 外置 Validator
        punchGroupValidator.requireGrouped(employee.employeeId(), employee.empName());
        LocalDateTime punchedAt = factory.optionalDateTime(req.punchedAt());
        LocalDateTime effective = punchedAt == null ? OaTime.now() : punchedAt;
        // 封账锁 (2026-11-01 缺陷 F6): 补录命中已确认月即拒 (管理端动作, 无回写豁免)
        monthLock.requireOpen(employee.employeeId(), employee.empName(),
                effective.toLocalDate(), effective.toLocalDate());
        return recordResolved(employee, req.punchType(), effective,
                AttendancePunchSourceEnum.ADMIN, req.stageNo(), null, null, true, false);
    }

    /**
     * 门户自助打卡 (V112, V144 扩卡方式): 身份行由 AttendanceQueryService.selfEmployeeRow
     * 从会话反查 (禁前端传员工 id, 未绑定 ATT-1040), 时刻恒服务端时钟 (自助不开放补录历史时刻)。
     * 来源按选择折算: 带地点 id = 地点打卡 / 带 WiFi id = WiFi打卡 / 都不带 = 自助;
     * 班段按当前时刻落在哪段窗口推 (时刻早于一段止 = 一段 … 否则末段)。
     */
    @Transactional
    public AttendancePunchView recordSelf(AttendanceSelfPunchRequest req) {
        Long pointId = OrgIdUtils.parseOrNull(req.cardPointId());
        Long wifiId = OrgIdUtils.parseOrNull(req.cardWifiId());
        if (req.cardPointId() != null && pointId == null) {
            throw AttendanceErrorCode.CARD_POINT_NOT_FOUND.of();
        }
        if (req.cardWifiId() != null && wifiId == null) {
            throw AttendanceErrorCode.CARD_WIFI_NOT_FOUND.of();
        }
        AttendancePunchSourceEnum source = pointId != null ? AttendancePunchSourceEnum.POINT
                : wifiId != null ? AttendancePunchSourceEnum.WIFI : AttendancePunchSourceEnum.SELF;
        AttendanceEmployeeRefMapper.EmployeeRow employee = queryService.selfEmployeeRow();
        // 未挂组拒 (G5 企微口径收编): 无组无班次锚, 打卡只产脏流水; 与 App 链同口径
        punchGroupValidator.requireGrouped(employee.employeeId(), employee.empName());
        return recordResolved(employee, req.punchType(), OaTime.now(),
                source, null, pointId, wifiId, false, true);
    }

    /**
     * 闸链单源: 同刻重复闸 (ATT-1020) → 间隔闸 (ATT-1105, 仅自助 enforceInterval) →
     * 挂组快照 + 班次可打卡时段闸 (ATT-1050, 仅管理面/模拟口) →
     * 班段推导 (自助) 或落位 (补录) → Factory 值域闸造行 → 落流水回显。
     * cardWindowEnforced=false 时不做时段闸 (G6 企微口径: 自助/App 时段外照落流水, 异常交日结)。
     */
    private AttendancePunchView recordResolved(AttendanceEmployeeRefMapper.EmployeeRow employee,
            Integer punchType, LocalDateTime punchedAt, AttendancePunchSourceEnum source,
            Integer stageNo, Long cardPointId, Long cardWifiId, boolean cardWindowEnforced,
            boolean enforceInterval) {
        Long employeeId = employee.employeeId();
        if (queryService.punchExists(employeeId, punchedAt)) {
            throw AttendanceErrorCode.PUNCH_DUPLICATE.of();
        }
        if (enforceInterval) {
            punchIntervalValidator.requireInterval(employeeId, punchedAt);
        }
        AttendanceGroupMemberEntity member = queryService.memberOfEmployee(employeeId);
        Long groupIdSnapshot = member == null ? null : member.getGroupId();
        AttendanceShiftEntity shift = groupIdSnapshot == null ? null
                : calendarService.punchShiftFor(queryService.findGroupOrNull(groupIdSnapshot),
                        employeeId, punchedAt.toLocalDate());
        if (cardWindowEnforced && shift != null
                && !AttendanceStageUtils.inCardWindow(shift, punchedAt.toLocalTime())) {
            // 提示时刻截到秒 (F10): 服务端时钟带纳秒, 原样 toString 出「08:00:00.123456789」
            throw AttendanceErrorCode.PUNCH_OUT_OF_WINDOW.of(
                    punchedAt.toLocalTime().truncatedTo(ChronoUnit.SECONDS).toString(),
                    AttendanceStageUtils.windows(shift).isEmpty() ? AttendanceConstants.CARD_WINDOW_DEFAULT_START
                            : textOf(shift, true),
                    textOf(shift, false));
        }
        AttendancePunchEntity punch = factory.punch(employeeId, punchType, punchedAt,
                groupIdSnapshot, source.code(),
                stageNo != null ? stageNo : deriveStage(shift, punchedAt), cardPointId, cardWifiId);
        punchMapper.insert(punch);
        return AttendanceMapping.punchView(punch, employee.empName());
    }

    /** 可打卡时段边界词面 (前边界/后边界; 班次缺列折常量默认) */
    private String textOf(AttendanceShiftEntity shift, boolean start) {
        return start ? shift.getCardStart().toString() : shift.getCardEnd().toString();
    }

    /** 自助打卡班段推导: 当前时刻所在段 (单源 AttendanceStageUtils.stageNoAt); 无锚折 1 */
    private int deriveStage(AttendanceShiftEntity shift, LocalDateTime punchedAt) {
        return AttendanceStageUtils.stageNoAt(AttendanceStageUtils.windows(shift),
                punchedAt.toLocalTime());
    }

    /**
     * 打卡模拟口 (V218, 系统管理「打卡模拟」页签): 闸链同管理端补录 —— 员工存在 (ATT-1010) /
     * 封账月 (ATT-1082) / 同刻重复 (ATT-1020) / 可打卡时段 (ATT-1050), 仅 source 折 7=模拟
     * (可被 /simulate/cleanup 一键逻辑删); 班段按时刻所在段窗口自动推 (同自助口径)。
     */
    @Transactional
    public AttendancePunchView simulate(AttendanceSimulatePunchRequest req) {
        Long employeeId = OrgIdUtils.parseOrNull(req.employeeId());
        Map<Long, AttendanceEmployeeRefMapper.EmployeeRow> employees = employeeRows();
        AttendanceEmployeeRefMapper.EmployeeRow employee =
                AttendanceErrorCode.EMPLOYEE_NOT_FOUND.require(employeeId == null ? null
                        : employees.get(employeeId));
        LocalDateTime punchedAt = factory.optionalDateTime(req.punchedAt());
        LocalDateTime effective = punchedAt == null ? OaTime.now() : punchedAt;
        monthLock.requireOpen(employee.employeeId(), employee.empName(),
                effective.toLocalDate(), effective.toLocalDate());
        AttendancePunchView view = recordResolved(employee, req.punchType(), effective,
                AttendancePunchSourceEnum.SIMULATED, null, null, null, true, false);
        log.info(AttendanceConstants.LOG_SIM_PUNCH, employee.empName(),
                AttendancePunchTypeEnum.textOf(req.punchType()), effective);
        return view;
    }

    /**
     * 审批回写补卡口 (V145 刀2, attendance 包内服务间调用): 补卡审批通过后由回写监听器
     * 调入 —— 不走 HTTP, 无会话; 同刻重复闸保留 (幂等兜底), 不做可打卡时段闸 (补卡本来就是
     * 修「没打到卡」的行政动作, 补历史时刻是它的本职); 人名从员工全量行反查。
     */
    @Transactional
    public void writeBackPatchCard(Long employeeId, Integer punchType, LocalDateTime punchedAt,
            Integer stageNo) {
        if (queryService.punchExists(employeeId, punchedAt)) {
            log.info(AttendanceConstants.LOG_PATCH_CARD_DUP, employeeId, punchedAt);
            return;
        }
        Map<Long, AttendanceEmployeeRefMapper.EmployeeRow> employees = employeeRows();
        AttendanceEmployeeRefMapper.EmployeeRow employee = employees.get(employeeId);
        AttendanceGroupMemberEntity member = queryService.memberOfEmployee(employeeId);
        Long groupIdSnapshot = member == null ? null : member.getGroupId();
        AttendancePunchEntity punch = factory.punch(employeeId, punchType, punchedAt,
                groupIdSnapshot, AttendanceConstants.PUNCH_SOURCE_PATCH_CARD,
                stageNo == null ? AttendanceConstants.STAGE_MIN : stageNo, null, null);
        punchMapper.insert(punch);
        log.info(AttendanceConstants.LOG_PATCH_CARD_INSERTED, employeeId, punchedAt,
                groupIdSnapshot);
        if (employee == null) {
            log.warn(AttendanceConstants.LOG_PATCH_CARD_NAME_MISSING, employeeId);
        }
    }

    /**
     * App 人脸打卡镜像口 (V186, attendance 包内服务间调用): checkin 域判定通过后由
     * CheckinWriteService 在同一事务调入 —— 不走 HTTP, 无会话。App 侧不传班段, 按
     * 打卡时刻所在段窗口推 (deriveStage 同自助口径); 同刻重复幂等跳过 (checkin 侧已有
     * 打卡间隔闸, 此处仅并发兜底, 口径同补卡回写); 不做可打卡时段闸 —— 企微口径:
     * 时段外打卡照落流水, 异常与否交给日结判定。punchType 与本域 AttendancePunchTypeEnum 同码。
     */
    @Transactional
    public void mirrorFromAppFace(long employeeId, Integer punchType, LocalDateTime punchedAt,
            Long cardPointId) {
        if (queryService.punchExists(employeeId, punchedAt)) {
            log.info(AttendanceConstants.LOG_APP_FACE_DUP, employeeId, punchedAt);
            return;
        }
        AttendanceGroupMemberEntity member = queryService.memberOfEmployee(employeeId);
        Long groupIdSnapshot = member == null ? null : member.getGroupId();
        AttendanceShiftEntity shift = groupIdSnapshot == null ? null
                : calendarService.punchShiftFor(queryService.findGroupOrNull(groupIdSnapshot),
                        employeeId, punchedAt.toLocalDate());
        AttendancePunchEntity punch = factory.punch(employeeId, punchType, punchedAt,
                groupIdSnapshot, AttendancePunchSourceEnum.APP_FACE.code(),
                deriveStage(shift, punchedAt), cardPointId, null);
        punchMapper.insert(punch);
        log.info(AttendanceConstants.LOG_APP_FACE_MIRRORED, employeeId,
                AttendancePunchTypeEnum.textOf(punchType), groupIdSnapshot);
    }

    /** 维表反查本地拼 Map (ArchUnit 零 Map 出参: 跨服务只走 allEmployeeRows List) */
    private Map<Long, AttendanceEmployeeRefMapper.EmployeeRow> employeeRows() {
        return queryService.allEmployeeRows().stream().collect(Collectors.toMap(
                AttendanceEmployeeRefMapper.EmployeeRow::employeeId, row -> row, (a, b) -> a));
    }
}
