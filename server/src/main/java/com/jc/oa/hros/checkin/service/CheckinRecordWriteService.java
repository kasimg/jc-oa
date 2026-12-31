package com.jc.oa.hros.checkin.service;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.attendance.service.AttendanceCheckinPunchWriteService;
import com.jc.oa.hros.attendance.service.AttendanceCheckinQuery;
import com.jc.oa.hros.checkin.CheckinConstants;
import com.jc.oa.hros.checkin.CheckinProps;
import com.jc.oa.hros.checkin.dto.CheckinJudgeInput;
import com.jc.oa.hros.checkin.dto.CheckinJudgeResult;
import com.jc.oa.hros.checkin.dto.CheckinSignalInput;
import com.jc.oa.hros.checkin.dto.CheckinVerdictView;
import com.jc.oa.hros.checkin.entity.CheckinRecordEntity;
import com.jc.oa.hros.checkin.enums.CheckinReasonEnum;
import com.jc.oa.hros.checkin.enums.CheckinTypeEnum;
import com.jc.oa.hros.checkin.factory.CheckinFactory;
import com.jc.oa.hros.checkin.mapper.CheckinRecordMapper;
import com.jc.oa.hros.checkin.mapping.CheckinMapping;
import com.jc.oa.hros.checkin.util.CheckinGeoUtils.GeoPoint;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 打卡落库短事务服务: 将判定、原因集重算、append-only 落行、通过卡镜像考勤流水
 * 与可疑卡通知收拢到独立 Spring 事务代理边界内，避免与落盘/外部人脸 HTTP 共用长事务。
 */
@Service
@RequiredArgsConstructor
public class CheckinRecordWriteService {

    private final CheckinQueryService queryService;
    private final CheckinRuleEngine ruleEngine;
    private final CheckinFactory factory;
    private final CheckinRecordMapper recordMapper;
    private final AttendanceCheckinPunchWriteService checkinPunchWrite;
    private final CheckinProps props;
    private final CheckinNotifier notifier;

    /**
     * 独立短事务落库: 判定 → 原因集追加重算 → recordMapper.insert → 同事务镜像/通知。
     * 任意异常均整体回滚, 由外层 CheckinWriteService.punch() 负责尽力清理本次落盘的孤儿照片。
     */
    @Transactional
    public CheckinVerdictView persist(AttendanceCheckinQuery.EmployeeIdentityRow row,
            CheckinSignalInput signal, CheckinTypeEnum type,
            CheckinCaptureService.Capture cap, String ip) {
        CheckinJudgeResult verdict = judge(row.employeeId(), signal, cap.exifGps());
        List<CheckinReasonEnum> reasons = new ArrayList<>(verdict.reasons());
        if (cap.faceExtra() != null) {
            reasons.add(cap.faceExtra());
        }
        if (cap.livenessExtra() != null) {
            reasons.add(cap.livenessExtra());
        }
        // 外勤必拍兜底 (judge 后才知出圈): 外勤标记 + 无存照 = 拒绝级留证, 不镜像
        if (reasons.contains(CheckinReasonEnum.FIELD_WORK) && cap.storedPath() == null) {
            reasons.add(CheckinReasonEnum.FIELD_PHOTO_REQUIRED);
        }
        CheckinJudgeResult finalVerdict = new CheckinJudgeResult(CheckinRuleEngine.verdict(reasons),
                List.copyOf(reasons), verdict.cardPointId(), verdict.pointName(),
                verdict.distanceM(), verdict.timeSkewSec());
        CheckinRecordEntity record = factory.record(row.employeeId(), signal, finalVerdict,
                OaJsonb.write(signal), cap.storedPath(), cap.thumbPath(), ip,
                cap.faceSimilarity(), cap.facePass(), cap.livenessPass());
        recordMapper.insert(record);
        mirrorIfPass(row.employeeId(), finalVerdict, record);
        notifyIfSuspicious(row, record, finalVerdict);
        return view(record.getId(), finalVerdict, type.code(), cap.faceSimilarity(), cap.facePass(),
                cap.livenessPass());
    }

    /** 判定链: 点位台账 + 服务端上下文 (上次设备/上次坐标/同点他人员工数) + EXIF 坐标 */
    CheckinJudgeResult judge(long employeeId, CheckinSignalInput signal, GeoPoint exif) {
        LocalDateTime now = OaTime.now();
        CheckinRecordEntity last = queryService.lastRecord(employeeId);
        String lastDevice = last == null ? null : last.getDeviceId();
        CheckinJudgeInput ctx = new CheckinJudgeInput(now, lastDevice, 0L,
                last == null ? null : last.getLat(), last == null ? null : last.getLng(),
                last == null ? null : last.getCheckinTime());
        List<AttendanceCheckinQuery.CardPointRow> points = queryService.cardPointsOf(employeeId);
        List<AttendanceCheckinQuery.CardWifiRow> wifis = queryService.cardWifisOf(employeeId);
        CheckinJudgeResult first = ruleEngine.evaluate(signal, points, wifis, ctx, exif);
        long crowd = queryService.crowdCount(first.cardPointId(),
                now.minusSeconds(props.crowdWindowSec()), now, employeeId);
        return crowd == 0L ? first
                : ruleEngine.evaluate(signal, points, wifis,
                        new CheckinJudgeInput(now, lastDevice, crowd, ctx.lastLat(), ctx.lastLng(),
                                ctx.lastTime()), exif);
    }

    /** 可疑卡通知 (V303): 仅 result=2 同事务发; 通过/拒绝/preview 不发, 基座空收件静默不挡打卡 */
    private void notifyIfSuspicious(AttendanceCheckinQuery.EmployeeIdentityRow row,
            CheckinRecordEntity record, CheckinJudgeResult verdict) {
        if (verdict.result() == CheckinConstants.RESULT_SUSPICIOUS) {
            notifier.suspicious(row, record, verdict);
        }
    }

    /**
     * 通过卡镜像考勤流水 (V186 联动刀): 同事务调 attendance 域镜像窄窗口
     * AttendanceCheckinPunchWriteService.mirrorFromAppFace (source=6, 纯委托
     * AttendancePunchWriteService; 期④ 包B 打卡联动窗口),
     * 班段/组快照/归属日全在镜像口内推; 可疑/拒绝只留本域记录, 不进考勤流水。
     * 镜像内同刻重复 = 幂等跳过不回滚; 其余异常随本事务回滚 (App 重试会再被间隔闸拦)。
     */
    private void mirrorIfPass(long employeeId, CheckinJudgeResult verdict,
            CheckinRecordEntity record) {
        if (verdict.result() != CheckinConstants.RESULT_PASS) {
            return;
        }
        checkinPunchWrite.mirrorFromAppFace(employeeId, record.getCheckinType(),
                record.getCheckinTime(), verdict.cardPointId());
    }

    static CheckinVerdictView view(Long recordId, CheckinJudgeResult verdict, Integer punchType,
            BigDecimal faceSimilarity, Boolean facePass, Boolean livenessPass) {
        return CheckinMapping.verdictView(recordId, verdict.result(), punchType, verdict.reasons(),
                verdict.distanceM(), verdict.pointName(),
                OaTime.DATE_TIME.format(OaTime.now()), faceSimilarity, facePass, livenessPass);
    }
}
