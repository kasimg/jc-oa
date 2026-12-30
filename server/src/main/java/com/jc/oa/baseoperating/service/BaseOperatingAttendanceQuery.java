package com.jc.oa.baseoperating.service;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.common.web.tablefilter.dto.TableFacetResult;
import com.jc.oa.hros.attendance.dto.AttendanceDailyAdjustLogView;
import com.jc.oa.hros.attendance.dto.AttendanceGroupDetailView;
import com.jc.oa.hros.attendance.dto.AttendanceGroupView;
import com.jc.oa.hros.attendance.dto.AttendanceMatrixRowView;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyDetailView;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyView;
import com.jc.oa.hros.attendance.dto.AttendanceScheduleLeavesView;
import com.jc.oa.hros.attendance.dto.AttendanceSchedulePlansView;
import com.jc.oa.hros.attendance.dto.AttendanceSchedulesView;
import com.jc.oa.hros.attendance.dto.AttendanceShiftView;
import com.jc.oa.hros.attendance.service.AttendanceBaseOperatingQuery;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地经营-考勤读查询服务（ticket 02）：
 * 统一执行功能权限点检查（baseoperating.view 或 baseoperating.payroll）、
 * 单基地访问范围检查（requireBaseAccess）与目标记录历史/当前 base_id 核验（requireSameBase）。
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class BaseOperatingAttendanceQuery {

    private final BaseAccessScopeService accessScope;
    private final AttendanceBaseOperatingQuery attQuery;

    /** 基地考勤组分页 */
    public PageView<AttendanceGroupView> groups(Long baseId, String keyword, Boolean enabled,
            String colFilters, String sortKey, String sortDir, long page, long size) {
        long verified = requireReadableBase(baseId);
        return attQuery.groups(verified, BaseOperatingConstants.READ_KEY_ATT_GROUPS,
                keyword, enabled, colFilters, sortKey, sortDir, page, size);
    }

    /** 基地考勤组交叉分面 */
    public TableFacetResult groupFacets(Long baseId, String keyword, Boolean enabled,
            String colFilters, String sortKey, String sortDir,
            String facetCol, String facetKw, Integer limit) {
        long verified = requireReadableBase(baseId);
        return attQuery.groupFacets(verified, BaseOperatingConstants.READ_KEY_ATT_GROUPS,
                keyword, enabled, colFilters, sortKey, sortDir, facetCol, facetKw, limit);
    }

    /** 基地考勤组详情（校验组属于选定基地） */
    public AttendanceGroupDetailView groupDetail(Long baseId, Long groupId) {
        long verified = requireReadableBase(baseId);
        accessScope.requireSameBase(verified, attQuery.resolveGroupBaseId(groupId));
        return attQuery.groupDetail(groupId);
    }

    /** 班次候选列表（建组/排班共用） */
    public List<AttendanceShiftView> shiftOptions(Long baseId) {
        requireReadableBase(baseId);
        return attQuery.shiftOptions();
    }

    /** 基地排班表 */
    public AttendanceSchedulesView schedules(Long baseId, String from, String to,
            String groupId, String employeeId) {
        long verified = requireReadableBase(baseId);
        Long parsedGroup = OrgIdUtils.parseOrNull(groupId);
        if (parsedGroup != null) {
            accessScope.requireSameBase(verified, attQuery.resolveGroupBaseId(parsedGroup));
        }
        Long parsedEmp = OrgIdUtils.parseOrNull(employeeId);
        if (parsedEmp != null) {
            accessScope.requireSameBase(verified, attQuery.resolveEmployeeCurrentGroupBaseId(parsedEmp));
        }
        return attQuery.schedules(verified, from, to, parsedGroup, parsedEmp);
    }

    /** 基地排班请假覆盖 */
    public AttendanceScheduleLeavesView scheduleLeaves(Long baseId, String from, String to, String employeeId) {
        long verified = requireReadableBase(baseId);
        Long parsedEmp = OrgIdUtils.parseOrNull(employeeId);
        if (parsedEmp != null) {
            accessScope.requireSameBase(verified, attQuery.resolveEmployeeCurrentGroupBaseId(parsedEmp));
        }
        return attQuery.scheduleLeaves(verified, from, to, parsedEmp);
    }

    /** 基地周期排班计划 */
    public AttendanceSchedulePlansView schedulePlans(Long baseId, String groupId) {
        long verified = requireReadableBase(baseId);
        Long parsedGroup = OrgIdUtils.parseOrNull(groupId);
        if (parsedGroup != null) {
            accessScope.requireSameBase(verified, attQuery.resolveGroupBaseId(parsedGroup));
        }
        return attQuery.schedulePlans(verified, parsedGroup);
    }

    /** 基地人×日考勤矩阵（按历史封账固化 base_id 或当前组校验） */
    public List<AttendanceMatrixRowView> matrix(Long baseId, String year, String month, String groupId) {
        long verified = requireReadableBase(baseId);
        Long parsedGroup = OrgIdUtils.parseOrNull(groupId);
        if (parsedGroup != null) {
            int y = OaTexts.hasText(year) ? Integer.parseInt(year.trim()) : OaTime.today().getYear();
            int m = OaTexts.hasText(month) ? Integer.parseInt(month.trim()) : OaTime.today().getMonthValue();
            accessScope.requireSameBase(verified, attQuery.resolveGroupMonthOrGroupBaseId(parsedGroup, y, m));
        }
        return attQuery.matrix(verified, year, month, parsedGroup);
    }

    /** 日级调整留痕（按该月历史固化 base_id 或当前归属鉴权） */
    public List<AttendanceDailyAdjustLogView> adjustLogs(Long baseId, String employeeId, String date) {
        long verified = requireReadableBase(baseId);
        Long empId = OrgIdUtils.parseOrNull(employeeId);
        LocalDate parsedDate = OaTime.parseDate(date);
        if (empId != null && parsedDate != null) {
            accessScope.requireSameBase(verified, attQuery.resolveEmployeeDateBaseId(empId, parsedDate));
        }
        return attQuery.adjustLogs(employeeId, date);
    }

    /** 基地月报表（支持已封账月份固化 base_id 历史查询） */
    public PageView<AttendanceMonthlyView> monthlies(Long baseId, String year, String month,
            String groupId, Boolean hasException, String colFilters, String sortKey, String sortDir,
            long page, long size) {
        long verified = requireReadableBase(baseId);
        Long parsedGroup = OrgIdUtils.parseOrNull(groupId);
        if (parsedGroup != null) {
            Long ownerBase = resolveGroupMonthOrGroupForFilter(parsedGroup, year, month);
            accessScope.requireSameBase(verified, ownerBase);
        }
        return attQuery.monthlies(verified, BaseOperatingConstants.READ_KEY_ATT_MONTHLIES,
                year, month, parsedGroup, hasException, colFilters, sortKey, sortDir, page, size);
    }

    /** 基地月报表交叉分面（严格受基地访问范围与历史固化 base_id 约束） */
    public TableFacetResult monthlyFacets(Long baseId, String year, String month,
            String groupId, Boolean hasException, String colFilters, String sortKey, String sortDir,
            String facetCol, String facetKw, Integer limit) {
        long verified = requireReadableBase(baseId);
        Long parsedGroup = OrgIdUtils.parseOrNull(groupId);
        if (parsedGroup != null) {
            Long ownerBase = resolveGroupMonthOrGroupForFilter(parsedGroup, year, month);
            accessScope.requireSameBase(verified, ownerBase);
        }
        return attQuery.monthlyFacets(verified, BaseOperatingConstants.READ_KEY_ATT_MONTHLIES,
                year, month, parsedGroup, hasException, colFilters, sortKey, sortDir,
                facetCol, facetKw, limit);
    }

    /** 基地单人月明细（按历史固化 base_id 鉴权） */
    public AttendanceMonthlyDetailView monthlyDetail(Long baseId, String employeeId,
            String year, String month) {
        long verified = requireReadableBase(baseId);
        YearMonth ym = YearMonth.of(Integer.parseInt(year.trim()), Integer.parseInt(month.trim()));
        Long empId = OrgIdUtils.parseOrNull(employeeId);
        if (empId != null) {
            accessScope.requireSameBase(verified,
                    attQuery.resolveEmployeeHistoryBaseId(empId, ym.getYear(), ym.getMonthValue()));
        }
        return attQuery.monthlyDetail(employeeId, ym.getYear(), ym.getMonthValue());
    }

    private long requireReadableBase(Long baseId) {
        accessScope.requireAnyPoint(BaseOperatingConstants.ATT_VIEW_POINTS);
        return accessScope.requireBaseAccess(baseId);
    }

    private Long resolveGroupMonthOrGroupForFilter(long groupId, String year, String month) {
        Long y = OrgIdUtils.parseOrNull(year);
        Long m = OrgIdUtils.parseOrNull(month);
        if (y != null && m != null) {
            return attQuery.resolveGroupMonthOrGroupBaseId(groupId, y.intValue(), m.intValue());
        }
        return attQuery.resolveGroupBaseId(groupId);
    }
}
