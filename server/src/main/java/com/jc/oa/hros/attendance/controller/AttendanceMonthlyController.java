package com.jc.oa.hros.attendance.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.attendance.AttendanceArchiveConstants;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.dto.AttendanceGroupMonthSealRequest;
import com.jc.oa.hros.attendance.dto.AttendanceGroupMonthUnsealRequest;
import com.jc.oa.hros.attendance.dto.AttendanceGroupMonthView;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyAdjustRequest;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyConfirmRequest;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyGroupRecalcRequest;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyRecalcRequest;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyRecalcView;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyView;
import com.jc.oa.hros.attendance.factory.AttendanceFactory;
import com.jc.oa.hros.attendance.service.AttendanceGroupMonthWriteService;
import com.jc.oa.hros.attendance.service.AttendanceMonthlyWriteService;
import com.jc.oa.hros.attendance.service.AttendanceMonthlyNotifyWriteService;
import com.jc.oa.hros.attendance.service.AttendanceReportExportService;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyExportRequest;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyNotifyRequest;
import com.jc.oa.hros.attendance.dto.AttendanceExportView;
import com.jc.oa.hros.attendance.util.AttendanceExportFileStore;
import com.jc.oa.hros.org.util.OrgIdUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 月汇总重算写端点: POST /api/attendance/monthly/&lt;action&gt;;
 * HTTP 恒 200, 业务失败走 envelope code (ATT-1xxx)。
 * 纯派生第二层 (只读日结 + 已批加班单, 不读流水不回写日结) —— 先重算日结再重算月报,
 * 顺序口径见 AttendanceMonthlyWriteService 类注释与 V113 迁移。
 * V292 方案 v2 第二刀: 封账/解封改按「考勤组×月」一步 (财务落档与封账预演端点下线);
 * 未封账重算/补录/改判自由, 被重算者回未确认; 已封账所有写动作拒 ATT-1082。
 */
@Tag(name = "考勤-月报", description = "单人/组维度月汇总重算 (幂等 upsert hros_att_monthly) 与整组封账")
@RestController
@RequestMapping("/api/attendance/monthly")
@RequiredArgsConstructor
public class AttendanceMonthlyController {

    private final AttendanceMonthlyWriteService writeService;
    private final AttendanceGroupMonthWriteService groupMonthService;
    private final AttendanceFactory factory;
    private final AttendanceMonthlyNotifyWriteService notifyService;
    private final AttendanceReportExportService exportService;
    private final AttendanceExportFileStore exportFileStore;

    @RequiresPoint(AttendanceConstants.MONTHLY_RECALC_POINT)
    @PostMapping("/recalc")
    @Operation(summary = "单人月重算", description = """
            前置: 员工在册 (ATT-1010); 年/月严闸 (ATT-1035/ATT-1036); 员工当前考勤组该月已封账拒 ATT-1082;
            该月若存在人事改判默认拒 ATT-1102 (防无声冲销人工终值), 须显式 overrideAdjust=true 才覆盖。
            副作用: 先重算该月日结再重算月报 (幂等 upsert); 在册口径内无日结无加班者建/保留全零月报行,
            不在在册口径内者无日结即清行; 重算命中即 confirm_status=0 并清确认人/时刻。
            可逆性: 可再重算, 但被覆盖的改判只能按留痕重做。""")
    public ApiResult<AttendanceMonthlyRecalcView> recalc(
            @Valid @RequestBody AttendanceMonthlyRecalcRequest req) {
        return ApiResult.ok(writeService.recalcEmployee(req));
    }

