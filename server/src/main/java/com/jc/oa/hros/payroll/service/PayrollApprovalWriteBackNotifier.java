package com.jc.oa.hros.payroll.service;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.approval.event.ApprovalApprovedInput;
import com.jc.oa.hros.approval.event.ApprovalRejectedInput;
import com.jc.oa.hros.approval.enums.ApprovalTypeEnum;
import com.jc.oa.hros.approval.writeback.ApprovalWritebackHandler;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.dto.PayrollArchiveSaveRequest;
import com.jc.oa.hros.payroll.entity.PayrollPayBatchEntity;
import com.jc.oa.hros.payroll.entity.PayrollPayslipEntity;
import com.jc.oa.hros.payroll.enums.PayrollPayBatchStatusEnum;
import com.jc.oa.hros.payroll.mapper.PayrollPayBatchMapper;
import com.jc.oa.hros.payroll.mapper.PayrollPayslipMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.hros.org.util.OrgIdUtils;

/**
 * 审批通过/驳回回写薪酬 handler (刀9b V159; 2026-11-03 表单回写策略化刀改实现回写 SPI,
 * 事件订阅统一在 approval 域 {@code ApprovalWritebackNotifier}, BEFORE_COMMIT 同事务语义不变,
 * 监听失败整体回滚)。分型口径:
 * ① 100/101 定薪/调薪通过: ext 档案草稿 → {@link PayrollArchiveWriteService#save} 落
 *    新版本 (闸链复用: 员工在册/明细值域/同生效日唯一, 违例整单回滚并拒绝审批终态 ——
 *    审批单不能「通过但什么都没发生」);
 * ② 103 发放通过: 批 2→3 写实发日期 (今日, 服务端时钟单源);
 * ③ 103 发放驳回: 批 2→4 (审批拒绝态, 可删可重建) —— 全域唯一覆写 onRejected 的 handler。
 * 依赖方向 payroll→approval 单向 (只 import 事件 record 与回写 SPI, 禁注入
 * approval mapper —— 照 attendance 回写监听器纪律; 审批单读侧在此不需)。
 * 审批通过环节同走数据范围覆盖 (2026-11-07 延伸拍板): 审批人数据范围必须覆盖整批 (SAL-1097)
 * —— 审批通过同事务直调 {@link #onApproved}, 整批/单人闸在写库前炸, 审批终态整体回滚。
 * 100/101 发起端点已随设置精简刀B 退役 (V272), 本监听保留给历史在途单回写。
 */
@Slf4j
@Component
@Transactional
@RequiredArgsConstructor
public class PayrollApprovalWriteBackNotifier implements ApprovalWritebackHandler {

    private final PayrollArchiveWriteService archiveWriteService;
    private final PayrollPayBatchMapper payBatchMapper;
    private final PayrollPayslipMapper payslipMapper;
    private final PayrollBatchScopeValidator batchScope;

    @Override
    public Set<Integer> supports() {
        return Set.of(ApprovalTypeEnum.SALARY_HIRE.code(), ApprovalTypeEnum.SALARY_ADJUST.code(),
                ApprovalTypeEnum.SALARY_PAY.code());
    }

    @Override
    public void onApproved(ApprovalApprovedInput event) {
        PayrollZoneHolder.callCross(() -> {
            onApprovedInZone(event);
            return null;
        });
    }

    private void onApprovedInZone(ApprovalApprovedInput event) {
        if (ApprovalTypeEnum.SALARY_HIRE.code() == event.formType()
                || ApprovalTypeEnum.SALARY_ADJUST.code() == event.formType()) {
            archiveWriteService.save(archiveDraftOf(event.ext()));
            return;
        }
        if (ApprovalTypeEnum.SALARY_PAY.code() == event.formType()) {
            Long batchId = batchIdOf(event.ext());
            PayrollPayBatchEntity batch = lockBatch(batchId);
            if (batch == null) {
                throw PayrollErrorCode.PAY_BATCH_MISSING.of(batchId);
            }
            requireApproving(batch);
            // 审批人数据范围必须覆盖整批 (整批操作, SAL-1097), 拒在批置已发放之前
            batchScope.checkCoversAll(payslipMapper.selectList(
                    PayrollZoneSqlSupport.query(Wrappers.<PayrollPayslipEntity>lambdaQuery()
                            .eq(PayrollPayslipEntity::getBatchId, batch.getId()), PayrollPayslipEntity::getZone)),
                    PayrollPayslipEntity::getEmployeeId);
            int updated = payBatchMapper.update(null, PayrollZoneSqlSupport.update(
                    Wrappers.<PayrollPayBatchEntity>lambdaUpdate()
                            .eq(PayrollPayBatchEntity::getId, batch.getId())
                            .eq(PayrollPayBatchEntity::getStatus, PayrollPayBatchStatusEnum.APPROVING.code())
                            .set(PayrollPayBatchEntity::getStatus, PayrollPayBatchStatusEnum.PAID.code())
                            .set(PayrollPayBatchEntity::getPayDate, LocalDate.now(OaTime.ZONE)),
                    PayrollPayBatchEntity::getZone));
            if (updated != 1) {
                throw PayrollErrorCode.PAY_BATCH_STATUS_INVALID.of(
                        PayrollPayBatchStatusEnum.textOf(batch.getStatus()));
            }
        }
    }

