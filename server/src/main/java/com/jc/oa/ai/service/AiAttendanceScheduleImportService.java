package com.jc.oa.ai.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jc.oa.ai.AiConstants;
import com.jc.oa.ai.AiErrorCode;
import com.jc.oa.ai.dto.AiResult;
import com.jc.oa.ai.dto.AiScheduleImportIdemRequest;
import com.jc.oa.ai.enums.AiStatusEnum;
import com.jc.oa.ai.security.AiKeyPrincipal;
import com.jc.oa.ai.util.AiKeyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.web.BizException;
import com.jc.oa.hros.attendance.dto.AttendanceScheduleImportErrorView;
import com.jc.oa.hros.attendance.dto.AttendanceScheduleImportPreviewView;
import com.jc.oa.hros.attendance.dto.AttendanceScheduleImportView;
import com.jc.oa.hros.attendance.service.AttendanceAiScheduleImportService;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * AI 排班 Excel 导入服务 (外部 Agent 以员工 Bearer 密钥调用):
 * preview 零写入只解析校验; import 带 Idempotency-Key (指纹=groupId+month+文件SHA-256),
 * 同键同体重放首次响应快照, 业务闸沿用 attendance.schedule.edit, 专项审计落 ai_audit_log。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiAttendanceScheduleImportService {

    private final AttendanceAiScheduleImportService attendanceImport;
    private final AiIdempotencyService idempotency;
    private final AiAuditService audit;
    private final AiAttendanceScheduleImportValidator validator;
    private final ObjectMapper objectMapper;

    /** 导入结果: body = 响应体原文串 (重放逐字节取首次快照), traceId = 信封快照 traceId */
    public record ImportResult(String body, String traceId) {
    }

    private record UploadedFile(String fileName, long size, byte[] bytes, String sha256) {
    }

    /** 预检 (零写入): ready=SUCCESS/OK; 行错误=NEEDS_INPUT AI-0020 + data; 文件级非法=NEEDS_INPUT AI-0020 + message */
    public AiResult<AttendanceScheduleImportPreviewView> preview(String groupId, String month,
            MultipartFile file) {
        AiKeyPrincipal principal = validator.requirePrincipal();
        UploadedFile upload = uploaded(file, false);
        String params = params(groupId, month, upload.fileName(), upload.size(), null);
        validator.requireScheduleEdit(principal, AiConstants.OP_ATTENDANCE_SCHEDULE_PREVIEW, params);
        try {
            AttendanceScheduleImportPreviewView view = attendanceImport.preview(groupId, month,
                    upload.fileName(), upload.size(), upload.bytes());
            AiResult<AttendanceScheduleImportPreviewView> envelope = previewEnvelope(view);
            audit.record(principal, AiConstants.OP_ATTENDANCE_SCHEDULE_PREVIEW, params,
                    envelope.status().name(), envelope.code(), firstMessage(view.errors()),
                    List.of());
            return envelope;
        } catch (BizException e) {
            audit.record(principal, AiConstants.OP_ATTENDANCE_SCHEDULE_PREVIEW, params,
                    AiStatusEnum.NEEDS_INPUT.name(), e.getErrorCode().code(), e.getMessage(),
                    List.of());
            return AiResult.fail(AiStatusEnum.NEEDS_INPUT,
                    AiErrorCode.SCHEDULE_IMPORT_NEEDS_INPUT.code(), OaTexts.text(e.getMessage()),
                    false);
        } catch (RuntimeException e) {
            audit.record(principal, AiConstants.OP_ATTENDANCE_SCHEDULE_PREVIEW, params,
                    AiStatusEnum.FAILED.name(), AiErrorCode.SYSTEM_ERROR.code(), e.getMessage(),
                    List.of());
            throw e;
        }
    }

    /** 正式导入: 首次成功落响应快照; 校验失败释放占位可修正后重试; 重放取首次快照不再落审计 */
    public ImportResult importSchedule(String idemKey, String groupId, String month,
            MultipartFile file) {
        AiKeyPrincipal principal = validator.requirePrincipal();
        UploadedFile upload = uploaded(file, true);
        String params = params(groupId, month, upload.fileName(), upload.size(),
                upload.sha256());
        validator.requireScheduleEdit(principal, AiConstants.OP_ATTENDANCE_SCHEDULE_IMPORT, params);
        AiIdempotencyService.Claim claim = claimOf(idemKey, groupId, month,
                upload.sha256(), principal, params);
        if (claim.replayBody() != null) {
            return new ImportResult(claim.replayBody(), traceIdOf(claim.replayBody()));
        }
        try {
            AttendanceScheduleImportView view = attendanceImport.importSchedule(groupId, month,
                    upload.fileName(), upload.size(), upload.bytes());
            return finishImport(principal, claim.id(), view, params);
        } catch (BizException e) {
            // swallow-ok: 业务闸异常转 NEEDS_INPUT 响应并落审计（rejectedImport 消费 e.getMessage/错误码）
            return rejectedImport(principal, claim.id(), e, params);
        } catch (RuntimeException e) {
            idempotency.release(claim.id());
            audit.record(principal, AiConstants.OP_ATTENDANCE_SCHEDULE_IMPORT, params,
                    AiStatusEnum.FAILED.name(), AiErrorCode.SYSTEM_ERROR.code(), e.getMessage(),
                    List.of());
            throw e;
        }
    }

    private ImportResult finishImport(AiKeyPrincipal principal, Long idemId,
            AttendanceScheduleImportView view, String params) {
        if (!view.imported()) {
            idempotency.release(idemId);
            AiResult<AttendanceScheduleImportView> envelope = AiResult.of(
                    AiStatusEnum.NEEDS_INPUT, AiErrorCode.SCHEDULE_IMPORT_NEEDS_INPUT.code(),
                    firstMessage(view.errors()), view, false);
            String body = json(envelope);
            audit.record(principal, AiConstants.OP_ATTENDANCE_SCHEDULE_IMPORT, params,
                    AiStatusEnum.NEEDS_INPUT.name(), AiErrorCode.SCHEDULE_IMPORT_NEEDS_INPUT.code(),
                    firstMessage(view.errors()), List.of());
            return new ImportResult(body, traceIdOf(body));
        }
        AiResult<AttendanceScheduleImportView> envelope = AiResult.ok(view);
        String body = json(envelope);
        idempotency.complete(idemId, body);
        audit.record(principal, AiConstants.OP_ATTENDANCE_SCHEDULE_IMPORT, params,
                AiStatusEnum.SUCCESS.name(), AiConstants.OK_CODE, null,
                List.of(String.valueOf(view.filled()), String.valueOf(view.cleared())));
        return new ImportResult(body, traceIdOf(body));
    }

    private ImportResult rejectedImport(AiKeyPrincipal principal, Long idemId, BizException e,
            String params) {
        idempotency.release(idemId);
        AiResult<Void> envelope = AiResult.fail(AiStatusEnum.NEEDS_INPUT,
                AiErrorCode.SCHEDULE_IMPORT_NEEDS_INPUT.code(), OaTexts.text(e.getMessage()),
                false);
        String body = json(envelope);
        audit.record(principal, AiConstants.OP_ATTENDANCE_SCHEDULE_IMPORT, params,
                AiStatusEnum.NEEDS_INPUT.name(), e.getErrorCode().code(), e.getMessage(), List.of());
        return new ImportResult(body, traceIdOf(body));
    }

    private AiIdempotencyService.Claim claimOf(String idemKey, String groupId, String month,
            String sha, AiKeyPrincipal principal, String params) {
        AiScheduleImportIdemRequest req = new AiScheduleImportIdemRequest(
                OaTexts.trim(groupId), OaTexts.trim(month), sha);
        try {
            return idempotency.begin(idemKey, req, principal);
        } catch (BizException e) {
            String status = e.getErrorCode() == AiErrorCode.IDEMPOTENCY_IN_PROGRESS
                    ? AiStatusEnum.FAILED.name() : AiStatusEnum.NEEDS_INPUT.name();
            audit.record(principal, AiConstants.OP_ATTENDANCE_SCHEDULE_IMPORT, params, status,
                    e.getErrorCode().code(), e.getMessage(), List.of());
            throw e;
        }
    }

    private AiResult<AttendanceScheduleImportPreviewView> previewEnvelope(
            AttendanceScheduleImportPreviewView view) {
        if (view.ready()) {
            return AiResult.ok(view);
        }
        return AiResult.of(AiStatusEnum.NEEDS_INPUT,
                AiErrorCode.SCHEDULE_IMPORT_NEEDS_INPUT.code(), firstMessage(view.errors()),
                view, false);
    }

    private UploadedFile uploaded(MultipartFile file, boolean needSha) {
        try {
            byte[] bytes = file == null ? new byte[0] : file.getBytes();
            long size = file == null ? 0 : file.getSize();
            String fileName = file == null ? null : file.getOriginalFilename();
            return new UploadedFile(fileName, size, bytes,
                    needSha ? AiKeyUtils.digestBytes(bytes) : null);
        } catch (IOException e) {
            log.warn("AI 排班导入读取文件失败", e);
            throw AiErrorCode.SYSTEM_ERROR.of();
        }
    }

    private String json(AiResult<?> envelope) {
        try {
            return objectMapper.writeValueAsString(envelope);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("AI 排班导入响应序列化失败", e);
        }
    }

    private String traceIdOf(String body) {
        try {
            return objectMapper.readTree(body).path("traceId").asText("");
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("AI 排班导入响应快照解析失败", e);
        }
    }

    private static String firstMessage(List<AttendanceScheduleImportErrorView> errors) {
        return errors.stream().map(AttendanceScheduleImportErrorView::message)
                .filter(OaTexts::hasText).findFirst()
                .orElse(AiErrorCode.SCHEDULE_IMPORT_NEEDS_INPUT.message());
    }

    private static String params(String groupId, String month, String fileName, long size,
            String sha256) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("groupId", OaTexts.text(groupId));
        params.put("month", OaTexts.text(month));
        params.put("fileName", OaTexts.text(fileName));
        params.put("size", size);
        if (sha256 != null) {
            params.put("sha256", sha256);
        }
        return OaJsonb.write(params);
    }
}