    @RequiresPoint(AttendanceConstants.MONTHLY_RECALC_POINT)
    @PostMapping("/recalc-group")
    @Operation(summary = "组维度月重算",
            description = """
            前置: 组存在 (ATT-1001); 停用组同样可重算 (enabled 不做闸); 组该月已封账整次拒 ATT-1082;
            组内在册成员有已确认者默认拒 ATT-1115 (重算会退回未确认), 须显式 acknowledgeConfirmed=true;
            组内任一成员该月有改判时整次拒 ATT-1102 (点名到人), 须显式 overrideAdjust=true 才覆盖。
            目标: 该组在册口径成员 (含无日结者全零行)。副作用: 逐人先重算日结再重算月报,
            重算命中者全部回未确认。**会覆盖全部改判**。爆炸半径: 整组 × 该月 日结、月报行。""")
    public ApiResult<AttendanceMonthlyRecalcView> recalcGroup(
            @Valid @RequestBody AttendanceMonthlyGroupRecalcRequest req) {
        return ApiResult.ok(writeService.recalcGroup(req));
    }

    @RequiresPoint(AttendanceConstants.MONTHLY_CONFIRM_POINT)
    @PostMapping("/confirm")
    @Operation(summary = "管理端确认月考勤 (D28 代确认)", description = "对某人某月已重算的月汇总做确认 "
            + "(该员工当月须已有月行, 无行 ATT-1037); 确认不锁后续重算 (重算命中回未确认); "
            + "封账月拒 ATT-1082; 确认人 = 当前会话 sys_user; 回显更新后的月汇总行")
    public ApiResult<AttendanceMonthlyView> confirm(@Valid @RequestBody AttendanceMonthlyConfirmRequest req) {
        return ApiResult.ok(writeService.confirm(req));
    }

    @RequiresPoint(AttendanceConstants.MONTHLY_CANCEL_POINT)
    @PostMapping("/cancel-confirm")
    @Operation(summary = "管理端取消确认", description = "已确认月回落未确认 + 清确认人/时刻; 封账月拒 ATT-1082; "
            + "幂等 (未确认行取消无副作用); 月行查无 ATT-1037")
    public ApiResult<AttendanceMonthlyView> cancelConfirm(
            @Valid @RequestBody AttendanceMonthlyConfirmRequest req) {
        return ApiResult.ok(writeService.cancelConfirm(req));
    }

    // ==== V292 方案 v2 第二刀: 整组封账/解封 + 人事改判 ====

    @RequiresPoint(AttendanceArchiveConstants.MONTHLY_SEAL_POINT)
    @PostMapping("/seal")
    @Operation(summary = "整组封账 (V292)",
            description = """
            前置: 组存在 (ATT-1001) 且该月未封账 (ATT-1113); 只封已结束月 (ATT-1094);
            在册口径人人有月报行 (缺行点名 ATT-1108); 在职全已确认 (未确认点名 ATT-1109);
            当月离职者有未结清款项仍须确认 (点名 ATT-1110); 干跑聚合与库内 11 列一致
            (不一致点名 ATT-1111, 有改判者跳过比对)。
            副作用: 写封账行 + 重建名单快照 + 逐成员调休清零折钱 (pay_settled_at 幂等) + 每人 action=1 留痕。
            可逆性: 可解封, 但折钱不回滚; 封账期该组所有考勤写动作拒 ATT-1082。""")
    public ApiResult<AttendanceGroupMonthView> seal(
            @Valid @RequestBody AttendanceGroupMonthSealRequest req) {
        return ApiResult.ok(groupMonthService.seal(req));
    }

    @RequiresPoint(AttendanceArchiveConstants.MONTHLY_SEAL_POINT)
    @PostMapping("/unseal")
    @Operation(summary = "整组解封 (V292)",
            description = """
            前置: 该组该月已封账 (未封账拒 ATT-1112); 理由必填 (ATT-1086);
            对应考勤组该月计薪已封账拒 ATT-1114 (先解封计薪)。
            副作用: sealed=false + 解封时刻/人/理由; 不动各人确认状态、不删名单快照 (重封重建)。
            可逆性: 解封后放行重算/补录/日调整/改判/确认/通知; 折钱不回滚。""")
    public ApiResult<AttendanceGroupMonthView> unseal(
            @Valid @RequestBody AttendanceGroupMonthUnsealRequest req) {
        return ApiResult.ok(groupMonthService.unseal(req));
    }

