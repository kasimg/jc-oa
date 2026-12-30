package com.jc.oa.hros.payroll.service;

import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.dto.PayrollIdRequest;
import com.jc.oa.hros.payroll.dto.PayrollSlipBatchCreateRequest;
import com.jc.oa.hros.payroll.entity.PayrollMonthlyEntity;
import com.jc.oa.hros.payroll.entity.PayrollSlipBatchEntity;
import com.jc.oa.hros.payroll.entity.PayrollSlipRowEntity;
import com.jc.oa.hros.payroll.enums.PayrollMonthlyStatusEnum;
import com.jc.oa.hros.payroll.enums.PayrollOpActionEnum;
import com.jc.oa.hros.payroll.enums.PayrollOpModuleEnum;
import com.jc.oa.hros.payroll.enums.PayrollSlipBatchStatusEnum;
import com.jc.oa.hros.payroll.enums.PayrollSlipConfirmStatusEnum;
import com.jc.oa.hros.payroll.factory.PayrollFactory;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollMonthlyMapper;
import com.jc.oa.hros.payroll.mapper.PayrollSlipBatchMapper;
import com.jc.oa.hros.payroll.mapper.PayrollSlipRowMapper;
import com.jc.oa.hros.payroll.notify.PayrollNotifyTemplateSource;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.service.NotifyWriteService;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工资条写服务 (刀8 V157): 建批 (从该月已确认单拷快照) → 发送 (站内信逐员工, jump_url 指门户
 * 我的工资条) → 删除 (未发送可删) + 反馈标记已处理。与 V155 发放批分表两语义
 * (「发放到账」vs「告知员工」, 原站 payoff 与 hr_payslip 亦为两服务)。
 * 建批/发送/删除是整批操作: 批内员工须全在操作人数据范围内 ({@link PayrollBatchScopeValidator}, SAL-1097)。
 */
@Service
@RequiredArgsConstructor
public class PayrollSlipWriteService {

    private final PayrollSlipBatchMapper batchMapper;
    private final PayrollSlipRowMapper rowMapper;
    private final PayrollMonthlyMapper monthlyMapper;
    private final PayrollEmployeeRefMapper employeeRefMapper;
    private final PayrollFactory factory;
    private final PayrollOpLogWriteService opLog;
    private final NotifyWriteService notifyWriteService;
    private final PayrollBatchScopeValidator batchScope;

    /** 建批: 该月全部已确认单逐行拷快照, 批名按月自拟 (无单 SAL-1087, 重名 SAL-1088) */
    @Transactional
    public Long create(PayrollSlipBatchCreateRequest req) {
        List<PayrollMonthlyEntity> confirmed = monthlyMapper.selectList(
                PayrollZoneSqlSupport.query(Wrappers.<PayrollMonthlyEntity>lambdaQuery()
                        .eq(PayrollMonthlyEntity::getStatYear, req.statYear())
                        .eq(PayrollMonthlyEntity::getStatMonth, req.statMonth())
                        .ge(PayrollMonthlyEntity::getStatus,
                                PayrollMonthlyStatusEnum.LOCKED.code()), PayrollMonthlyEntity::getZone));
        if (confirmed.isEmpty()) {
            throw PayrollErrorCode.SLIP_NO_CONFIRMED.of();
        }
        batchScope.checkCoversAll(confirmed, PayrollMonthlyEntity::getEmployeeId);
        String name = String.format(PayrollConstants.SLIP_BATCH_NAME_TEMPLATE, req.statYear(), req.statMonth());
        assertNameUnique(name);
        PayrollSlipBatchEntity batch = new PayrollSlipBatchEntity();
        batch.setZone(PayrollZoneHolder.current().code());
        batch.setBaseId(PayrollZoneHolder.currentBaseIdOrNull());
        batch.setName(name);
        batch.setStatYear(req.statYear());
        batch.setStatMonth(req.statMonth());
        batch.setStatus(PayrollSlipBatchStatusEnum.DRAFT.code());
        batch.setSlipCount(confirmed.size());
        batch.setRemark(OaTexts.text(OaTexts.trim(req.remark())));
        batchMapper.insert(batch);
        insertRows(batch, confirmed);
        opLog.record(PayrollOpModuleEnum.SLIP_BATCH, PayrollOpActionEnum.CREATE, name,
                String.format(PayrollConstants.OP_DETAIL_PERIOD_PEOPLE, req.statYear(),
                        req.statMonth(), confirmed.size()));
        return batch.getId();
    }

    /** 发送 (1 未发送 → 2 已发送; 站内信逐员工, 未绑定账号桥的员工静默跳过); 回实际送达数 */
    @Transactional
    public int send(PayrollIdRequest req) {
        PayrollSlipBatchEntity batch = requireBatch(req.id());
        batchScope.checkCoversAll(rowsOf(batch.getId()), PayrollSlipRowEntity::getEmployeeId);
        requireStatus(batch, PayrollSlipBatchStatusEnum.DRAFT.code());
        batch.setStatus(PayrollSlipBatchStatusEnum.SENT.code());
        batch.setSentAt(OaTime.now());
        PayrollZoneSqlSupport.updateById(batchMapper, batch, PayrollSlipBatchEntity::getId,
                PayrollSlipBatchEntity::getZone);
        int delivered = deliver(batch);
        opLog.record(PayrollOpModuleEnum.SLIP_BATCH, PayrollOpActionEnum.PAY,
                OaTexts.text(batch.getName()),
                String.format(PayrollConstants.OP_DETAIL_SLIP_SENT, delivered));
        return delivered;
    }

