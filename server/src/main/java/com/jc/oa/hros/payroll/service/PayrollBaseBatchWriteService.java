package com.jc.oa.hros.payroll.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.dto.BasePayrollConfirmPayRequest;
import com.jc.oa.hros.payroll.dto.BasePayrollPayBatchCreateRequest;
import com.jc.oa.hros.payroll.dto.BasePayrollSlipBatchCreateRequest;
import com.jc.oa.hros.payroll.entity.PayrollMonthlyEntity;
import com.jc.oa.hros.payroll.entity.PayrollPayBatchEntity;
import com.jc.oa.hros.payroll.entity.PayrollPayslipEntity;
import com.jc.oa.hros.payroll.entity.PayrollSlipBatchEntity;
import com.jc.oa.hros.payroll.entity.PayrollSlipRowEntity;
import com.jc.oa.hros.payroll.enums.PayrollOpActionEnum;
import com.jc.oa.hros.payroll.enums.PayrollOpModuleEnum;
import com.jc.oa.hros.payroll.enums.PayrollPayBatchStatusEnum;
import com.jc.oa.hros.payroll.enums.PayrollSlipBatchStatusEnum;
import com.jc.oa.hros.payroll.enums.PayrollSlipConfirmStatusEnum;
import com.jc.oa.hros.payroll.factory.PayrollFactory;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollMonthlyMapper;
import com.jc.oa.hros.payroll.mapper.PayrollPayBatchMapper;
import com.jc.oa.hros.payroll.mapper.PayrollPayslipMapper;
import com.jc.oa.hros.payroll.mapper.PayrollSlipBatchMapper;
import com.jc.oa.hros.payroll.mapper.PayrollSlipRowMapper;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地电子工资条批与工资发放批写服务 (V467 ticket 09):
 * 1) 电子工资条批按 (zone=2, base_id, 年, 月) + 灵活选人建批，固化 seal_version 按当前封账版本防重;
 * 2) 工资发放批按 (zone=2, base_id, 年, 月) + 灵活选人建批，固化实发/银行卡快照，同月每人硬限 1 次;
 * 3) 出纳确认实际发放: 登记用户指定 payDate, PENDING(1) -> PAID(3) 永久锁定不可修改或删除; 不接 103 审批。
 */
@Service
@RequiredArgsConstructor
public class PayrollBaseBatchWriteService {

    private static final int BATCH_NAME_MAX_LEN = 50;
    private static final String OP_DETAIL_PAY_DATE = "实发日期 %s";

    private final PayrollBaseBatchValidator validator;
    private final PayrollBaseBatchQueryService batchQuery;
    private final PayrollMonthlyMapper monthlyMapper;
    private final PayrollSlipBatchMapper slipBatchMapper;
    private final PayrollSlipRowMapper slipRowMapper;
    private final PayrollPayBatchMapper payBatchMapper;
    private final PayrollPayslipMapper payslipMapper;
    private final PayrollEmployeeRefMapper employeeRefMapper;
    private final PayrollFactory factory;
    private final PayrollOpLogWriteService opLog;

    /** 创建基地电子工资条批 (支持跨组/拆批选人、自动或自定义唯一批名、按当前 seal_version 防重) */
    @Transactional
    public Long createSlipBatch(BasePayrollSlipBatchCreateRequest req) {
        List<Long> selectedIds = validator.parseSelectedEmployeeIds(req.employeeIds(), factory::requireId);
        List<PayrollMonthlyEntity> periodRows = loadPeriodMonthlies(req.statYear(), req.statMonth());
        Map<Long, PayrollEmployeeRefMapper.EmployeeRow> empById = employeeRowsById();
        Map<Long, String> empNames = empNamesOf(empById);
        List<PayrollMonthlyEntity> selected = validator.requireLockedMonthlies(selectedIds, periodRows, empNames);
        Map<Long, Integer> sealVersions = batchQuery.sealVersionByGroup(req.statYear(), req.statMonth());
        Map<Long, Set<Integer>> sentVersions = batchQuery.activeSlipVersionsByEmployee(req.statYear(), req.statMonth());
        validator.checkNoActiveSlipInCurrentVersion(selected, sealVersions, sentVersions, empNames);

        String batchName = resolveSlipBatchName(req.name(), req.statYear(), req.statMonth());
        PayrollSlipBatchEntity batch = new PayrollSlipBatchEntity();
        batch.setZone(PayrollZoneHolder.current().code());
        batch.setBaseId(PayrollZoneHolder.requireBaseId());
        batch.setName(batchName);
        batch.setStatYear(req.statYear());
        batch.setStatMonth(req.statMonth());
        batch.setStatus(PayrollSlipBatchStatusEnum.DRAFT.code());
        batch.setSlipCount(selected.size());
        batch.setRemark(OaTexts.text(OaTexts.trim(req.remark())));
        slipBatchMapper.insert(batch);
        insertSlipRows(batch, selected, sealVersions);
        opLog.record(PayrollOpModuleEnum.SLIP_BATCH, PayrollOpActionEnum.CREATE, batchName,
                String.format(PayrollConstants.OP_DETAIL_PERIOD_PEOPLE,
                        req.statYear(), req.statMonth(), selected.size()));
        return batch.getId();
    }