    @RequiresPoint(AttendanceArchiveConstants.MONTHLY_SEAL_POINT)
    @PostMapping("/adjust")
    @Operation(summary = "人事改判 (V202)",
            description = """
            前置: 该员工当前考勤组该月未封账 (封账月拒 ATT-1082); 字段须在白名单 (ATT-1085);
            值为非负整数, 实出勤列允许非负数且最多 3 位小数 (ATT-1087); 理由必填 (ATT-1086)。
            副作用: 改月报一列并留痕 old/new/理由。
            可逆性: 可再次改判覆盖; **改判会被后续重算无声冲销** —— 重算命中改判月默认拒 ATT-1102,
            须显式 overrideAdjust 才覆盖; 封账干跑遇到改判者跳过比对。""")
    public ApiResult<AttendanceMonthlyView> adjust(@Valid @RequestBody AttendanceMonthlyAdjustRequest req) {
        return ApiResult.ok(groupMonthService.adjust(req));
    }

    // ==== V149 刀5: 月度确认发送/提醒 + 月报导出 ====

    @RequiresPoint(AttendanceConstants.MONTHLY_CONFIRM_POINT)
    @PostMapping("/notify")
    @Operation(summary = "月度确认发送/提醒 (V149)",
            description = """
            前置: 年/月严闸; 封账月拒 ATT-1082 (目标月行任一员工当前组已封账);
            收件集 = 该月月行员工 ∩ 已绑定账号 (缺失静默跳过)。
            副作用: 站内信直投 (msg 基座), jump_url 指门户我的考勤; 返回投递人数。
            可逆性: 不可撤回 (已发消息 append-only)。刀 B 起同月同 action 在短窗内重复触发幂等返回 0。
            按人下发: 传 employeeIds = 只发勾中的这些人; 不传/空 = 整月全员。
            按组收窄: 传 groupId = 收件集只取该考勤组当月月行; 未传 = 全月 (封账锁闸对收窄后行集生效)。""")
    public ApiResult<Integer> notify(
            @Valid @RequestBody AttendanceMonthlyNotifyRequest req) {
        int year = factory.requireYear(req.year());
        int month = factory.requireMonth(req.month());
        Long groupId = OrgIdUtils.parseOrNull(req.groupId());
        int sent = Integer.valueOf(AttendanceConstants.NOTIFY_ACTION_SEND).equals(req.action())
                ? notifyService.sendConfirm(year, month, groupId, req.employeeIds())
                : notifyService.remindUnconfirmed(year, month, groupId, req.employeeIds());
        return ApiResult.ok(sent);
    }

    @RequiresPoint(AttendanceConstants.MONTHLY_RECALC_POINT)
    @PostMapping("/export")
    @Operation(summary = "考勤月报导出 (V149)", description = "按年月全量行出 CSV (BOM 兼容 Excel), "
            + "落域受控目录返回下载 url; employeeId/departmentId/hasException 筛选复用读口")
    public ApiResult<AttendanceExportView> export(
            @Valid @RequestBody AttendanceMonthlyExportRequest req)
            throws Exception {
        return ApiResult.ok(exportService.exportMonthly(req.year(), req.month(),
                req.employeeId(), req.departmentId(), req.groupId(), req.hasException(),
                req.colFilters(), req.sortKey(), req.sortDir()));
    }

    /** 受控下载 (形状正则+根校验; 照 personnel ExcelController 下载口形态) */
    @RequiresPoint(AttendanceConstants.MONTHLY_RECALC_POINT)
    @PostMapping("/export/download")
    @Operation(summary = "导出 CSV 受控下载", description = "path 只认 attendance-export 形状, 防路径穿越")
    public ResponseEntity<Resource>
            download(@RequestParam String path) throws Exception {
        return exportFileStore.download(path);
    }
}