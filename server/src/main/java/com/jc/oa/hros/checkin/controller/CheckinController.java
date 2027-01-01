package com.jc.oa.hros.checkin.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.checkin.CheckinConstants;
import com.jc.oa.hros.checkin.dto.CheckinSelfReadResult;
import com.jc.oa.hros.checkin.dto.CheckinShiftSelectRequest;
import com.jc.oa.hros.checkin.dto.CheckinSignalInput;
import com.jc.oa.hros.checkin.dto.CheckinVerdictView;
import com.jc.oa.hros.checkin.service.CheckinQueryService;
import com.jc.oa.hros.checkin.service.CheckinWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * App 打卡端点 (员工自助, 只认 App 现场): 总览 / 检视 / 提交。
 *
 * <p>身份只从会话反查员工档案 (禁前端传 employeeId); 写口挂 checkin.punch.self 功能点
 * (与门户考勤 attendance.punch.self 互不包含, 本点只落打卡域记录)。检视与提交共用同一判定引擎,
 * 差别只在提交通道要照片且落 append-only 记录。</p>
 */
@Tag(name = "App 打卡", description = "打卡页总览 + 打卡前检视 + 现场拍照提交 (定位判定 + 人脸比对)")
@RestController
@RequestMapping("/api/checkin")
@RequiredArgsConstructor
public class CheckinController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final CheckinQueryService queryService;
    private final CheckinWriteService writeService;

    @GetMapping("/self")
    @Operation(summary = "打卡页总览", description = "服务端时钟 + 归属日 + 人脸底片是否就绪 + 打卡点台账 + "
            + "本人今日记录; 身份由会话反查 (未绑定 CHK-1006)")
    public ApiResult<CheckinSelfReadResult> self() {
        return ApiResult.ok(gate.page(CheckinConstants.KEY_SELF, queryService.selfOverview(),
                roles.current(), CheckinSelfReadResult::new));
    }

    @RequiresPoint(CheckinConstants.PUNCH_POINT)
    @PostMapping("/shift/select")
    @Operation(summary = "自助选班/清空当天班次", description = "仅排班制组当天为空或本人自选时允许; "
            + "shiftId 空 = 清空; 当天已有考勤打卡流水后锁定; 写排班矩阵 source=4")
    public ApiResult<Void> selectShift(@Valid @RequestBody CheckinShiftSelectRequest req) {
        writeService.selectShift(req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(CheckinConstants.PUNCH_POINT)
    @PostMapping("/preview")
    @Operation(summary = "打卡前检视", description = "同一套判定链只判不落表 (人脸段恒 null): "
            + "定位合法性/范围/精度/模拟定位/环境/时钟/设备/聚集; 供 App 打卡前预检")
    public ApiResult<CheckinVerdictView> preview(@RequestBody CheckinSignalInput signal) {
        return ApiResult.ok(writeService.preview(signal));
    }

    @RequiresPoint(CheckinConstants.PUNCH_POINT)
    @PostMapping("/punch")
    @Operation(summary = "提交打卡", description = "signals = 信号 JSON, photo = 现场照片 (jpg/jpeg/png, ≤10MB); "
            + "判定通过/可疑/拒绝都落记录 (append-only); 首次打卡自动采集人脸底片, 之后逐次比对")
    public ApiResult<CheckinVerdictView> punch(
            @RequestParam(CheckinConstants.PARAM_SIGNALS) String signals,
            @RequestParam(value = CheckinConstants.PARAM_PHOTO, required = false) MultipartFile photo,
            HttpServletRequest request) {
        return ApiResult.ok(writeService.punch(signals, photo, request.getRemoteAddr()));
    }
}
