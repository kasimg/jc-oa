package com.jc.oa.ai.controller;

import com.jc.oa.ai.AiConstants;
import com.jc.oa.ai.dto.AiResult;
import com.jc.oa.ai.service.AiAttendanceScheduleImportService;
import com.jc.oa.common.web.WebConstants;
import com.jc.oa.hros.attendance.dto.AttendanceScheduleImportPreviewView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * AI 接入 - 排班 Excel 对外导入 (v1): 与 Web 排班导入共用解析/校验/写库服务;
 * Bearer key 鉴权 + attendance.schedule.edit 点闸; preview 零写入, import 带 Idempotency-Key.
 */
@Tag(name = "AI 接入", description = "外部 Agent 排班 Excel 导入预检与正式执行")
@RestController
@RequestMapping("/api/ai/v1/attendance/schedule")
@RequiredArgsConstructor
public class AiAttendanceScheduleController {

    private final AiAttendanceScheduleImportService importService;

    @PostMapping(value = "/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "排班导入预检", description = "上传排班 Excel + groupId + month (21~20 周期标签), "
            + "零写入校验并返回将填充/清空格数与逐行错误; Bearer 密钥 + attendance.schedule.edit 点闸")
    public AiResult<AttendanceScheduleImportPreviewView> preview(
            @RequestParam(value = "groupId", required = false) String groupId,
            @RequestParam(value = "month", required = false) String month,
            @RequestParam(value = "file", required = false) MultipartFile file) {
        return importService.preview(groupId, month, file);
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "排班导入正式执行", description = "与预检同源规则; 必填 Idempotency-Key "
            + "(指纹=groupId+month+文件SHA-256), 同键同体重放首次响应; 校验失败整批不写入")
    public ResponseEntity<String> importSchedule(
            @RequestHeader(value = AiConstants.IDEMPOTENCY_HEADER, required = false) String idemKey,
            @RequestParam(value = "groupId", required = false) String groupId,
            @RequestParam(value = "month", required = false) String month,
            @RequestParam(value = "file", required = false) MultipartFile file,
            HttpServletResponse response) {
        AiAttendanceScheduleImportService.ImportResult result =
                importService.importSchedule(idemKey, groupId, month, file);
        response.setHeader(WebConstants.TRACE_HEADER, result.traceId());
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(result.body());
    }
}
