package com.jc.oa.hros.checkin.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.hros.attendance.service.AttendanceCheckinQuery;
import com.jc.oa.hros.checkin.CheckinConstants;
import com.jc.oa.hros.checkin.CheckinErrorCode;
import com.jc.oa.hros.checkin.dto.CheckinCardPointView;
import com.jc.oa.hros.checkin.dto.CheckinSelfView;
import com.jc.oa.hros.checkin.dto.CheckinShiftView;
import com.jc.oa.hros.checkin.dto.CheckinTodayView;
import com.jc.oa.hros.checkin.entity.CheckinFaceEntity;
import com.jc.oa.hros.checkin.entity.CheckinRecordEntity;
import com.jc.oa.hros.checkin.mapper.CheckinConfigRefMapper;
import com.jc.oa.hros.checkin.mapper.CheckinFaceMapper;
import com.jc.oa.hros.checkin.mapper.CheckinRecordMapper;
import com.jc.oa.hros.checkin.mapping.CheckinMapping;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 打卡读服务: 自助身份闸 + 总览行 + 判定所需的库侧上下文 (点位台账 / 上次设备 / 同点人数 / 底片)。
 *
 * <p>身份只认会话 (禁前端传员工 id, 照 AttendanceQueryService.selfEmployeeRow 先例);
 * 考勤联动 (身份投影/班次锚/点位台账/免卡段) 全走考勤窄窗口 {@link AttendanceCheckinQuery}
 * (窗口返回自有 record, 期2 包A 数据面收口后本域零考勤实体/mapper import; FACADE_ALLOWLIST 登记)。</p>
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class CheckinQueryService {


    private final CheckinRecordMapper recordMapper;
    private final CheckinFaceMapper faceMapper;
    private final AttendanceCheckinQuery attendanceCheckinQuery;
    private final CheckinConfigRefMapper configRefMapper;

    /** 打卡需拍照开关 (sys_config 窄读, 缺行/非 false 回落 true; 写端点在 system 域) */
    public boolean photoRequired() {
        return !CheckinConstants.CONFIG_FALSE.equals(
                configRefMapper.valueByKey(CheckinConstants.CHECKIN_PHOTO_REQUIRED_KEY));
    }

    /** 打卡需活体开关 (sys_config 窄读, 缺行/非 false 回落 true; 关=采集跳过活体段, V309) */
    public boolean livenessRequired() {
        return !CheckinConstants.CONFIG_FALSE.equals(
                configRefMapper.valueByKey(CheckinConstants.CHECKIN_LIVENESS_REQUIRED_KEY));
    }

    /** 打卡定位方式 (sys_config 窄读, 缺行/脏值回落 amap; 写端点在 system 域) */
    public String locationProvider() {
        return CheckinConstants.LOCATION_PROVIDER_SYSTEM.equals(
                configRefMapper.valueByKey(CheckinConstants.CHECKIN_LOCATION_PROVIDER_KEY))
                ? CheckinConstants.LOCATION_PROVIDER_SYSTEM : CheckinConstants.LOCATION_PROVIDER_AMAP;
    }

    /**
     * 会话反查员工身份行: 未绑定 CHK-1006, 离职 (work_status 越在职域) CHK-1007。
     * 读面与写面共用同一条身份闸 —— 没有员工身份就不能打卡, 也看不到自己的打卡记录。
     */
    public AttendanceCheckinQuery.EmployeeIdentityRow selfEmployeeRow() {
        Long me = ActorUtils.idOrNull();
        AttendanceCheckinQuery.EmployeeIdentityRow row = CheckinErrorCode.SELF_NOT_BOUND.require(
                me == null ? null : attendanceCheckinQuery.identityOfSysUser(me));
        if (row.workStatus() < CheckinConstants.EMPLOYEE_ON_DUTY_MIN
                || row.workStatus() > CheckinConstants.EMPLOYEE_ON_DUTY_MAX) {
            throw CheckinErrorCode.EMPLOYEE_NOT_ON_DUTY.of();
        }
        return row;
    }

    /** 打卡页总览: 服务端时钟 + 归属日 + 今日班次锚 + 当日请假免卡段 (V222 G3 提示用) + 底片是否就绪 + 点位台账 + 本人今日记录 */
    public CheckinSelfView selfOverview() {
        AttendanceCheckinQuery.EmployeeIdentityRow row = selfEmployeeRow();
        List<CheckinCardPointView> points = cardPointsOf(row.employeeId()).stream()
                .map(CheckinMapping::cardPointView).toList();
        AttendanceCheckinQuery.ShiftAnchor anchor =
                attendanceCheckinQuery.shiftAnchorOf(row.employeeId(), OaTime.today());
        // 班中假窗时刻 (V281 圆钮返岗卡): 带班次锚走 freeOf, 休息日/未挂组无锚回落半日档
        boolean hasStages = anchor != null && !anchor.stages().isEmpty();
        LocalTime workStart = hasStages ? LocalTime.parse(anchor.stages().get(0).start()) : null;
        LocalTime workEnd = hasStages
                ? LocalTime.parse(anchor.stages().get(anchor.stages().size() - 1).end())
                : null;
        var free =
                attendanceCheckinQuery.leaveFreeOf(row.sysUserId(), OaTime.today(), workStart, workEnd);
        AttendanceCheckinQuery.SelfShiftState selfShift =
                attendanceCheckinQuery.selfShiftState(row.employeeId(), OaTime.today());
        return new CheckinSelfView(OaTime.DATE_TIME.format(OaTime.now()),
                OaTime.DATE.format(OaTime.today()), CheckinMapping.shiftView(anchor),
                free.slot(), free.from() == null ? null : free.from().toString(),
                free.to() == null ? null : free.to().toString(),
                faceOf(row.employeeId()) != null, photoRequired(), locationProvider(),
                points, todayViews(row.employeeId()), selfShift.attendanceType(),
                selfShift.selfEditable(), selfShift.selfSelected(), selfShift.selfShiftId(),
                CheckinMapping.selfShiftOptions(selfShift.selfShiftOptions()));
    }

    /** 今日班次锚 (窗口三步合成收编, 与日结同源 shiftFor): 未挂组/组已删 = null; 锚缺/休息班 = restDay 灰条 */
    public CheckinShiftView shiftOfToday(long employeeId) {
        return CheckinMapping.shiftView(
                attendanceCheckinQuery.shiftAnchorOf(employeeId, OaTime.today()));
    }

    /** 员工适用打卡点 (V298 组绑定集过滤; 未配回落全局; 窗口单源读) */
    public List<AttendanceCheckinQuery.CardPointRow> cardPointsOf(long employeeId) {
        return attendanceCheckinQuery.cardPointsOf(employeeId);
    }

    /** 员工适用打卡 WiFi (V298 随适用点集过滤; 窗口单源读, App WiFi 判定用) */
    public List<AttendanceCheckinQuery.CardWifiRow> cardWifisOf(long employeeId) {
        return attendanceCheckinQuery.cardWifisOf(employeeId);
    }

    /** 今日自助选班状态 (排班制空日/本人自选/锁定; 打卡前必须先选班闸消费) */
    public AttendanceCheckinQuery.SelfShiftState selfShiftStateToday(long employeeId) {
        return attendanceCheckinQuery.selfShiftState(employeeId, OaTime.today());
    }

    /** 是否已挂考勤组 (G5 未分组拒打卡前置闸) */
    public boolean grouped(long employeeId) {
        return attendanceCheckinQuery.grouped(employeeId);
    }

    /** 本人今日记录 (归属日单源 = OaTime.today; 升序 = 上班在前) */
    public List<CheckinRecordEntity> todayRecords(long employeeId) {
        return recordMapper.selectList(Wrappers.<CheckinRecordEntity>lambdaQuery()
                .eq(CheckinRecordEntity::getEmployeeId, employeeId)
                .eq(CheckinRecordEntity::getWorkDate, OaTime.today())
                .orderByAsc(CheckinRecordEntity::getCheckinTime)
                .orderByAsc(CheckinRecordEntity::getId));
    }

    /** 本人上一条记录 (换设备比对的上次指纹来源; 无历史 = null) */
    public CheckinRecordEntity lastRecord(long employeeId) {
        return recordMapper.selectOne(Wrappers.<CheckinRecordEntity>lambdaQuery()
                .eq(CheckinRecordEntity::getEmployeeId, employeeId)
                .orderByDesc(CheckinRecordEntity::getCheckinTime)
                .orderByDesc(CheckinRecordEntity::getId)
                .last(OaConstants.SQL_LIMIT_ONE));
    }

    /**
     * 同点位窗口 [since, until] 内的他人员工数 (去重, 不含本人): 达到阈值 = 代打聚集信号。
     * 只取 employee_id 一列 (60 秒窗口量级小, 无需 SQL 聚合); 上界 until 防拨钟测试未来记录计入。
     */
    public long crowdCount(Long cardPointId, LocalDateTime since, LocalDateTime until, long employeeId) {
        if (cardPointId == null) {
            return 0L;
        }
        List<CheckinRecordEntity> rows = recordMapper.selectList(Wrappers.<CheckinRecordEntity>lambdaQuery()
                .select(CheckinRecordEntity::getEmployeeId)
                .eq(CheckinRecordEntity::getCardPointId, cardPointId)
                .ge(CheckinRecordEntity::getCheckinTime, since)
                .le(CheckinRecordEntity::getCheckinTime, until)
                .ne(CheckinRecordEntity::getEmployeeId, employeeId));
        return rows.stream().map(CheckinRecordEntity::getEmployeeId).distinct().count();
    }

    /** 员工在用底片 (partial unique 兜底唯一; 无底片 = null) */
    public CheckinFaceEntity faceOf(long employeeId) {
        return faceMapper.selectOne(Wrappers.<CheckinFaceEntity>lambdaQuery()
                .eq(CheckinFaceEntity::getEmployeeId, employeeId)
                .last(OaConstants.SQL_LIMIT_ONE));
    }

    private List<CheckinTodayView> todayViews(long employeeId) {
        Map<Long, String> pointNames = cardPointsOf(employeeId).stream().collect(Collectors.toMap(
                AttendanceCheckinQuery.CardPointRow::id, AttendanceCheckinQuery.CardPointRow::name,
                (a, b) -> a));
        return todayRecords(employeeId).stream()
                .map(record -> CheckinMapping.todayView(record, pointNames)).toList();
    }
}
