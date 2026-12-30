package com.jc.oa.hros.payroll.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.payroll.PayrollBaseBatchErrorCode;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.entity.PayrollMonthlyEntity;
import com.jc.oa.hros.payroll.entity.PayrollPayBatchEntity;
import com.jc.oa.hros.payroll.entity.PayrollPayslipEntity;
import com.jc.oa.hros.payroll.entity.PayrollSlipBatchEntity;
import com.jc.oa.hros.payroll.enums.PayrollMonthlyStatusEnum;
import com.jc.oa.hros.payroll.enums.PayrollPayBatchStatusEnum;
import com.jc.oa.hros.payroll.mapper.PayrollPayBatchMapper;
import com.jc.oa.hros.payroll.mapper.PayrollPayslipMapper;
import com.jc.oa.hros.payroll.mapper.PayrollSlipBatchMapper;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 基地薪酬反封账对账闸、电子工资条批与工资发放批校验器（外置规则，红线 I-24）。
 */
@Component
@RequiredArgsConstructor
public class PayrollBaseBatchValidator {

    private static final int BATCH_NAME_MAX_LEN = 50;

    private final PayrollPayslipMapper payslipMapper;
    private final PayrollPayBatchMapper payBatchMapper;
    private final PayrollSlipBatchMapper slipBatchMapper;

    /**
     * 反封账对账闸:
     * 组×月下任一员工处于有效工资发放批时拦截反封账:
     * - 已有确认发放 (status=3 PAID) -> SAL-1151 彻底禁止反封账;
     * - 存在未发放批次 (status!=3) -> SAL-1152 提示先逻辑删除该批次后再反封账。
     */
    public void checkUnsealAllowed(List<PayrollMonthlyEntity> rows, int year, int month) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        List<Long> empIds = rows.stream().map(PayrollMonthlyEntity::getEmployeeId).distinct().toList();
        List<PayrollPayslipEntity> activeSlips = payslipMapper.selectList(
                PayrollZoneSqlSupport.query(Wrappers.<PayrollPayslipEntity>lambdaQuery()
                        .eq(PayrollPayslipEntity::getStatYear, year)
                        .eq(PayrollPayslipEntity::getStatMonth, month)
                        .in(PayrollPayslipEntity::getEmployeeId, empIds), PayrollPayslipEntity::getZone));
        Set<Long> batchIds = activeSlips.stream()
                .map(PayrollPayslipEntity::getBatchId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (batchIds.isEmpty()) {
            return;
        }
        List<PayrollPayBatchEntity> batches = PayrollZoneSqlSupport.selectByIds(
                payBatchMapper, PayrollPayBatchEntity::getId, PayrollPayBatchEntity::getZone, batchIds);
        assertNoPaidOrPendingBatches(batches);
    }

    private static void assertNoPaidOrPendingBatches(List<PayrollPayBatchEntity> batches) {
        if (batches.stream().anyMatch(b -> Integer.valueOf(PayrollPayBatchStatusEnum.PAID.code())
                .equals(b.getStatus()))) {
            throw PayrollBaseBatchErrorCode.BASE_UNSEAL_PAID_BLOCKED.of();
        }
        if (!batches.isEmpty()) {
            throw PayrollBaseBatchErrorCode.BASE_UNSEAL_PAY_BATCH_EXISTS.of(
                    OaTexts.text(batches.get(0).getName()));
        }
    }

    /** 解析并校验选中员工 id 非空且为合法数字 */
    public List<Long> parseSelectedEmployeeIds(List<String> rawIds, Function<String, Long> idParser) {
        if (rawIds == null || rawIds.isEmpty()) {
            throw PayrollBaseBatchErrorCode.BASE_BATCH_EMPLOYEES_REQUIRED.of();
        }
        List<Long> parsed = rawIds.stream()
                .map(idParser)
                .distinct()
                .toList();
        if (parsed.isEmpty()) {
            throw PayrollBaseBatchErrorCode.BASE_BATCH_EMPLOYEES_REQUIRED.of();
        }
        return parsed;
    }

    /** 校验所有选中员工在当月存在且已封账锁定 (status=3)，按请求顺序返回对应月度单 */
    public List<PayrollMonthlyEntity> requireLockedMonthlies(
            List<Long> selectedIds,
            List<PayrollMonthlyEntity> periodRows,
            Map<Long, String> empNames) {
        Map<Long, PayrollMonthlyEntity> byEmp = periodRows.stream()
                .collect(Collectors.toMap(
                        PayrollMonthlyEntity::getEmployeeId, Function.identity(), (a, b) -> a));
        List<PayrollMonthlyEntity> result = new java.util.ArrayList<>(selectedIds.size());
        for (Long empId : selectedIds) {
            PayrollMonthlyEntity monthly = byEmp.get(empId);
            String empName = empNames.getOrDefault(empId, String.valueOf(empId));
            if (monthly == null || monthly.getStatus() == null
                    || monthly.getStatus() < PayrollMonthlyStatusEnum.LOCKED.code()) {
                throw PayrollBaseBatchErrorCode.BASE_BATCH_EMPLOYEES_NOT_LOCKED.of(empName);
            }
            result.add(monthly);
        }
        return result;
    }

