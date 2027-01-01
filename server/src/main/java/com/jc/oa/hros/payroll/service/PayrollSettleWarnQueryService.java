package com.jc.oa.hros.payroll.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.dto.PayrollSettleWarnReadResult.AttWarnRow;
import com.jc.oa.hros.payroll.dto.PayrollSettleWarnReadResult.TaskWarnRow;
import com.jc.oa.hros.payroll.PayrollEngineConstants;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.entity.PayrollGroupEntity;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.mapper.PayrollAttendanceRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollItemMapper;
import com.jc.oa.hros.payroll.mapper.PayrollTaskRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollTemplateMapper;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import com.jc.oa.hros.payroll.service.support.PayrollTemplateItemSupport;
import com.jc.oa.hros.payroll.service.support.PayrollItemCalcConfig;
import com.jc.oa.hros.personnel.service.PersonnelLeaveDateQuery;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 月结事前预警读服务 (V239 刀A-2; 设计定案 8「定稿闸的事前版」; V292 整组封账刀改口径):
 * SAL-1120/SAL-1128 同款查询, 拒时错变事前导航 —— 月度计薪单页选组×月即出两条预警, 数据口径与批闸逐条同源:
 * ① 任务量结 (SAL-1120): 组模板 kind 9 绑定项目 → 未终止任务当月未点结清单 (openTasks ×
 *    settledTaskIds 对账, 同 PayrollArchiveGateValidator.checkTaskSettled);
 * ② 考勤封账 (V292 SAL-1133 事前版): 组模板有吃考勤的列 → 该考勤组当月未封账即列在册名单
 *    (archive_status 逐人三态 V292 停用, 封账态单源 = hros_att_group_month);
 * ③ 日报结算未确认 (V287 SAL-1128 事前版): 组模板含 kind 16 ∧ 月不早于起算月 ∧ 结算非已确认 → 固定文案。
 * 只读投影不写不闸; 组无 kind 9 / 不吃考勤 / 无 kind 16 = 对应清单恒空 (闸同判据不预警)。
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PayrollSettleWarnQueryService {

    /** 预警装配 (rows = 未点结任务; attWarns = 考勤未落档名单; settleWarn = 日报结算未确认固定文案,
     *  null = 无预警; controller 展开为 ReadGate 壳) */
    public record WarnData(List<TaskWarnRow> rows, List<AttWarnRow> attWarns, String settleWarn) {
    }

    private final PayrollQueryService queryService;
    private final PayrollTemplateMapper templateMapper;
    private final PayrollItemMapper itemMapper;
    private final PayrollTaskRefMapper taskRefMapper;
    private final PayrollAttendanceRefMapper attendanceRefMapper;
    private final PersonnelLeaveDateQuery leaveDateQuery;
    private final PayrollDailySettleContextQuery settleQuery;
    private final OrgDataScopeService dataScope;

    /** 月结事前预警 (groupId 必填; year/month 缺省当月 —— 面板恒显式传, 缺省只兜手打) */
    public WarnData warnings(Long groupId, Integer year, Integer month) {
        PayrollGroupEntity group = PayrollErrorCode.GROUP_NOT_FOUND.require(
                queryService.findGroupOrNull(groupId));
        YearMonth ym = year != null && month != null
                ? YearMonth.of(year, month)
                : YearMonth.from(OaTime.today());
        List<PayrollItemEntity> items = templateItems(group.getTemplateId());
        return new WarnData(taskWarns(items, ym), attWarns(group, items, ym),
                settleWarn(group, items, ym));
    }

    // ==== ③ 日报结算未确认 (SAL-1128 事前版, V287; V487 按考勤组独立) ====

    private String settleWarn(PayrollGroupEntity group, List<PayrollItemEntity> items, YearMonth ym) {
        boolean kind16 = items.stream().map(PayrollSettleWarnQueryService::kindOf)
                .anyMatch(k -> k == PayrollItemValueKindEnum.DAILY_REPORT_DEDUCT);
        if (!kind16 || ym.isBefore(settleQuery.settleStartMonth())
                || settleQuery.settledConfirmed(group.getAttGroupId(), ym)) {
            return null;
        }
        return PayrollEngineConstants.GATE_DAILY_SETTLE_WARN;
    }

    // ==== ① 任务量结 (SAL-1120 同款) ====

    private List<TaskWarnRow> taskWarns(List<PayrollItemEntity> items, YearMonth ym) {
        Set<Long> projectIds = kind9ProjectIds(items);
        if (projectIds.isEmpty()) {
            return List.of();
        }
        Set<Long> settled = new HashSet<>(taskRefMapper.settledTaskIds(ym.toString()));
        LocalDateTime monthEndExclusive = ym.plusMonths(1).atDay(1).atStartOfDay();
        return taskRefMapper.openTasks(monthEndExclusive).stream()
                .filter(t -> projectIds.contains(t.projectId()) && !settled.contains(t.id()))
                .map(t -> new TaskWarnRow(t.id(), PayrollCalcSupport.taskRefName(
                        t.title(), t.projectName(), t.baseName()), t.projectName(), t.baseName()))
                .toList();
    }

    /** 组模板 kind 9 绑定的项目 id 集 (缺绑定列跳过, 同闸 boundOverQtyProjects 口径) */
    private static Set<Long> kind9ProjectIds(List<PayrollItemEntity> items) {
        Set<Long> ids = new LinkedHashSet<>();
        for (PayrollItemEntity item : items) {
            if (kindOf(item) != PayrollItemValueKindEnum.OVER_QTY) {
                continue;
            }
            Long projectId = PayrollItemCalcConfig.read(item.getCalcConfig()).projectId();
            if (projectId != null) {
                ids.add(projectId);
            }
        }
        return ids;
    }

    // ==== ② 考勤封账 (V292 SAL-1133 事前版) ====

    private List<AttWarnRow> attWarns(PayrollGroupEntity group, List<PayrollItemEntity> items,
            YearMonth ym) {
        if (!needsAttendance(items)
                || sealed(group.getAttGroupId(), ym.getYear(), ym.getMonthValue())) {
            return List.of();
        }
        Set<Long> visible = PayrollZoneHolder.isBase() ? null : dataScope.visibleEmployeeIdsOrNull();
        Set<Long> memberIds = new HashSet<>(queryService.memberIdsOfAttGroup(group.getAttGroupId()));
        // 预警名单与 D11 圈人同判据: 在职, 或已确认最后工作日 ≥ 计薪月 1 号 (否则与落档闸口径不一致)
        Map<Long, LocalDate> leaveDates = leaveDateQuery.confirmedLastWorkDays().stream().collect(
                Collectors.toMap(PersonnelLeaveDateQuery.LastWorkDayRow::employeeId,
                        PersonnelLeaveDateQuery.LastWorkDayRow::leaveDate, (a, b) -> a));
        LocalDate monthStart = ym.atDay(1);
        List<AttWarnRow> rows = new ArrayList<>();
        for (var employee : queryService.allEmployeeRows()) {
            if (!memberIds.contains(employee.employeeId())
                    || !inServiceOrLeavingThisMonth(employee, leaveDates.get(employee.employeeId()), monthStart)
                    || (visible != null && !visible.contains(employee.employeeId()))) {
                continue;
            }
            String name = OaTexts.text(employee.empName());
            rows.add(new AttWarnRow(employee.employeeId(), name,
                    String.format(PayrollEngineConstants.GATE_DRAFT, name)));
        }
        return rows;
    }

    /** 考勤组当月封账态 (V292 单源; 无行/已删组 = 未封账 = 需预警) */
    private boolean sealed(Long attGroupId, int year, int month) {
        var seal = attendanceRefMapper.attGroupSealOf(attGroupId, year, month);
        return seal != null && seal.sealed();
    }

    /** 模板有吃考勤的列 (能力位判定, 同闸 needsAttendance 的模板现行版; V283 起口径过滤已删) */
    private static boolean needsAttendance(List<PayrollItemEntity> items) {
        return items.stream().map(PayrollSettleWarnQueryService::kindOf)
                .anyMatch(k -> k != null && k.needsAttendance());
    }

    /** 预警名单判据 (D11 同口径): 未离职, 或已确认离职单最后工作日 ≥ 计薪月 1 号 */
    private static boolean inServiceOrLeavingThisMonth(PayrollEmployeeRefMapper.EmployeeRow employee,
            LocalDate leaveDate, LocalDate monthStart) {
        return employee.workStatus() != PayrollConstants.EMPLOYEE_STATUS_LEFT
                || (leaveDate != null && !leaveDate.isBefore(monthStart));
    }

    // ==== 取数件 ====

    /** 组模板现行列集 (item_ids 数组序展开, 停用项目不进; 模板缺省/组未挂模板折空) */
    private List<PayrollItemEntity> templateItems(Long templateId) {
        return PayrollTemplateItemSupport.enabledItems(templateId, templateMapper, itemMapper, item -> true);
    }

    private static PayrollItemValueKindEnum kindOf(PayrollItemEntity item) {
        return item.getValueKind() == null ? null
                : PayrollItemValueKindEnum.ofCode(item.getValueKind());
    }
}