    /** 创建基地工资发放批 (支持跨组/拆批选人、同月每人硬限 1 次防重、固化金额与银行卡快照) */
    @Transactional
    public Long createPayBatch(BasePayrollPayBatchCreateRequest req) {
        List<Long> selectedIds = validator.parseSelectedEmployeeIds(req.employeeIds(), factory::requireId);
        List<PayrollMonthlyEntity> periodRows = loadPeriodMonthlies(req.statYear(), req.statMonth());
        Map<Long, PayrollEmployeeRefMapper.EmployeeRow> empById = employeeRowsById();
        Map<Long, String> empNames = empNamesOf(empById);
        List<PayrollMonthlyEntity> selected = validator.requireLockedMonthlies(selectedIds, periodRows, empNames);
        Map<Long, PayrollPayBatchEntity> activePay = batchQuery.activePayBatchByEmployee(
                req.statYear(), req.statMonth());
        validator.checkNoActivePayBatch(selected, activePay, empNames);

        String batchName = resolvePayBatchName(req.name(), req.statYear(), req.statMonth());
        PayrollPayBatchEntity batch = new PayrollPayBatchEntity();
        batch.setZone(PayrollZoneHolder.current().code());
        batch.setBaseId(PayrollZoneHolder.requireBaseId());
        batch.setName(batchName);
        batch.setStatYear(req.statYear());
        batch.setStatMonth(req.statMonth());
        batch.setTemplateId(selected.get(0).getTemplateId());
        batch.setStatus(PayrollPayBatchStatusEnum.PENDING.code());
        batch.setRemark(OaTexts.text(OaTexts.trim(req.remark())));
        payBatchMapper.insert(batch);
        insertPayslips(batch, selected, empById);
        opLog.record(PayrollOpModuleEnum.PAY_BATCH, PayrollOpActionEnum.CREATE, batchName,
                String.format(PayrollConstants.OP_DETAIL_PERIOD_PEOPLE,
                        req.statYear(), req.statMonth(), selected.size()));
        return batch.getId();
    }

    /** 出纳确认实际发放: 登记用户指定的实际发放日期，PENDING(1) -> PAID(3) 永久锁定不可修改或删除 */
    @Transactional
    public void confirmPay(BasePayrollConfirmPayRequest req) {
        LocalDate payDate = validator.parsePayDate(req.payDate());
        PayrollPayBatchEntity batch = validator.requirePayBatch(factory.requireId(req.id()));
        validator.checkConfirmPayStatus(batch);
        batch.setStatus(PayrollPayBatchStatusEnum.PAID.code());
        batch.setPayDate(payDate);
        PayrollZoneSqlSupport.updateById(payBatchMapper, batch,
                PayrollPayBatchEntity::getId, PayrollPayBatchEntity::getZone);
        opLog.record(PayrollOpModuleEnum.PAY_BATCH, PayrollOpActionEnum.PAY,
                OaTexts.text(batch.getName()), String.format(OP_DETAIL_PAY_DATE, payDate));
    }

    private void insertSlipRows(
            PayrollSlipBatchEntity batch,
            List<PayrollMonthlyEntity> selected,
            Map<Long, Integer> sealVersions) {
        for (PayrollMonthlyEntity monthly : selected) {
            PayrollSlipRowEntity row = new PayrollSlipRowEntity();
            row.setZone(PayrollZoneHolder.current().code());
            row.setBaseId(PayrollZoneHolder.requireBaseId());
            row.setBatchId(batch.getId());
            row.setEmployeeId(monthly.getEmployeeId());
            row.setMonthlyId(monthly.getId());
            row.setGroupId(monthly.getGroupId());
            row.setTemplateId(monthly.getTemplateId());
            row.setGrossAmount(monthly.getGrossAmount());
            row.setTaxAmount(monthly.getTaxAmount());
            row.setNetAmount(monthly.getNetAmount());
            row.setItemValues(monthly.getItemValues());
            row.setConfirmStatus(PayrollSlipConfirmStatusEnum.UNCONFIRMED.code());
            row.setSealVersion(sealVersions.getOrDefault(monthly.getGroupId(), 0));
            slipRowMapper.insert(row);
        }
    }

