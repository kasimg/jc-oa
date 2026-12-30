package com.jc.oa.hros.payroll.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.approval.dto.ApprovalApplyRequest;
import com.jc.oa.hros.approval.enums.ApprovalTypeEnum;
import com.jc.oa.hros.approval.service.ApprovalApplyWriteService;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.dto.PayrollIdRequest;
import com.jc.oa.hros.payroll.entity.PayrollPayBatchEntity;
import com.jc.oa.hros.payroll.enums.PayrollOpActionEnum;
import com.jc.oa.hros.payroll.enums.PayrollOpModuleEnum;
import com.jc.oa.hros.payroll.enums.PayrollPayBatchStatusEnum;
import com.jc.oa.hros.payroll.factory.PayrollFactory;
import com.jc.oa.hros.payroll.mapper.PayrollPayBatchMapper;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.hros.payroll.mapper.PayrollPayslipMapper;
import com.jc.oa.hros.approval.dto.ApprovalDetailView;
import com.jc.oa.hros.payroll.entity.PayrollPayslipEntity;
import com.jc.oa.common.base.OaTime;
import java.time.LocalDate;

/**
 * 薪酬审批发起写服务 (刀9b V159): 发放批提交审批 (type 103, 批 1→2)。单据载荷进 ext
 * (回写监听器按类型解析), 审批链由路由规则物化 (未配规则 = 申请人自选链兜底, 请求链恒空)。
 * 回写侧见 {@link PayrollApprovalWriteBackNotifier} (通过/驳回同事务消费)。
 * 设置精简刀B V271/V272: 调薪审批发起端点随设置开关退役 (档案调薪恒直落);
 * 100/101 回写监听保留, 历史在途单通过仍落档案新版本。
 */
@Service
@RequiredArgsConstructor
public class PayrollApprovalWriteService {

    private final ApprovalApplyWriteService approvalWriteService;
    private final PayrollPayBatchMapper payBatchMapper;
    private final PayrollPayslipMapper payslipMapper;
    private final PayrollFactory factory;
    private final PayrollOpLogWriteService opLog;
    private final PayrollBatchScopeValidator batchScope;

    /**
     * 发放批提交审批 (V155 预留 1→2 通道补齐): 批内员工须全在数据范围内 (整批操作, SAL-1097),
     * 批须待发放 (SAL-1082), 建 103 单 (ext 携 batchId, 金额 = 批实发合计), 批置审批中同事务落。
     * 审批通道与直发互斥: 提交后直发口被状态闸挡 (只吃 1)。
     */
    @Transactional
    public Long submitPay(PayrollIdRequest req) {
        PayrollPayBatchEntity batch = PayrollErrorCode.PAY_BATCH_NOT_FOUND.require(
                PayrollZoneSqlSupport.selectById(payBatchMapper, PayrollPayBatchEntity::getId,
                        PayrollPayBatchEntity::getZone, factory.requireId(req.id())));
        List<PayrollPayslipEntity> slips = slipsOf(batch.getId());
        batchScope.checkCoversAll(slips, PayrollPayslipEntity::getEmployeeId);
        if (batch.getStatus() == null
                || batch.getStatus() != PayrollPayBatchStatusEnum.PENDING.code()) {
            throw PayrollErrorCode.PAY_BATCH_STATUS_INVALID.of(
                    PayrollPayBatchStatusEnum.textOf(batch.getStatus()));
        }
        Map<String, Object> ext = new LinkedHashMap<>();
        ext.put(PayrollConstants.PAY_EXT_BATCH_ID, String.valueOf(batch.getId()));
        ApprovalDetailView detail = approvalWriteService.apply(
                new ApprovalApplyRequest(
                        ApprovalTypeEnum.SALARY_PAY.code(), null, null, OaTexts.text(batch.getName()),
                        OaTexts.text(LocalDate.now(OaTime.ZONE)),
                        null, null, null, null, null, OaJsonb.write(ext), batchNetOf(slips), null,
                        null, null, null));
        batch.setStatus(PayrollPayBatchStatusEnum.APPROVING.code());
        PayrollZoneSqlSupport.updateById(payBatchMapper, batch, PayrollPayBatchEntity::getId,
                PayrollPayBatchEntity::getZone);
        opLog.record(PayrollOpModuleEnum.PAY_BATCH, PayrollOpActionEnum.UPDATE,
                OaTexts.text(batch.getName()),
                String.format(PayrollConstants.OP_DETAIL_ADJUST_APPLY, detail.form().id()));
        return detail.form().id();
    }

    /** 批行 (范围闸与金额载荷共用一次取数) */
    private List<PayrollPayslipEntity> slipsOf(Long batchId) {
        return payslipMapper.selectList(PayrollZoneSqlSupport.query(Wrappers.<PayrollPayslipEntity>lambdaQuery()
                .eq(PayrollPayslipEntity::getBatchId, batchId), PayrollPayslipEntity::getZone));
    }

    /** 批实发合计 (建单金额载荷 = 路由金额维条件消费; 空批行折 0) */
    private static BigDecimal batchNetOf(List<PayrollPayslipEntity> slips) {
        return slips.stream()
                .map(slip -> slip.getNetPay() == null ? BigDecimal.ZERO : slip.getNetPay())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
