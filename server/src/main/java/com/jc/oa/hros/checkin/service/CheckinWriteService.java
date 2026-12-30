package com.jc.oa.hros.checkin.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.attendance.service.AttendanceCheckinPunchWriteService;
import com.jc.oa.hros.attendance.service.AttendanceCheckinQuery;
import com.jc.oa.hros.checkin.CheckinConstants;
import com.jc.oa.hros.checkin.CheckinErrorCode;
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
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 打卡写服务: 检视 (preview, 只判不落表) 与提交 (punch)。顺序: 参数闸 → 采集段
 * (照片落盘/EXIF/人脸/活体, V186 拆 CheckinCaptureService) → 判定引擎 → 原因集追加重算
 * → append-only 落行 → 通过卡同事务镜像考勤流水; 拒绝也落行留证, 技术故障一律降级不挡打卡;
 * 底片首次自动采集, 未达阈值/活体未过 = 拒绝。可疑卡不镜像 (考勤流水只收判定干净的卡),
 * 改同事务通知配置的接收人 (V303, 空则人事 hr 角色; CheckinNotifier)。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CheckinWriteService {

    private final CheckinQueryService queryService;
    private final CheckinRuleEngine ruleEngine;
    private final CheckinCaptureService captureService;
    private final CheckinFactory factory;
    private final CheckinRecordMapper recordMapper;
    private final AttendanceCheckinPunchWriteService checkinPunchWrite;
    private final CheckinProps props;
    private final CheckinGroupValidator groupValidator;
    private final CheckinNotifier notifier;

    /** 检视: 同一套判定链, 不落表不比对不活检 (人脸/活体段恒 null), 供 App 打卡前预检 */
    @Transactional(readOnly = true)
    public CheckinVerdictView preview(CheckinSignalInput signal) {
        AttendanceCheckinQuery.EmployeeIdentityRow row = queryService.selfEmployeeRow();
        groupValidator.requireGrouped(row.employeeId());
        CheckinSignalInput input = requireSignal(signal);
        CheckinTypeEnum type = requireType(input);
        CheckinJudgeResult verdict = judge(row.employeeId(), input, null);
        return view(null, verdict, type.code(), null, null, null);
    }

    /**
     * 提交打卡 (真机现场拍照): signals = 客户端信号 JSON, photo = 照片原件。
     *
     * @param ip 请求来源 (HttpServletRequest.getRemoteAddr, 落证据列)
     */
    @Transactional
    public CheckinVerdictView punch(String signalsJson, MultipartFile photo, String ip) {
        AttendanceCheckinQuery.EmployeeIdentityRow row = queryService.selfEmployeeRow();
        // G5 未分组拒 (企微口径): judge 前置, 不进判定不落记录 (无组无班次锚, 判定结论无意义)
        groupValidator.requireGrouped(row.employeeId());
        CheckinSignalInput signal = parseSignals(signalsJson);
        CheckinTypeEnum type = requireType(signal);
        // 拍照配置化 (2026-11-25): 开关关且无照片 = 空采集跳过; 开关开无照片照走 CHK-1003
        boolean noPhoto = photo == null || photo.getSize() == 0;
        CheckinCaptureService.Capture cap = noPhoto && !queryService.photoRequired()
                ? CheckinCaptureService.Capture.empty()
                : captureService.capture(row.employeeId(), photo);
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

    /** 可疑卡通知 (V303): 仅 result=2 同事务发; 通过/拒绝/preview 不发, 基座空收件静默不挡打卡 */
    private void notifyIfSuspicious(AttendanceCheckinQuery.EmployeeIdentityRow row,
            CheckinRecordEntity record, CheckinJudgeResult verdict) {
        if (verdict.result() == CheckinConstants.RESULT_SUSPICIOUS) {
            notifier.suspicious(row, record, verdict);
        }
    }

    /** 判定链: 点位台账 + 服务端上下文 (上次设备/上次坐标/同点他人员工数) + EXIF 坐标 */
    private CheckinJudgeResult judge(long employeeId, CheckinSignalInput signal, GeoPoint exif) {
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

    /** 信号 JSON 闸: 缺失/超长/解析不了 = CHK-1001 (参数问题, 不进判定) */
    private CheckinSignalInput parseSignals(String raw) {
        if (!OaTexts.hasText(raw) || raw.length() > CheckinConstants.SIGNAL_JSON_MAX) {
            throw CheckinErrorCode.SIGNAL_INVALID.of();
        }
        return requireSignal(OaJsonb.readOrNull(raw, CheckinSignalInput.class));
    }

    private CheckinSignalInput requireSignal(CheckinSignalInput signal) {
        if (signal == null) {
            throw CheckinErrorCode.SIGNAL_INVALID.of();
        }
        return signal;
    }

    private CheckinTypeEnum requireType(CheckinSignalInput signal) {
        CheckinTypeEnum type = CheckinTypeEnum.ofCode(signal.punchType());
        if (type == null) {
            throw CheckinErrorCode.TYPE_INVALID.of();
        }
        return type;
    }

    private CheckinVerdictView view(Long recordId, CheckinJudgeResult verdict, Integer punchType,
            BigDecimal faceSimilarity, Boolean facePass, Boolean livenessPass) {
        return CheckinMapping.verdictView(recordId, verdict.result(), punchType, verdict.reasons(),
                verdict.distanceM(), verdict.pointName(),
                OaTime.DATE_TIME.format(OaTime.now()), faceSimilarity, facePass, livenessPass);
    }
}
