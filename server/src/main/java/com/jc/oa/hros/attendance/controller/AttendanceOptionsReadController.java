package com.jc.oa.hros.attendance.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.dto.AttendanceCardPointOptionsReadResult;
import com.jc.oa.hros.attendance.dto.AttendanceCardWifiOptionsReadResult;
import com.jc.oa.hros.attendance.dto.AttendanceGroupOptionsReadResult;
import com.jc.oa.hros.attendance.dto.AttendanceShiftOptionsReadResult;
import com.jc.oa.hros.attendance.service.AttendanceOptionsQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 考勤候选读控制器 (2026-11-07 数据源单源刀): 考勤组 / 班次 / 打卡地点 / 打卡 WiFi 四个
 * 「全量未删 + 无分页」候选端点集中一处 (主读控制器已贴行数上限, 候选面单开一控制器)。
 * 全站对应下拉唯一数据源 —— web/app/门户禁再借 groups/shifts/card-points/card-wifis
 * 分页读口拉候选; 响应壳 {rows, hiddenColumns} 经 {@link ReadGate} 过闸出壳。
 */
@Tag(name = "考勤-候选", description = "考勤组/班次/打卡地点/WiFi 候选读面 (数据源单源刀)")
@RestController
@RequestMapping("/api/attendance")
@RequiredArgsConstructor
public class AttendanceOptionsReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final AttendanceOptionsQueryService optionsQueryService;

    @GetMapping("/groups/options")
    @Operation(summary = "考勤组候选 (数据源单源刀)", description = "全量未删组窄投影 id/名称/组类型/"
            + "启用位/组员数 (含停用行, 前端自裁), id 升序; 无分页 (演示量级, 前端过滤) —— 排班页签"
            + "组筛选/排班计划弹窗/全组重算唯一数据源, 禁再借 /attendance/groups 分页读口拉候选")
    public ApiResult<AttendanceGroupOptionsReadResult> groupOptions() {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_GROUP_OPTIONS,
                optionsQueryService.groupOptions(), roles.current(),
                AttendanceGroupOptionsReadResult::new));
    }

    @GetMapping("/shifts/options")
    @Operation(summary = "班次候选 (数据源单源刀)", description = "全量未删班次全行视图, id 升序; "
            + "无分页 (演示量级, 前端过滤) —— 考勤组弹窗/设班/排班计划班次下拉唯一数据源, "
            + "禁再借 /attendance/shifts 分页读口拉候选 (排班页签直跳班次下拉不再为空)")
    public ApiResult<AttendanceShiftOptionsReadResult> shiftOptions() {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_SHIFT_OPTIONS,
                optionsQueryService.shiftOptions(), roles.current(),
                AttendanceShiftOptionsReadResult::new));
    }

    @GetMapping("/card-points/options")
    @Operation(summary = "打卡地点候选 (数据源单源刀)", description = "全量未删地点全行视图 (含经纬度/"
            + "有效范围, 打卡距离计算要用), id 升序; 无分页 (演示量级, 前端过滤) —— 打卡地点下拉唯一"
            + "数据源, 禁再借 /attendance/card-points 分页读口拉候选")
    public ApiResult<AttendanceCardPointOptionsReadResult> cardPointOptions() {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_CARD_POINT_OPTIONS,
                optionsQueryService.cardPointOptions(), roles.current(),
                AttendanceCardPointOptionsReadResult::new));
    }

    @GetMapping("/card-wifis/options")
    @Operation(summary = "打卡 WiFi 候选 (数据源单源刀)", description = "全量未删 WiFi 全行视图, "
            + "id 升序; 无分页 (演示量级, 前端过滤) —— 打卡 WiFi 下拉唯一数据源, 禁再借 "
            + "/attendance/card-wifis 分页读口拉候选")
    public ApiResult<AttendanceCardWifiOptionsReadResult> cardWifiOptions() {
        return ApiResult.ok(gate.page(AttendanceConstants.KEY_CARD_WIFI_OPTIONS,
                optionsQueryService.cardWifiOptions(), roles.current(),
                AttendanceCardWifiOptionsReadResult::new));
    }
}