    /** 删除批 (仅未发送可删 SAL-1090; 批行随批逻辑删) */
    @Transactional
    public void delete(PayrollIdRequest req) {
        PayrollSlipBatchEntity batch = requireBatch(req.id());
        batchScope.checkCoversAll(rowsOf(batch.getId()), PayrollSlipRowEntity::getEmployeeId);
        if (batch.getStatus() != null && batch.getStatus() != PayrollSlipBatchStatusEnum.DRAFT.code()) {
            throw PayrollErrorCode.SLIP_BATCH_SENT_LOCKED.of();
        }
        rowMapper.delete(PayrollZoneSqlSupport.query(Wrappers.<PayrollSlipRowEntity>lambdaQuery()
                .eq(PayrollSlipRowEntity::getBatchId, batch.getId()), PayrollSlipRowEntity::getZone));
        PayrollZoneSqlSupport.deleteById(batchMapper, PayrollSlipBatchEntity::getId,
                PayrollSlipBatchEntity::getZone, batch.getId());
        opLog.record(PayrollOpModuleEnum.SLIP_BATCH, PayrollOpActionEnum.DELETE,
                OaTexts.text(batch.getName()), OaConstants.EMPTY);
    }

    /** 反馈标记已处理 (仅异议行可标 SAL-1091; 不改确认状态; 单人写口 SAL-1097) */
    @Transactional
    public void handleFeedback(PayrollIdRequest req) {
        PayrollSlipRowEntity row = PayrollErrorCode.SLIP_ROW_NOT_OWN.require(
                PayrollZoneSqlSupport.selectById(rowMapper, PayrollSlipRowEntity::getId,
                        PayrollSlipRowEntity::getZone, factory.requireId(req.id())));
        batchScope.checkVisible(row.getEmployeeId());
        if (row.getConfirmStatus() == null
                || row.getConfirmStatus() != PayrollSlipConfirmStatusEnum.DISPUTED.code()) {
            throw PayrollErrorCode.SLIP_ROW_NOT_OWN.of();
        }
        row.setFeedbackHandled(Boolean.TRUE);
        row.setHandledAt(OaTime.now());
        PayrollZoneSqlSupport.updateById(rowMapper, row, PayrollSlipRowEntity::getId, PayrollSlipRowEntity::getZone);
        PayrollSlipBatchEntity batch = PayrollZoneSqlSupport.selectById(batchMapper, PayrollSlipBatchEntity::getId,
                PayrollSlipBatchEntity::getZone, row.getBatchId());
        opLog.record(PayrollOpModuleEnum.SLIP_BATCH, PayrollOpActionEnum.UPDATE,
                batch == null ? OaConstants.EMPTY : OaTexts.text(batch.getName()),
                String.format(PayrollConstants.OP_DETAIL_SLIP_HANDLED, row.getId()));
    }

    // ==== 小件 ====

    /** 站内信投递 (收件集 = 批行员工 × 已绑定账号桥; 缺桥静默跳过照考勤月度确认口径) */
    private int deliver(PayrollSlipBatchEntity batch) {
        Set<Long> employeeIds = rowsOf(batch.getId()).stream()
                .map(PayrollSlipRowEntity::getEmployeeId).collect(Collectors.toSet());
        List<Long> receivers = employeeRefMapper.employeeUserRows().stream()
                .filter(r -> employeeIds.contains(r.employeeId()))
                .map(PayrollEmployeeRefMapper.EmployeeUserRow::sysUserId)
                .toList();
        return notifyWriteService.send(PayrollNotifyTemplateSource.SEND,
                new PayrollNotifyTemplateSource.SlipVars(String.valueOf(batch.getStatYear()),
                        String.valueOf(batch.getStatMonth())),
                Map.of(NotifyConstants.SCOPE_RECEIVER_IDS, receivers));
    }

    private void insertRows(PayrollSlipBatchEntity batch, List<PayrollMonthlyEntity> confirmed) {
        for (PayrollMonthlyEntity monthly : confirmed) {
            PayrollSlipRowEntity row = new PayrollSlipRowEntity();
            row.setZone(PayrollZoneHolder.current().code());
            row.setBaseId(PayrollZoneHolder.currentBaseIdOrNull());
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
            rowMapper.insert(row);
        }
    }

    private void requireStatus(PayrollSlipBatchEntity batch, int expected) {
        if (batch.getStatus() == null || batch.getStatus() != expected) {
            throw PayrollErrorCode.SLIP_BATCH_STATUS_INVALID.of(
                    PayrollSlipBatchStatusEnum.textOf(batch.getStatus()));
        }
    }

    private void assertNameUnique(String name) {
        PayrollSlipBatchEntity hit = batchMapper.selectOne(PayrollZoneSqlSupport.query(
                Wrappers.<PayrollSlipBatchEntity>lambdaQuery()
                        .eq(PayrollSlipBatchEntity::getName, name)
                        .last(OaConstants.SQL_LIMIT_ONE), PayrollSlipBatchEntity::getZone));
        if (hit != null) {
            throw PayrollErrorCode.SLIP_BATCH_NAME_INVALID.of(name);
        }
    }

    private List<PayrollSlipRowEntity> rowsOf(Long batchId) {
        return rowMapper.selectList(PayrollZoneSqlSupport.query(Wrappers.<PayrollSlipRowEntity>lambdaQuery()
                .eq(PayrollSlipRowEntity::getBatchId, batchId), PayrollSlipRowEntity::getZone));
    }

    private PayrollSlipBatchEntity requireBatch(String rawId) {
        return PayrollErrorCode.SLIP_BATCH_NOT_FOUND.require(
                PayrollZoneSqlSupport.selectById(batchMapper, PayrollSlipBatchEntity::getId,
                        PayrollSlipBatchEntity::getZone, factory.requireId(rawId)));
    }
}
