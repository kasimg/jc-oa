package com.jc.oa.hros.attendance.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.dto.AttendanceCardWifiSaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceCardWifiView;
import com.jc.oa.hros.attendance.dto.AttendanceIdRequest;
import com.jc.oa.hros.attendance.service.AttendanceCardWifiWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 打卡 WiFi 写端点 (V144 刀1): POST /api/attendance/card-wifi/&lt;action&gt;。
 * 读面走 AttendanceReadController /card-wifis (ReadGate 轨)。
 */
@Tag(name = "考勤-打卡WiFi", description = "新增/编辑打卡 WiFi (ssid+mac) 与删除")
@RestController
@RequestMapping("/api/attendance/card-wifi")
@RequiredArgsConstructor
public class AttendanceCardWifiController {

    private final AttendanceCardWifiWriteService writeService;

    @RequiresPoint(AttendanceConstants.CARD_WIFI_EDIT_POINT)
    @PostMapping("/save")
    @Operation(summary = "新增/编辑打卡 WiFi", description = "id 空 = 新增; ssid+mac 唯一 (ATT-1055, 编辑排除自身)")
    public ApiResult<AttendanceCardWifiView> save(@Valid @RequestBody AttendanceCardWifiSaveRequest req) {
        return ApiResult.ok(writeService.save(req));
    }

    @RequiresPoint(AttendanceConstants.CARD_WIFI_EDIT_POINT)
    @PostMapping("/delete")
    @Operation(summary = "删除打卡 WiFi", description = "查无 ATT-1054; 逻辑删")
    public ApiResult<Void> delete(@Valid @RequestBody AttendanceIdRequest req) {
        writeService.delete(req);
        return ApiResult.ok(null);
    }
}
