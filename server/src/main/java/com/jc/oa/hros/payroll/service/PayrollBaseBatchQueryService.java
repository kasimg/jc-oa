package com.jc.oa.hros.payroll.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.dto.BasePayrollBatchCandidateView;
import com.jc.oa.hros.payroll.entity.PayrollGroupMonthEntity;
import com.jc.oa.hros.payroll.entity.PayrollMonthlyEntity;
import com.jc.oa.hros.payroll.entity.PayrollPayBatchEntity;
import com.jc.oa.hros.payroll.entity.PayrollPayslipEntity;
import com.jc.oa.hros.payroll.entity.PayrollSlipBatchEntity;
import com.jc.oa.hros.payroll.entity.PayrollSlipRowEntity;
import com.jc.oa.hros.payroll.enums.PayrollMonthlyStatusEnum;
import com.jc.oa.hros.payroll.mapper.PayrollAttendanceRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollGroupMonthMapper;
import com.jc.oa.hros.payroll.mapper.PayrollMonthlyMapper;
import com.jc.oa.hros.payroll.mapper.PayrollPayBatchMapper;
import com.jc.oa.hros.payroll.mapper.PayrollPayslipMapper;
import com.jc.oa.hros.payroll.mapper.PayrollSlipBatchMapper;
import com.jc.oa.hros.payroll.mapper.PayrollSlipRowMapper;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地电子工资条批与工资发放批候选人查询服务 (V467 ticket 09):
 * 按 (zone=2, base_id, 年, 月) 跨考勤组列出所有已封账 (status=3) 人员，
 * 并按分列防重口径标记资格与不可选原因。
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class PayrollBaseBatchQueryService {

    private final PayrollMonthlyMapper monthlyMapper;
    private final PayrollGroupMonthMapper groupMonthMapper;
    private final PayrollSlipBatchMapper slipBatchMapper;
    private final PayrollSlipRowMapper slipRowMapper;
    private final PayrollPayBatchMapper payBatchMapper;
    private final PayrollPayslipMapper payslipMapper;
    private final PayrollAttendanceRefMapper attendanceRefMapper;
    private final PayrollEmployeeRefMapper employeeRefMapper;

    /** 电子工资条批候选人 (按当前封账版本防重) */
    public List<BasePayrollBatchCandidateView> slipCandidates(int year, int month, Long groupIdFilter) {
        List<PayrollMonthlyEntity> locked = loadLockedMonthlies(year, month, groupIdFilter);
        if (locked.isEmpty()) {
            return List.of();
        }
        Map<Long, Integer> sealVersions = sealVersionByGroup(year, month);
        Map<Long, Map<Integer, PayrollSlipBatchEntity>> sentByEmpVer = slipBatchByEmpAndVersion(year, month);
        return buildCandidateViews(locked, sealVersions,
                (m, curVer) -> sentByEmpVer.getOrDefault(m.getEmployeeId(), Map.of()).get(curVer),
                (batch, curVer) -> "当前封账版本(v" + curVer + ")已生成工资条（" + OaTexts.text(batch.getName()) + "）");
    }

    /** 工资发放批候选人 (同月每人至多进入 1 张有效批防重) */
    public List<BasePayrollBatchCandidateView> payCandidates(int year, int month, Long groupIdFilter) {
        List<PayrollMonthlyEntity> locked = loadLockedMonthlies(year, month, groupIdFilter);
        if (locked.isEmpty()) {
            return List.of();
        }
        Map<Long, Integer> sealVersions = sealVersionByGroup(year, month);
        Map<Long, PayrollPayBatchEntity> activeByEmp = activePayBatchByEmployee(year, month);
        return buildCandidateViews(locked, sealVersions,
                (m, curVer) -> activeByEmp.get(m.getEmployeeId()),
                (batch, curVer) -> "已进入发放批「" + OaTexts.text(batch.getName()) + "」");
    }

    Map<Long, Integer> sealVersionByGroup(int year, int month) {
        return groupMonthMapper.selectList(PayrollZoneSqlSupport.query(
                        Wrappers.<PayrollGroupMonthEntity>lambdaQuery()
                                .eq(PayrollGroupMonthEntity::getStatYear, year)
                                .eq(PayrollGroupMonthEntity::getStatMonth, month),
                        PayrollGroupMonthEntity::getZone))
                .stream()
                .collect(Collectors.toMap(
                        PayrollGroupMonthEntity::getGroupId,
                        gm -> gm.getSealVersion() == null ? 0 : gm.getSealVersion(),
                        (a, b) -> b));
    }

    Map<Long, PayrollPayBatchEntity> activePayBatchByEmployee(int year, int month) {
        List<PayrollPayslipEntity> slips = payslipMapper.selectList(PayrollZoneSqlSupport.query(
                Wrappers.<PayrollPayslipEntity>lambdaQuery()
                        .eq(PayrollPayslipEntity::getStatYear, year)
                        .eq(PayrollPayslipEntity::getStatMonth, month),
                PayrollPayslipEntity::getZone));
        if (slips.isEmpty()) {
            return Map.of();
        }
        Set<Long> batchIds = slips.stream().map(PayrollPayslipEntity::getBatchId)
                .filter(id -> id != null).collect(Collectors.toSet());
        Map<Long, PayrollPayBatchEntity> batchMap = PayrollZoneSqlSupport.selectByIds(
                        payBatchMapper, PayrollPayBatchEntity::getId, PayrollPayBatchEntity::getZone, batchIds)
                .stream().collect(Collectors.toMap(PayrollPayBatchEntity::getId, Function.identity(), (a, b) -> a));
        return slips.stream()
                .filter(s -> batchMap.containsKey(s.getBatchId()))
                .collect(Collectors.toMap(
                        PayrollPayslipEntity::getEmployeeId,
                        s -> batchMap.get(s.getBatchId()),
                        (a, b) -> a));
    }

    Map<Long, Set<Integer>> activeSlipVersionsByEmployee(int year, int month) {
        return slipBatchByEmpAndVersion(year, month).entrySet().stream()
                .collect(Collectors.toMap(
                        Map.Entry::getKey,
                        e -> Set.copyOf(e.getValue().keySet())));
    }

    private Map<Long, Map<Integer, PayrollSlipBatchEntity>> slipBatchByEmpAndVersion(int year, int month) {
        List<PayrollSlipBatchEntity> batches = slipBatchMapper.selectList(PayrollZoneSqlSupport.query(
                Wrappers.<PayrollSlipBatchEntity>lambdaQuery()
                        .eq(PayrollSlipBatchEntity::getStatYear, year)
                        .eq(PayrollSlipBatchEntity::getStatMonth, month),
                PayrollSlipBatchEntity::getZone));
        if (batches.isEmpty()) {
            return Map.of();
        }
        Map<Long, PayrollSlipBatchEntity> batchMap = batches.stream()
                .collect(Collectors.toMap(PayrollSlipBatchEntity::getId, Function.identity(), (a, b) -> a));
        List<PayrollSlipRowEntity> rows = slipRowMapper.selectList(PayrollZoneSqlSupport.query(
                Wrappers.<PayrollSlipRowEntity>lambdaQuery()
                        .in(PayrollSlipRowEntity::getBatchId, batchMap.keySet()),
                PayrollSlipRowEntity::getZone));
        return rows.stream()
                .filter(r -> batchMap.containsKey(r.getBatchId()))
                .collect(Collectors.groupingBy(
                        PayrollSlipRowEntity::getEmployeeId,
                        Collectors.toMap(
                                r -> r.getSealVersion() == null ? 0 : r.getSealVersion(),
                                r -> batchMap.get(r.getBatchId()),
                                (a, b) -> a)));
    }

    private List<PayrollMonthlyEntity> loadLockedMonthlies(int year, int month, Long groupIdFilter) {
        return monthlyMapper.selectList(PayrollZoneSqlSupport.query(
                Wrappers.<PayrollMonthlyEntity>lambdaQuery()
                        .eq(PayrollMonthlyEntity::getStatYear, year)
                        .eq(PayrollMonthlyEntity::getStatMonth, month)
                        .eq(groupIdFilter != null, PayrollMonthlyEntity::getGroupId, groupIdFilter)
                        .ge(PayrollMonthlyEntity::getStatus, PayrollMonthlyStatusEnum.LOCKED.code()),
                PayrollMonthlyEntity::getZone));
    }

    private <B> List<BasePayrollBatchCandidateView> buildCandidateViews(
            List<PayrollMonthlyEntity> locked,
            Map<Long, Integer> sealVersions,
            BatchHitResolver<B> hitResolver,
            ReasonFormatter<B> reasonFormatter) {
        long baseId = PayrollZoneHolder.requireBaseId();
        Map<Long, String> groupNames = attendanceRefMapper.attGroupNames(
                        PayrollZoneSqlSupport.filterZone(), baseId).stream()
                .collect(Collectors.toMap(
                        PayrollAttendanceRefMapper.SalGroupAttNameRow::salGroupId,
                        r -> OaTexts.text(r.name()), (a, b) -> a));
        Map<Long, PayrollEmployeeRefMapper.BaseEmpRow> empById = employeeRefMapper.baseEmployees().stream()
                .collect(Collectors.toMap(PayrollEmployeeRefMapper.BaseEmpRow::employeeId,
                        Function.identity(), (a, b) -> a));
        return locked.stream()
                .sorted(Comparator.comparing(PayrollMonthlyEntity::getGroupId, Comparator.nullsLast(Long::compareTo))
                        .thenComparing(m -> {
                            PayrollEmployeeRefMapper.BaseEmpRow e = empById.get(m.getEmployeeId());
                            return e == null ? OaConstants.EMPTY : OaTexts.text(e.empNo());
                        })
                        .thenComparing(PayrollMonthlyEntity::getEmployeeId))
                .map(m -> toCandidateView(m, empById.get(m.getEmployeeId()),
                        groupNames.getOrDefault(m.getGroupId(), OaConstants.EMPTY),
                        sealVersions.getOrDefault(m.getGroupId(), 0),
                        hitResolver, reasonFormatter))
                .toList();
    }

    private <B> BasePayrollBatchCandidateView toCandidateView(
            PayrollMonthlyEntity m,
            PayrollEmployeeRefMapper.BaseEmpRow emp,
            String groupName,
            int sealVer,
            BatchHitResolver<B> hitResolver,
            ReasonFormatter<B> reasonFormatter) {
        B hit = hitResolver.resolve(m, sealVer);
        boolean eligible = (hit == null);
        String reason = eligible ? OaConstants.EMPTY : reasonFormatter.format(hit, sealVer);
        Long existingId = hit instanceof PayrollPayBatchEntity pb ? pb.getId()
                : (hit instanceof PayrollSlipBatchEntity sb ? sb.getId() : null);
        String existingName = hit instanceof PayrollPayBatchEntity pb ? OaTexts.text(pb.getName())
                : (hit instanceof PayrollSlipBatchEntity sb ? OaTexts.text(sb.getName()) : OaConstants.EMPTY);
        return new BasePayrollBatchCandidateView(
                m.getId(),
                m.getEmployeeId(),
                emp == null ? OaConstants.EMPTY : OaTexts.text(emp.empNo()),
                emp == null ? OaConstants.EMPTY : OaTexts.text(emp.empName()),
                m.getGroupId(),
                groupName,
                sealVer,
                OaTexts.nvl(m.getGrossAmount()),
                OaTexts.nvl(m.getTaxAmount()),
                OaTexts.nvl(m.getNetAmount()),
                eligible,
                reason,
                existingId,
                existingName);
    }

    @FunctionalInterface
    private interface BatchHitResolver<B> {
        B resolve(PayrollMonthlyEntity monthly, int sealVersion);
    }

    @FunctionalInterface
    private interface ReasonFormatter<B> {
        String format(B batch, int sealVersion);
    }
}