    @Override
    public void onRejected(ApprovalRejectedInput event) {
        if (ApprovalTypeEnum.SALARY_PAY.code() != event.formType()) {
            return;
        }
        PayrollZoneHolder.callCross(() -> {
            Long batchId = batchIdOf(event.ext());
            PayrollPayBatchEntity batch = lockBatch(batchId);
            if (batch == null) {
                log.warn(PayrollConstants.PAY_BATCH_MISSING_WARN, batchId);
                return null;
            }
            requireApproving(batch);
            int updated = payBatchMapper.update(null, PayrollZoneSqlSupport.update(
                    Wrappers.<PayrollPayBatchEntity>lambdaUpdate()
                            .eq(PayrollPayBatchEntity::getId, batch.getId())
                            .eq(PayrollPayBatchEntity::getStatus, PayrollPayBatchStatusEnum.APPROVING.code())
                            .set(PayrollPayBatchEntity::getStatus, PayrollPayBatchStatusEnum.REJECTED.code()),
                    PayrollPayBatchEntity::getZone));
            if (updated != 1) {
                throw PayrollErrorCode.PAY_BATCH_STATUS_INVALID.of(
                        PayrollPayBatchStatusEnum.textOf(batch.getStatus()));
            }
            return null;
        });
    }

    private PayrollPayBatchEntity lockBatch(Long batchId) {
        if (batchId == null) {
            return null;
        }
        return payBatchMapper.selectOne(PayrollZoneSqlSupport.query(
                Wrappers.<PayrollPayBatchEntity>lambdaQuery()
                        .eq(PayrollPayBatchEntity::getId, batchId)
                        .last(OaConstants.SQL_FOR_UPDATE),
                PayrollPayBatchEntity::getZone));
    }

    private static void requireApproving(PayrollPayBatchEntity batch) {
        if (batch.getStatus() == null || batch.getStatus() != PayrollPayBatchStatusEnum.APPROVING.code()) {
            throw PayrollErrorCode.PAY_BATCH_STATUS_INVALID.of(
                    PayrollPayBatchStatusEnum.textOf(batch.getStatus()));
        }
    }

    /** ext → 档案草稿 (100/101 通过落版; 值域闸在 save 链复用, 脏载荷显式炸) */
    private PayrollArchiveSaveRequest archiveDraftOf(String ext) {
        Map<String, Object> map = OaJsonb.readMap(ext);
        String employeeId = OaTexts.text(String.valueOf(
                map.get(PayrollConstants.ADJUST_EXT_EMPLOYEE_ID)));
        String enableDate = OaTexts.text(String.valueOf(
                map.get(PayrollConstants.ADJUST_EXT_ENABLE_DATE)));
        Object source = map.get(PayrollConstants.ADJUST_EXT_SOURCE);
        List<PayrollArchiveSaveRequest.ArchiveItemInput> items = OaJsonb
                .readList(OaJsonb.write(map.get(PayrollConstants.ADJUST_EXT_ITEMS)),
                        PayrollArchiveSaveRequest.ArchiveItemInput.class);
        return new PayrollArchiveSaveRequest(employeeId, enableDate,
                source == null ? null : Integer.valueOf(String.valueOf(source)), items,
                OaTexts.text(String.valueOf(map.get(PayrollConstants.ADJUST_EXT_REASON))),
                OaTexts.text(String.valueOf(map.get(PayrollConstants.ADJUST_EXT_REMARK))));
    }

    /** ext → 发放批 id (缺失/脏值 null, 调用方分立处理: 通过炸 / 驳回留痕折过) */
    private Long batchIdOf(String ext) {
        Map<String, Object> map = OaJsonb.readMap(ext);
        return OrgIdUtils.parseOrNull(OaTexts.text(String.valueOf(
                map.get(PayrollConstants.PAY_EXT_BATCH_ID))));
    }

}
