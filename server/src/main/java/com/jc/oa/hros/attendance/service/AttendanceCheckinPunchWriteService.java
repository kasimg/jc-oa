package com.jc.oa.hros.attendance.service;

import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * App 人脸打卡镜像写窗口 (数据域清欠期④ 包B 打卡联动窗口, 2026-11-07): checkin 域考勤联动
 * 的窄写口 —— 只暴露 CheckinWriteService 通过卡同事务镜像实际消费的
 * {@link AttendancePunchWriteService#mirrorFromAppFace} (source=6, V186 联动刀), 纯委托不改语义。
 * @Transactional 默认传播 (REQUIRED): CheckinWriteService.punch 的事务内调入即并入同事务,
 * 「同事务强一致」相位不变 —— 镜像失败随打卡事务一并回滚。
 * 读侧联动走 {@link AttendanceCheckinQuery} (只读, 防写服务混入读口)。
 */
@Service
@RequiredArgsConstructor
public class AttendanceCheckinPunchWriteService {

    private final AttendancePunchWriteService punchWriteService;
    private final AttendanceSelfScheduleWriteService selfScheduleWriteService;

    /**
     * App 人脸打卡镜像口 (V186): checkin 域判定通过后同一事务调入 —— 不走 HTTP, 无会话;
     * 班段按打卡时刻所在段窗口推, 同刻重复幂等跳过, 不做可打卡时段闸 (企微口径, 异常交日结判定)。
     */
    @Transactional
    public void mirrorFromAppFace(long employeeId, Integer punchType, LocalDateTime punchedAt,
            Long cardPointId) {
        punchWriteService.mirrorFromAppFace(employeeId, punchType, punchedAt, cardPointId);
    }

    /** App 自助选班/清空当天班次 (排班制空日): 同事务委托考勤域自选写服务 (source=4) */
    @Transactional
    public void selectTodayShift(long employeeId, String rawShiftId) {
        selfScheduleWriteService.selectTodayShift(employeeId, rawShiftId);
    }
}