    private void insertPayslips(
            PayrollPayBatchEntity batch,
            List<PayrollMonthlyEntity> selected,
            Map<Long, PayrollEmployeeRefMapper.EmployeeRow> empById) {
        for (PayrollMonthlyEntity monthly : selected) {
            PayrollEmployeeRefMapper.EmployeeRow emp = empById.get(monthly.getEmployeeId());
            PayrollPayslipEntity slip = new PayrollPayslipEntity();
            slip.setZone(PayrollZoneHolder.current().code());
            slip.setBaseId(PayrollZoneHolder.requireBaseId());
            slip.setEmployeeId(monthly.getEmployeeId());
            slip.setStatYear(batch.getStatYear());
            slip.setStatMonth(batch.getStatMonth());
            slip.setNetPay(monthly.getNetAmount());
            slip.setTaxAmount(monthly.getTaxAmount());
            slip.setStatus(1);
            slip.setBatchId(batch.getId());
            slip.setGroupId(monthly.getGroupId());
            slip.setTemplateId(monthly.getTemplateId());
            slip.setGrossAmount(monthly.getGrossAmount());
            slip.setItemValues(monthly.getItemValues());
            slip.setBankName(emp == null ? OaConstants.EMPTY : OaTexts.text(emp.bankName()));
            slip.setWageCardNo(emp == null ? OaConstants.EMPTY : OaTexts.text(emp.wageCardNo()));
            payslipMapper.insert(slip);
        }
    }

    private List<PayrollMonthlyEntity> loadPeriodMonthlies(int year, int month) {
        return monthlyMapper.selectList(PayrollZoneSqlSupport.query(
                Wrappers.<PayrollMonthlyEntity>lambdaQuery()
                        .eq(PayrollMonthlyEntity::getStatYear, year)
                        .eq(PayrollMonthlyEntity::getStatMonth, month),
                PayrollMonthlyEntity::getZone));
    }

    private Map<Long, PayrollEmployeeRefMapper.EmployeeRow> employeeRowsById() {
        return employeeRefMapper.activeEmployees().stream().collect(Collectors.toMap(
                PayrollEmployeeRefMapper.EmployeeRow::employeeId, Function.identity(), (a, b) -> a));
    }

    private static Map<Long, String> empNamesOf(Map<Long, PayrollEmployeeRefMapper.EmployeeRow> empById) {
        return empById.entrySet().stream().collect(Collectors.toMap(
                Map.Entry::getKey, e -> OaTexts.text(e.getValue().empName())));
    }

    private String resolveSlipBatchName(String rawName, int year, int month) {
        String trimmed = OaTexts.trim(rawName);
        if (OaTexts.hasText(trimmed)) {
            validator.checkCustomBatchNameLength(trimmed);
            validator.checkSlipBatchNameUnique(trimmed);
            return trimmed;
        }
        String base = String.format(PayrollConstants.SLIP_BATCH_NAME_TEMPLATE, year, month);
        return nextAvailableName(base, this::slipBatchNameExists);
    }

    private String resolvePayBatchName(String rawName, int year, int month) {
        String trimmed = OaTexts.trim(rawName);
        if (OaTexts.hasText(trimmed)) {
            validator.checkCustomBatchNameLength(trimmed);
            validator.checkPayBatchNameUnique(trimmed);
            return trimmed;
        }
        String base = String.format(PayrollConstants.PAY_BATCH_NAME_TEMPLATE, year, month);
        return nextAvailableName(base, this::payBatchNameExists);
    }

    private boolean slipBatchNameExists(String candidate) {
        return slipBatchMapper.selectCount(PayrollZoneSqlSupport.query(
                Wrappers.<PayrollSlipBatchEntity>lambdaQuery()
                        .eq(PayrollSlipBatchEntity::getName, candidate),
                PayrollSlipBatchEntity::getZone)) > 0;
    }

    private boolean payBatchNameExists(String candidate) {
        return payBatchMapper.selectCount(PayrollZoneSqlSupport.query(
                Wrappers.<PayrollPayBatchEntity>lambdaQuery()
                        .eq(PayrollPayBatchEntity::getName, candidate),
                PayrollPayBatchEntity::getZone)) > 0;
    }

    private static String nextAvailableName(String base, Predicate<String> existsCheck) {
        if (!existsCheck.test(base)) {
            return base;
        }
        for (int idx = 2; idx < 1000; idx++) {
            String suffix = "-" + idx;
            int maxBase = Math.max(1, BATCH_NAME_MAX_LEN - suffix.length());
            String prefix = base.length() > maxBase ? base.substring(0, maxBase) : base;
            String candidate = prefix + suffix;
            if (!existsCheck.test(candidate)) {
                return candidate;
            }
        }
        return base;
    }
}
