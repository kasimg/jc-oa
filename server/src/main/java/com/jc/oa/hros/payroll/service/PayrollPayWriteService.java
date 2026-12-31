package com.jc.oa.hros.payroll.service;

import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.dto.PayrollIdRequest;
import com.jc.oa.hros.payroll.dto.PayrollPayBatchCreateRequest;
import com.jc.oa.hros.payroll.entity.PayrollMonthlyEntity;
import com.jc.oa.hros.payroll.entity.PayrollPayBatchEntity;
import com.jc.oa.hros.payroll.entity.PayrollPayslipEntity;
import com.jc.oa.hros.payroll.enums.PayrollMonthlyStatusEnum;
import com.jc.oa.hros.payroll.enums.PayrollOpActionEnum;
import com.jc.oa.hros.payroll.enums.PayrollOpModuleEnum;
import com.jc.oa.hros.payroll.enums.PayrollPayBatchStatusEnum;
import com.jc.oa.hros.payroll.factory.PayrollFactory;
import com.jc.oa.hros.payroll.mapper.PayrollMonthlyMapper;
import com.jc.oa.hros.payroll.mapper.PayrollPayBatchMapper;
import com.jc.oa.hros.payroll.mapper.PayrollPayslipMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.common.base.OaTime;

/**
 * 工资发放写服务 (刀6 V155): 建批 (从已确认月度单拷快照) → 直发 (状态机 1→3) → 删除 (1/4) +
 * 银行代发 CSV。批行是快照不回写月度单 (原站「发放表不会影响工资表」语义); 审批通道刀9 接。
 * 建批/直发/删除都是整批操作: 批内员工须全在操作人数据范围内 ({@link PayrollBatchScopeValidator}, SAL-1097)。
 */
@Service
@RequiredArgsConstructor
public class PayrollPayWriteService {

    private final PayrollPayBatchMapper batchMapper;
    private final PayrollPayslipMapper payslipMapper;
    private final PayrollMonthlyMapper monthlyMapper;
    private final PayrollQueryService queryService;
    private final PayrollFactory factory;
    private final PayrollOpLogWriteService opLog;
    private final PayrollBatchScopeValidator batchScope;

    /** 建批: 该月已确认单 (employeeIds 过滤) 逐行拷快照, 批名按月自拟 (重名 SAL-1083) */
    @Transactional
    public Long create(PayrollPayBatchCreateRequest req) {
        Set<Long> employeeIds = req.employeeIds() == null ? Set.of()
                : req.employeeIds().stream().map(factory::requireId).collect(Collectors.toSet());
        List<PayrollMonthlyEntity> confirmed = monthlyMapper.selectList(
                        PayrollZoneSqlSupport.query(Wrappers.<PayrollMonthlyEntity>lambdaQuery()
                                .eq(PayrollMonthlyEntity::getStatYear, req.statYear())
                                .eq(PayrollMonthlyEntity::getStatMonth, req.statMonth())
                                .ge(PayrollMonthlyEntity::getStatus,
                                        PayrollMonthlyStatusEnum.LOCKED.code()), PayrollMonthlyEntity::getZone))
                .stream()
                .filter(m -> employeeIds.isEmpty() || employeeIds.contains(m.getEmployeeId()))
                .toList();
        if (confirmed.isEmpty()) {
            throw PayrollErrorCode.PAY_NO_CONFIRMED.of();
        }
        batchScope.checkCoversAll(confirmed, PayrollMonthlyEntity::getEmployeeId);
        String name = String.format(PayrollConstants.PAY_BATCH_NAME_TEMPLATE, req.statYear(), req.statMonth());
        assertNameUnique(name, null);
        PayrollPayBatchEntity batch = new PayrollPayBatchEntity();
        batch.setZone(PayrollZoneHolder.current().code());
        batch.setBaseId(PayrollZoneHolder.currentBaseIdOrNull());
        batch.setName(name);
        batch.setStatYear(req.statYear());
        batch.setStatMonth(req.statMonth());
        batch.setTemplateId(confirmed.get(0).getTemplateId());
        batch.setStatus(PayrollPayBatchStatusEnum.PENDING.code());
        batch.setRemark(OaTexts.text(OaTexts.trim(req.remark())));
        try {
            batchMapper.insert(batch);
        } catch (DuplicateKeyException ex) {
            throw PayrollErrorCode.PAY_BATCH_NAME_INVALID.of(name, ex);
        }
        insertSlips(batch, confirmed);
        opLog.record(PayrollOpModuleEnum.PAY_BATCH, PayrollOpActionEnum.CREATE, name,
                String.format(PayrollConstants.OP_DETAIL_PERIOD_PEOPLE, req.statYear(), req.statMonth(),
                        confirmed.size()));
        return batch.getId();
    }

