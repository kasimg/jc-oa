package com.jc.oa.hros.payroll.service.support;

import com.jc.oa.hros.payroll.dto.BasePayrollPerfSnapshotView.RuleSnapshot;
import com.jc.oa.hros.payroll.mapper.PayrollBasePerfRefMapper.ActiveSettleRow;
import com.jc.oa.hros.payroll.mapper.PayrollBasePerfRefMapper.OperatingPerfTaskRow;
import com.jc.oa.hros.payroll.mapper.PayrollBasePerfRefMapper.PricingDetailRow;
import com.jc.oa.hros.payroll.mapper.PayrollBasePerfRefMapper.SettleDailyRow;
import com.jc.oa.hros.payroll.mapper.PayrollBasePerfRefMapper.TaskDailyRow;
import com.jc.oa.hros.payroll.service.support.BasePayrollPerfCalcSupport.EmpPerfResult;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 基地项目绩效算薪批事实容器 (V465 ticket 08; 对外不暴露 Map 返参, 满足 ArchitectureTest).
 */
public final class BasePayrollPerfFactsSupport {

    private final Map<Long, RuleSnapshot> ruleByDetail;
    private final Map<Long, PricingDetailRow> detailMap;
    private final List<OperatingPerfTaskRow> tasks;
    private final Map<Long, OperatingPerfTaskRow> taskById;
    private final Map<Long, ActiveSettleRow> activeSettleByTask;
    private final List<SettleDailyRow> settleDailies;
    private final List<TaskDailyRow> rawDailies;
    private final Map<Long, EmpPerfResult> computedCache = new LinkedHashMap<>();

    public BasePayrollPerfFactsSupport(Map<Long, RuleSnapshot> ruleByDetail,
            Map<Long, PricingDetailRow> detailMap, List<OperatingPerfTaskRow> tasks,
            Map<Long, OperatingPerfTaskRow> taskById, Map<Long, ActiveSettleRow> activeSettleByTask,
            List<SettleDailyRow> settleDailies, List<TaskDailyRow> rawDailies) {
        this.ruleByDetail = ruleByDetail;
        this.detailMap = detailMap;
        this.tasks = tasks;
        this.taskById = taskById;
        this.activeSettleByTask = activeSettleByTask;
        this.settleDailies = settleDailies;
        this.rawDailies = rawDailies;
    }

    public RuleSnapshot ruleFor(Long detailId) {
        return detailId == null ? null : ruleByDetail.get(detailId);
    }

    public PricingDetailRow detailFor(Long detailId) {
        return detailId == null ? null : detailMap.get(detailId);
    }

    public OperatingPerfTaskRow taskFor(Long taskId) {
        return taskId == null ? null : taskById.get(taskId);
    }

    public ActiveSettleRow activeSettleFor(Long taskId) {
        return taskId == null ? null : activeSettleByTask.get(taskId);
    }

    public List<OperatingPerfTaskRow> tasks() {
        return tasks;
    }

    public List<RuleSnapshot> rules() {
        return new ArrayList<>(ruleByDetail.values());
    }

    public List<SettleDailyRow> settleDailies() {
        return settleDailies;
    }

    public List<TaskDailyRow> rawDailies() {
        return rawDailies;
    }

    public EmpPerfResult cached(long empId) {
        return computedCache.get(empId);
    }

    public void putCache(long empId, EmpPerfResult res) {
        computedCache.put(empId, res);
    }
}
