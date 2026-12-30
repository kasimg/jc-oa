package com.jc.oa.report.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.report.ReportConstants;
import com.jc.oa.report.ReportErrorCode;
import com.jc.oa.report.entity.WorkReportWhitelistEntity;
import com.jc.oa.report.mapper.ReportEmployeeRefMapper;
import com.jc.oa.report.mapper.WorkReportWhitelistMapper;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 工作汇报管理面规则闸 (红线 24: 多行规则外置, service 只留取行与动作):
 * ① 权限点动态判 (全员汇报/部门汇报/白名单管理; admin 基线恒通);
 * ② 列表日期范围解析; ③ 白名单目标资格与重复性校验。
 */
@Component
@RequiredArgsConstructor
public class WorkReportAdminValidator {

    /** 汇报周期日期范围 (start/end 可空 = 不限) */
    public record DateRange(LocalDate start, LocalDate end) {
    }

    private final PointGate points;
    private final ReportEmployeeRefMapper employeeRefMapper;
    private final WorkReportWhitelistMapper whitelistMapper;

    /** 当前会话是否可查看全员汇报 */
    public boolean viewAllAllowed() {
        return points.holds(ReportConstants.POINT_VIEW_ALL);
    }

    /** 当前会话是否可查看部门汇报 (部门签显隐权限点) */
    public boolean viewDeptAllowed() {
        return points.holds(ReportConstants.POINT_DEPT);
    }

    /** 当前会话是否可管理白名单 */
    public boolean whitelistManageAllowed() {
        return points.holds(ReportConstants.POINT_WHITELIST);
    }

    /** 全员汇报查看闸 (非持点抛 REPORT-1020) */
    public void assertViewAllAllowed() {
        if (!viewAllAllowed()) {
            throw ReportErrorCode.VIEW_ALL_DENIED.of();
        }
    }

    /** 分面端点仅限部门/全员分页视图 (其余视图无服务端分页列, 抛 REPORT-1007) */
    public void assertPagedTab(String view) {
        if (!ReportConstants.TAB_DEPT.equals(view) && !ReportConstants.TAB_ALL.equals(view)) {
            throw ReportErrorCode.FILTER_BAD.of();
        }
    }

    /** 部门汇报查看闸 (非持点抛 REPORT-1021) */
    public void assertDeptViewAllowed() {
        if (!viewDeptAllowed()) {
            throw ReportErrorCode.DEPT_VIEW_DENIED.of();
        }
    }

    /** 白名单管理闸 (读列表/候选用) */
    public void assertWhitelistAllowed() {
        if (!whitelistManageAllowed()) {
            throw ReportErrorCode.WHITELIST_DENIED.of();
        }
    }

    /** 解析列表日期范围 (空串 = 不限; 非法形状或起止倒挂抛 REPORT-1007) */
    public DateRange dateRange(String startRaw, String endRaw) {
        LocalDate start = parseDateOrNull(startRaw);
        LocalDate end = parseDateOrNull(endRaw);
        if (start != null && end != null && start.isAfter(end)) {
            throw ReportErrorCode.FILTER_BAD.of();
        }
        return new DateRange(start, end);
    }

    private static LocalDate parseDateOrNull(String raw) {
        String text = OaTexts.trim(raw);
        if (!OaTexts.hasText(text)) {
            return null;
        }
        LocalDate value = OaTime.parseDate(text);
        if (value == null) {
            throw ReportErrorCode.FILTER_BAD.of();
        }
        return value;
    }

    /** 解析白名单员工 id (非法抛 REPORT-1023) */
    public long requireEmployeeId(String raw) {
        long id = parseIdOrZero(raw);
        if (id <= 0) {
            throw ReportErrorCode.WHITELIST_EMPLOYEE_BAD.of();
        }
        return id;
    }

    private static long parseIdOrZero(String raw) {
        String text = OaTexts.trim(raw);
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException e) {
            // swallow-ok: 非法 id 交给调用方统一折域错误码 (与 REPORT-1023 同口径)
            return 0L;
        }
    }

    /** 白名单目标员工闸 (须在册在职, 否则 REPORT-1023) */
    public ReportEmployeeRefMapper.WhitelistTargetRow requireWhitelistTarget(long employeeId) {
        ReportEmployeeRefMapper.WhitelistTargetRow row = employeeRefMapper.whitelistTarget(employeeId);
        if (row == null) {
            throw ReportErrorCode.WHITELIST_EMPLOYEE_BAD.of();
        }
        return row;
    }

    /** 重复加入闸 (已在白名单抛 REPORT-1024) */
    public void assertNotWhitelisted(long employeeId) {
        long count = whitelistMapper.selectCount(Wrappers.<WorkReportWhitelistEntity>lambdaQuery()
                .eq(WorkReportWhitelistEntity::getEmployeeId, employeeId));
        if (count > 0) {
            throw ReportErrorCode.WHITELIST_EXISTS.of();
        }
    }

    /** 有效白名单行 (不存在抛 REPORT-1025) */
    public WorkReportWhitelistEntity requireActiveWhitelist(long employeeId) {
        WorkReportWhitelistEntity row = whitelistMapper.selectOne(
                Wrappers.<WorkReportWhitelistEntity>lambdaQuery()
                        .eq(WorkReportWhitelistEntity::getEmployeeId, employeeId)
                        .last(OaConstants.SQL_LIMIT_ONE));
        if (row == null) {
            throw ReportErrorCode.WHITELIST_MISSING.of();
        }
        return row;
    }
}