    /** 批行拷贝插行 (月度单 → 发放批行快照) */
    private void insertSlips(PayrollPayBatchEntity batch, List<PayrollMonthlyEntity> confirmed) {
        for (PayrollMonthlyEntity monthly : confirmed) {
            PayrollPayslipEntity slip = new PayrollPayslipEntity();
            slip.setZone(PayrollZoneHolder.current().code());
            slip.setBaseId(PayrollZoneHolder.currentBaseIdOrNull());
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
            payslipMapper.insert(slip);
        }
    }

    /** 直发 (1 待发放 → 3 已发放; 2 审批中/3 已发放/4 拒绝拒 SAL-1082); 刀9 审批通道另接 */
    @Transactional
    public void pay(PayrollIdRequest req) {
        PayrollPayBatchEntity batch = requireBatchForUpdate(req.id());
        batchScope.checkCoversAll(slipsOf(batch.getId()), PayrollPayslipEntity::getEmployeeId);
        if (batch.getStatus() == null || batch.getStatus() != PayrollPayBatchStatusEnum.PENDING.code()) {
            throw PayrollErrorCode.PAY_BATCH_STATUS_INVALID.of(
                    PayrollPayBatchStatusEnum.textOf(batch.getStatus()));
        }
        int updated = batchMapper.update(null, PayrollZoneSqlSupport.update(
                Wrappers.<PayrollPayBatchEntity>lambdaUpdate()
                        .eq(PayrollPayBatchEntity::getId, batch.getId())
                        .eq(PayrollPayBatchEntity::getStatus, PayrollPayBatchStatusEnum.PENDING.code())
                        .set(PayrollPayBatchEntity::getStatus, PayrollPayBatchStatusEnum.PAID.code())
                        .set(PayrollPayBatchEntity::getPayDate, LocalDate.now(OaTime.ZONE)),
                PayrollPayBatchEntity::getZone));
        if (updated != 1) {
            throw PayrollErrorCode.PAY_BATCH_STATUS_INVALID.of(
                    PayrollPayBatchStatusEnum.textOf(batch.getStatus()));
        }
        opLog.record(PayrollOpModuleEnum.PAY_BATCH, PayrollOpActionEnum.PAY,
                OaTexts.text(batch.getName()), OaConstants.EMPTY);
    }

    /** 删除批 (1 待发放 / 4 审批拒绝可删; 批行随批逻辑删) */
    @Transactional
    public void delete(PayrollIdRequest req) {
        PayrollPayBatchEntity batch = requireBatchForUpdate(req.id());
        batchScope.checkCoversAll(slipsOf(batch.getId()), PayrollPayslipEntity::getEmployeeId);
        if (batch.getStatus() == null || (batch.getStatus() != PayrollPayBatchStatusEnum.PENDING.code()
                && batch.getStatus() != PayrollPayBatchStatusEnum.REJECTED.code())) {
            throw PayrollErrorCode.PAY_BATCH_STATUS_INVALID.of(
                    PayrollPayBatchStatusEnum.textOf(batch.getStatus()));
        }
        payslipMapper.delete(PayrollZoneSqlSupport.query(Wrappers.<PayrollPayslipEntity>lambdaQuery()
                .eq(PayrollPayslipEntity::getBatchId, batch.getId()), PayrollPayslipEntity::getZone));
        int deleted = batchMapper.delete(PayrollZoneSqlSupport.query(
                Wrappers.<PayrollPayBatchEntity>lambdaQuery()
                        .eq(PayrollPayBatchEntity::getId, batch.getId())
                        .in(PayrollPayBatchEntity::getStatus,
                                PayrollPayBatchStatusEnum.PENDING.code(),
                                PayrollPayBatchStatusEnum.REJECTED.code()),
                PayrollPayBatchEntity::getZone));
        if (deleted != 1) {
            throw PayrollErrorCode.PAY_BATCH_STATUS_INVALID.of(
                    PayrollPayBatchStatusEnum.textOf(batch.getStatus()));
        }
        opLog.record(PayrollOpModuleEnum.PAY_BATCH, PayrollOpActionEnum.DELETE,
                OaTexts.text(batch.getName()), OaConstants.EMPTY);
    }

