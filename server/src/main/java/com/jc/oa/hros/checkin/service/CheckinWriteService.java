package com.jc.oa.hros.checkin.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.file.FileStore;
import com.jc.oa.hros.attendance.service.AttendanceCheckinPunchWriteService;
import com.jc.oa.hros.attendance.service.AttendanceCheckinQuery;
import com.jc.oa.hros.checkin.CheckinConstants;
import com.jc.oa.hros.checkin.CheckinErrorCode;
import com.jc.oa.hros.checkin.dto.CheckinJudgeResult;
import com.jc.oa.hros.checkin.dto.CheckinShiftSelectRequest;
import com.jc.oa.hros.checkin.dto.CheckinSignalInput;
import com.jc.oa.hros.checkin.dto.CheckinVerdictView;
import com.jc.oa.hros.checkin.enums.CheckinTypeEnum;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * 打卡写服务: 检视 (preview, 只判不落表) 与提交 (punch)。顺序: 参数闸 → 采集段
 * (照片落盘/EXIF/人脸/活体, 无外层 DB 事务) → CheckinRecordWriteService 独立短事务
 * (判定引擎 → 原因集追加重算 → append-only 落行 → 通过卡同事务镜像考勤流水 / 可疑卡通知)。
 * 短事务异常回滚时尽力清理本次前置落盘的原图与缩略图 (删文件失败仅记 warn, 不吞原始异常)。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CheckinWriteService {

    private final CheckinQueryService queryService;
    private final CheckinCaptureService captureService;
    private final CheckinGroupValidator groupValidator;
    private final CheckinRecordWriteService recordTxService;
    private final AttendanceCheckinPunchWriteService checkinPunchWrite;
    private final FileStore fileStore;

    /** 检视: 同一套判定链, 不落表不比对不活检 (人脸/活体段恒 null), 供 App 打卡前预检 */
    @Transactional(readOnly = true)
    public CheckinVerdictView preview(CheckinSignalInput signal) {
        AttendanceCheckinQuery.EmployeeIdentityRow row = queryService.selfEmployeeRow();
        groupValidator.requireGrouped(row.employeeId());
        groupValidator.requireShiftSelected(row.employeeId());
        CheckinSignalInput input = requireSignal(signal);
        CheckinTypeEnum type = requireType(input);
        CheckinJudgeResult verdict = recordTxService.judge(row.employeeId(), input, null);
        return CheckinRecordWriteService.view(null, verdict, type.code(), null, null, null);
    }

    /**
     * 提交打卡 (真机现场拍照): 外层不持数据库事务, 前置完成身份/分组校验、信号解析、
     * 照片落盘、缩略图生成与外部人脸/活体 HTTP; 仅 DB 判定与写库走独立短事务。
     *
     * @param ip 请求来源 (HttpServletRequest.getRemoteAddr, 落证据列)
     */
    public CheckinVerdictView punch(String signalsJson, MultipartFile photo, String ip) {
        AttendanceCheckinQuery.EmployeeIdentityRow row = queryService.selfEmployeeRow();
        // G5 未分组拒 (企微口径): judge 前置, 不进判定不落记录 (无组无班次锚, 判定结论无意义)
        groupValidator.requireGrouped(row.employeeId());
        groupValidator.requireShiftSelected(row.employeeId());
        CheckinSignalInput signal = parseSignals(signalsJson);
        CheckinTypeEnum type = requireType(signal);
        // 拍照配置化 (2026-11-25): 开关关且无照片 = 空采集跳过; 开关开无照片照走 CHK-1003
        boolean noPhoto = photo == null || photo.getSize() == 0;
        CheckinCaptureService.Capture cap = noPhoto && !queryService.photoRequired()
                ? CheckinCaptureService.Capture.empty()
                : captureService.capture(row.employeeId(), photo);
        try {
            return recordTxService.persist(row, signal, type, cap, ip);
        } catch (RuntimeException | Error e) {
            cleanupOrphanPhotos(cap);
            throw e;
        }
    }

    /** App 自助选班/清空当天班次 (排班制空日): 身份只认会话, 业务规则在考勤域自选写服务 */
    @Transactional
    public void selectShift(CheckinShiftSelectRequest req) {
        AttendanceCheckinQuery.EmployeeIdentityRow row = queryService.selfEmployeeRow();
        groupValidator.requireGrouped(row.employeeId());
        checkinPunchWrite.selectTodayShift(row.employeeId(), req.shiftId());
    }

    private void cleanupOrphanPhotos(CheckinCaptureService.Capture cap) {
        safeDelete(cap.storedPath());
        safeDelete(cap.thumbPath());
    }

    private void safeDelete(String relPath) {
        if (relPath == null) {
            return;
        }
        try {
            fileStore.delete(relPath);
        } catch (RuntimeException e) {
            log.warn("打卡回滚清理孤儿照片失败: path={}", relPath, e);
        }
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
}
