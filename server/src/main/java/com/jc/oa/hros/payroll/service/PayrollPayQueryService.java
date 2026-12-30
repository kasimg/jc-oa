package com.jc.oa.hros.payroll.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.sheet.CsvUtils;
import com.jc.oa.common.web.PageSupport;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.dto.PayrollPayBatchExportView;
import com.jc.oa.hros.payroll.dto.PayrollPayBatchReadResult;
import com.jc.oa.hros.payroll.dto.PayrollPayBatchRowView;
import com.jc.oa.hros.payroll.entity.PayrollPayBatchEntity;
import com.jc.oa.hros.payroll.entity.PayrollPayslipEntity;
import com.jc.oa.hros.payroll.enums.PayrollPayBatchStatusEnum;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollPayBatchMapper;
import com.jc.oa.hros.payroll.mapper.PayrollPayslipMapper;
import com.jc.oa.hros.payroll.mapping.PayrollPayMapping;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工资发放读服务 (刀6 V155): 批次分页 (年月/状态过滤) + 批详情 (批行明细 + 发放统计三词面) +
 * 银行代发 CSV (员工/银行/卡号/金额/开户行; 卡号缺失计数回显)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class PayrollPayQueryService {

    private final PayrollPayBatchMapper batchMapper;
    private final PayrollPayslipMapper payslipMapper;
    private final PayrollPayWriteService payWriteService;
    private final PayrollQueryService queryService;
    private final OrgDataScopeService dataScope;
    private final PayrollBatchScopeValidator batchScope;

    /** 批次分页 (year/month/status 等值过滤, 非法折未筛选; id 倒序; 行含人数与实发合计) */
    public PageView<PayrollPayBatchRowView> batchesPage(String rawYear, String rawMonth,
            String rawStatus, long page, long size) {
        Integer year = intOrNull(rawYear);
        Integer month = intOrNull(rawMonth);
        Integer status = PayrollPayBatchStatusEnum.ofCode(intOrNull(rawStatus)) == null
                ? null : intOrNull(rawStatus);
        Page<PayrollPayBatchEntity> result = payslipBatchPage(year, month, status, page, size);
        List<PayrollPayBatchRowView> rows = result.getRecords().stream()
                .map(this::batchRow).toList();
        return PageView.of(result.getTotal(), result.getCurrent(), result.getSize(), rows);
    }

    /** 批详情 (批不存在 SAL-1081; 统计三词面: 本次发放/剩余待发放/总计薪) */
    public PayrollPayBatchReadResult.BatchDetailView batchDetail(Long batchId) {
        PayrollPayBatchEntity batch = PayrollErrorCode.PAY_BATCH_NOT_FOUND.require(batchOrNull(batchId));
        List<PayrollPayslipEntity> slips = payWriteService.slipsOf(batch.getId());
        Set<Long> visible = PayrollZoneHolder.isBase() ? null : dataScope.visibleEmployeeIdsOrNull();
        Map<Long, PayrollEmployeeRefMapperRow> employees = employeeIndex();
        List<PayrollPayBatchReadResult.SlipRow> slipRows = slips.stream()
                .filter(s -> visible == null || visible.contains(s.getEmployeeId()))
                .map(s -> PayrollPayMapping.paySlipRow(s,
                        resolveEmployeeCard(s, employees.get(s.getEmployeeId())))).toList();
        // 发放统计 = 操作对象汇总, 整批口径不裁: 确认发放/提交审批/删除作用于整批, 操作人须见整批合计
        // (不归列表页头规则, governance §12.2)
        BigDecimal batchNet = slips.stream()
                .map(s -> s.getNetPay() == null ? BigDecimal.ZERO : s.getNetPay())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal confirmedTotal = payWriteService.confirmedNetTotal(
                batch.getStatYear(), batch.getStatMonth());
        BigDecimal paidOthers = payWriteService.paidNetTotal(
                batch.getStatYear(), batch.getStatMonth(), batch.getId());
        BigDecimal remaining = confirmedTotal.subtract(paidOthers).subtract(
                batch.getStatus() != null && batch.getStatus() == PayrollPayBatchStatusEnum.PAID.code()
                        ? BigDecimal.ZERO : batchNet).max(BigDecimal.ZERO);
        return PayrollPayMapping.payBatchDetail(batch, slipRows,
                new PayrollPayBatchReadResult.PayStatistics(batchNet, remaining, confirmedTotal));
    }

    /** 银行代发 CSV (列 = 员工/银行/卡号/实发/开户行; 银行缺失行折空串, 卡缺失行计数回显;
     *  整批导出: 批不存在 SAL-1081, 批内员工须全在操作人数据范围内, 否则 SAL-1097 不出文件;
     *  设置精简刀B V271: 企业设置开户行随表退役, 不再用于缺省列值) */
    public PayrollPayBatchExportView exportBankCsv(Long batchId) {
        PayrollPayBatchEntity batch = PayrollErrorCode.PAY_BATCH_NOT_FOUND.require(batchOrNull(batchId));
        List<PayrollPayslipEntity> slips = payWriteService.slipsOf(batch.getId());
        batchScope.checkCoversAll(slips, PayrollPayslipEntity::getEmployeeId);
        Map<Long, PayrollEmployeeRefMapperRow> employees = employeeIndex();
        int missing = 0;
        List<List<String>> rows = new ArrayList<>();
        for (PayrollPayslipEntity slip : slips) {
            PayrollEmployeeRefMapperRow employee = employees.get(slip.getEmployeeId());
            // 优先取建批时固化的卡号/银行快照 (V467 zone=2)，缺失再回退实时员工卡信息 (兼容存量 zone=0/1)
            String card = slip.getWageCardNo() != null ? slip.getWageCardNo()
                    : (employee == null ? OaConstants.EMPTY : OaTexts.text(employee.wageCardNo()));
            String bank = slip.getBankName() != null ? slip.getBankName()
                    : (employee == null ? OaConstants.EMPTY : OaTexts.text(employee.bankName()));
            if (!OaTexts.hasText(card)) {
                missing++;
            }
            rows.add(List.of(
                    employee == null ? OaConstants.EMPTY : employee.empName(),
                    bank,
                    card,
                    OaTexts.nvl(slip.getNetPay()).toPlainString(),
                    OaConstants.EMPTY));
        }
        return new PayrollPayBatchExportView(CsvUtils.renderCsv(List.of(
                PayrollConstants.CSV_EMPLOYEE_HEADER,
                PayrollConstants.PAY_CSV_BANK_HEADER,
                PayrollConstants.PAY_CSV_CARD_HEADER,
                PayrollConstants.CSV_NET_HEADER,
                PayrollConstants.PAY_CSV_BANK_BRANCH_HEADER), rows), slips.size(), missing);
    }

    // ==== 小件 ====

    private Page<PayrollPayBatchEntity> payslipBatchPage(Integer year, Integer month, Integer status,
            long page, long size) {
        return batchMapper.selectPage(PageSupport.of(page, size),
                PayrollZoneSqlSupport.query(Wrappers.<PayrollPayBatchEntity>lambdaQuery()
                        .eq(year != null, PayrollPayBatchEntity::getStatYear, year)
                        .eq(month != null, PayrollPayBatchEntity::getStatMonth, month)
                        .eq(status != null, PayrollPayBatchEntity::getStatus, status)
                        .orderByDesc(PayrollPayBatchEntity::getId), PayrollPayBatchEntity::getZone));
    }

    private PayrollPayBatchRowView batchRow(PayrollPayBatchEntity batch) {
        List<PayrollPayslipEntity> slips = payslipMapper.selectList(
                PayrollZoneSqlSupport.query(Wrappers.<PayrollPayslipEntity>lambdaQuery()
                        .eq(PayrollPayslipEntity::getBatchId, batch.getId()), PayrollPayslipEntity::getZone));
        BigDecimal totalNet = slips.stream()
                .map(s -> s.getNetPay() == null ? BigDecimal.ZERO : s.getNetPay())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return PayrollPayMapping.payBatchRow(batch, slips.size(), totalNet);
    }

    private PayrollPayBatchEntity batchOrNull(Long batchId) {
        return PayrollZoneSqlSupport.selectById(batchMapper, PayrollPayBatchEntity::getId,
                PayrollPayBatchEntity::getZone, batchId);
    }

    private Map<Long, PayrollEmployeeRefMapperRow> employeeIndex() {
        return queryService.allEmployeeRows().stream()
                .collect(Collectors.toMap(PayrollEmployeeRefMapper.EmployeeRow::employeeId,
                        r -> new PayrollEmployeeRefMapperRow(r.employeeId(), r.empName(),
                                r.wageCardNo(), r.bankName()), (a, b) -> a));
    }

    private Integer intOrNull(String raw) {
        Long v = OrgIdUtils.parseOrNull(raw);
        return v == null ? null : v.intValue();
    }

    /** 员工卡行局部形状 (本服务消费; 传 Mapping 投影形状) */
    private record PayrollEmployeeRefMapperRow(long employeeId, String empName, String wageCardNo, String bankName) {
    }

    /** id 取行折算 (优先取建批时固化的卡号/银行快照) */
    private PayrollPayMapping.PayrollEmployeeRef resolveEmployeeCard(
            PayrollPayslipEntity slip, PayrollEmployeeRefMapperRow row) {
        if (row == null && slip.getWageCardNo() == null && slip.getBankName() == null) {
            return null;
        }
        String name = row == null ? PayrollConstants.EMPLOYEE_DELETED_TEXT : row.empName();
        String card = slip.getWageCardNo() != null ? slip.getWageCardNo()
                : (row == null ? OaConstants.EMPTY : row.wageCardNo());
        String bank = slip.getBankName() != null ? slip.getBankName()
                : (row == null ? OaConstants.EMPTY : row.bankName());
        return new PayrollPayMapping.PayrollEmployeeRef(slip.getEmployeeId(), name, card, bank);
    }
}