    /** 批行取数 (详情/导出共用) */
    @Transactional(readOnly = true)
    public List<PayrollPayslipEntity> slipsOf(Long batchId) {
        return payslipMapper.selectList(PayrollZoneSqlSupport.query(Wrappers.<PayrollPayslipEntity>lambdaQuery()
                .eq(PayrollPayslipEntity::getBatchId, batchId)
                .orderByAsc(PayrollPayslipEntity::getEmployeeId), PayrollPayslipEntity::getZone));
    }

    /** 该月已确认单实发总额 (发放统计「总计薪」口径) */
    @Transactional(readOnly = true)
    public BigDecimal confirmedNetTotal(int statYear, int statMonth) {
        return monthlyMapper.selectList(PayrollZoneSqlSupport.query(Wrappers.<PayrollMonthlyEntity>lambdaQuery()
                        .eq(PayrollMonthlyEntity::getStatYear, statYear)
                        .eq(PayrollMonthlyEntity::getStatMonth, statMonth)
                        .ge(PayrollMonthlyEntity::getStatus, PayrollMonthlyStatusEnum.LOCKED.code()),
                PayrollMonthlyEntity::getZone))
                .stream()
                .map(m -> m.getNetAmount() == null ? BigDecimal.ZERO : m.getNetAmount())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** 已发放批实发合计 (同月; 「剩余待发放」= 总计薪 − 已发放) */
    @Transactional(readOnly = true)
    public BigDecimal paidNetTotal(int statYear, int statMonth, Long excludeBatchId) {
        List<Long> paidIds = batchMapper.selectList(PayrollZoneSqlSupport.query(
                        Wrappers.<PayrollPayBatchEntity>lambdaQuery()
                        .eq(PayrollPayBatchEntity::getStatYear, statYear)
                        .eq(PayrollPayBatchEntity::getStatMonth, statMonth)
                        .eq(PayrollPayBatchEntity::getStatus, PayrollPayBatchStatusEnum.PAID.code())
                        .ne(excludeBatchId != null, PayrollPayBatchEntity::getId, excludeBatchId),
                        PayrollPayBatchEntity::getZone))
                .stream().map(PayrollPayBatchEntity::getId).toList();
        if (paidIds.isEmpty()) {
            return BigDecimal.ZERO;
        }
        return payslipMapper.selectList(PayrollZoneSqlSupport.query(Wrappers.<PayrollPayslipEntity>lambdaQuery()
                        .in(PayrollPayslipEntity::getBatchId, paidIds), PayrollPayslipEntity::getZone))
                .stream()
                .map(s -> s.getNetPay() == null ? BigDecimal.ZERO : s.getNetPay())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** 批名未删行内唯一 (SAL-1083, 编辑排除自身) */
    private void assertNameUnique(String name, PayrollPayBatchEntity self) {
        PayrollPayBatchEntity hit = batchMapper.selectOne(PayrollZoneSqlSupport.query(
                Wrappers.<PayrollPayBatchEntity>lambdaQuery()
                .eq(PayrollPayBatchEntity::getName, name)
                .ne(self != null, PayrollPayBatchEntity::getId, self == null ? null : self.getId())
                .last(OaConstants.SQL_LIMIT_ONE), PayrollPayBatchEntity::getZone));
        if (hit != null) {
            throw PayrollErrorCode.PAY_BATCH_NAME_INVALID.of(name);
        }
    }

    private PayrollPayBatchEntity requireBatchForUpdate(String rawId) {
        return PayrollErrorCode.PAY_BATCH_NOT_FOUND.require(
                batchMapper.selectOne(PayrollZoneSqlSupport.query(
                        Wrappers.<PayrollPayBatchEntity>lambdaQuery()
                                .eq(PayrollPayBatchEntity::getId, factory.requireId(rawId))
                                .last(OaConstants.SQL_FOR_UPDATE),
                        PayrollPayBatchEntity::getZone)));
    }
}