    /** 校验发放批防重: 选中员工均未进入当月有效工资发放批 */
    public void checkNoActivePayBatch(
            List<PayrollMonthlyEntity> selected,
            Map<Long, PayrollPayBatchEntity> activePayBatchByEmp,
            Map<Long, String> empNames) {
        for (PayrollMonthlyEntity monthly : selected) {
            PayrollPayBatchEntity existing = activePayBatchByEmp.get(monthly.getEmployeeId());
            if (existing != null) {
                String empName = empNames.getOrDefault(monthly.getEmployeeId(), String.valueOf(monthly.getEmployeeId()));
                throw PayrollBaseBatchErrorCode.BASE_PAY_BATCH_EMP_DUPLICATED.of(
                        empName, OaTexts.text(existing.getName()));
            }
        }
    }

    /** 校验电子工资条批按当前封账版本防重 */
    public void checkNoActiveSlipInCurrentVersion(
            List<PayrollMonthlyEntity> selected,
            Map<Long, Integer> sealVersionByGroup,
            Map<Long, Set<Integer>> sentVersionsByEmp,
            Map<Long, String> empNames) {
        for (PayrollMonthlyEntity monthly : selected) {
            int currentVer = sealVersionByGroup.getOrDefault(monthly.getGroupId(), 0);
            Set<Integer> existingVers = sentVersionsByEmp.getOrDefault(monthly.getEmployeeId(), Set.of());
            if (existingVers.contains(currentVer)) {
                String empName = empNames.getOrDefault(monthly.getEmployeeId(), String.valueOf(monthly.getEmployeeId()));
                throw PayrollBaseBatchErrorCode.BASE_SLIP_BATCH_VERSION_DUPLICATED.of(empName, currentVer);
            }
        }
    }

    /** 校验自定义批名长度 */
    public void checkCustomBatchNameLength(String trimmedName) {
        if (trimmedName.length() > BATCH_NAME_MAX_LEN) {
            throw PayrollBaseBatchErrorCode.BASE_BATCH_NAME_TOO_LONG.of();
        }
    }

    /** 校验工资条批名未删行内唯一 */
    public void checkSlipBatchNameUnique(String name) {
        PayrollSlipBatchEntity hit = slipBatchMapper.selectOne(PayrollZoneSqlSupport.query(
                Wrappers.<PayrollSlipBatchEntity>lambdaQuery()
                        .eq(PayrollSlipBatchEntity::getName, name)
                        .last(OaConstants.SQL_LIMIT_ONE), PayrollSlipBatchEntity::getZone));
        if (hit != null) {
            throw PayrollErrorCode.SLIP_BATCH_NAME_INVALID.of(name);
        }
    }

    /** 校验发放批名未删行内唯一 */
    public void checkPayBatchNameUnique(String name) {
        PayrollPayBatchEntity hit = payBatchMapper.selectOne(PayrollZoneSqlSupport.query(
                Wrappers.<PayrollPayBatchEntity>lambdaQuery()
                        .eq(PayrollPayBatchEntity::getName, name)
                        .last(OaConstants.SQL_LIMIT_ONE), PayrollPayBatchEntity::getZone));
        if (hit != null) {
            throw PayrollErrorCode.PAY_BATCH_NAME_INVALID.of(name);
        }
    }

    /** 校验发放批存在且属于当前区/基地 */
    public PayrollPayBatchEntity requirePayBatch(Long id) {
        return PayrollErrorCode.PAY_BATCH_NOT_FOUND.require(
                PayrollZoneSqlSupport.selectById(payBatchMapper, PayrollPayBatchEntity::getId,
                        PayrollPayBatchEntity::getZone, id));
    }

    /** 校验确认实际发放批状态 (仅 PENDING=1 可确认发放) */
    public void checkConfirmPayStatus(PayrollPayBatchEntity batch) {
        if (batch.getStatus() == null || batch.getStatus() != PayrollPayBatchStatusEnum.PENDING.code()) {
            throw PayrollErrorCode.PAY_BATCH_STATUS_INVALID.of(
                    PayrollPayBatchStatusEnum.textOf(batch.getStatus()));
        }
    }

    /** 解析实际发放日期 (yyyy-MM-dd) */
    public LocalDate parsePayDate(String rawDate) {
        String trimmed = OaTexts.trim(rawDate);
        if (!OaTexts.hasText(trimmed)) {
            throw PayrollErrorCode.DATE_INVALID.of(OaConstants.EMPTY);
        }
        try {
            return LocalDate.parse(trimmed, OaTime.DATE);
        } catch (DateTimeParseException ex) {
            throw PayrollErrorCode.DATE_INVALID.of(trimmed);
        }
    }
}
