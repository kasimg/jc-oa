package com.jc.oa.baseoperating.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.baseoperating.dto.BasePortalPayrollManualBaseSalaryRequest;
import com.jc.oa.baseoperating.dto.BasePortalPayrollSealRequest;
import com.jc.oa.baseoperating.dto.BasePortalPayrollUnsealRequest;
import com.jc.oa.baseoperating.entity.BasePortalPayrollFreezeEntity;
import com.jc.oa.baseoperating.entity.BasePortalPayrollManualItemEntity;
import com.jc.oa.baseoperating.mapper.BasePortalPayrollFreezeMapper;
import com.jc.oa.baseoperating.mapper.BasePortalPayrollManualItemMapper;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.security.ActorUtils;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地门户自然月计薪单与封账硬冻结服务（07 号工单 / ADR 0031）：
 * - 按 (zone=2, base_id, ym) 维护计薪封账状态、封账版本、工资条批与发薪批联动；
 * - 支持初期手动填写基本工资项目，封账后硬冻结拒绝改删；
 * - 仅未进入发薪批前允许反封账（必填原因），已发薪走次月补贴/扣款。
 */
@Service
@RequiredArgsConstructor
public class BasePortalPayrollWriteService {

    public record PayrollRowView(
            String id,
            String userId,
            String empName,
            String empNo,
            String deptName,
            BigDecimal baseSalary,
            BigDecimal perfAmount,
            BigDecimal attendanceDeduct,
            BigDecimal subsidyOrPenalty,
            BigDecimal grossPay,
            BigDecimal netPay,
            BigDecimal approvedYieldQty,
            boolean attSealed,
            boolean sealed,
            int sealVersion,
            String slipBatchStatus,
            String payBatchStatus,
            String payBatchId,
            boolean historicalReadOnly) {
    }

    private final BaseAccessScopeService scopeService;
    private final BasePortalContextService contextService;
    private final BasePortalMonthFreezeGuard freezeGuard;
    private final BasePortalPayrollFreezeMapper freezeMapper;
    private final BasePortalPayrollManualItemMapper manualItemMapper;

    @Transactional(readOnly = true)
    public List<PayrollRowView> listPayroll(Long baseId, String ymStr) {
        long verified = requirePayrollManagerBase(baseId);
        YearMonth ym = parseYearMonth(ymStr);
        boolean attSealed = freezeGuard.isAttendanceSealed(verified, ym);
        BasePortalPayrollFreezeEntity freeze = findFreeze(verified, ym.toString());
        List<BasePortalPayrollManualItemEntity> items = manualItemMapper.selectList(
                Wrappers.<BasePortalPayrollManualItemEntity>lambdaQuery()
                        .eq(BasePortalPayrollManualItemEntity::getZone, BaseOperatingConstants.PORTAL_ZONE)
                        .eq(BasePortalPayrollManualItemEntity::getBaseId, verified)
                        .eq(BasePortalPayrollManualItemEntity::getYm, ym.toString()));
        Map<Long, BasePortalPayrollManualItemEntity> byUser = new LinkedHashMap<>();
        for (BasePortalPayrollManualItemEntity item : items) {
            byUser.put(item.getUserId(), item);
        }
        return byUser.values().stream()
                .map(item -> toPayrollRow(item, attSealed, freeze, ym))
                .toList();
    }

    private static PayrollRowView toPayrollRow(BasePortalPayrollManualItemEntity item,
            boolean attSealed, BasePortalPayrollFreezeEntity freeze, YearMonth ym) {
        boolean payrollSealed = freeze != null && Boolean.TRUE.equals(freeze.getPayrollSealed());
        int sealVersion = freeze == null || freeze.getSealVersion() == null ? 0 : freeze.getSealVersion();
        String slipStatus = freeze == null || freeze.getSlipBatchStatus() == null ? "none" : freeze.getSlipBatchStatus();
        String payStatus = freeze == null || freeze.getPayBatchStatus() == null ? "none" : freeze.getPayBatchStatus();
        String payBatchId = freeze == null || freeze.getPayBatchId() == null ? "" : freeze.getPayBatchId();
        boolean historicalReadOnly = payrollSealed && ym.isBefore(YearMonth.from(OaTime.today()));
        BigDecimal baseSalary = item.getBaseSalary() == null ? BigDecimal.ZERO : item.getBaseSalary();
        return new PayrollRowView(
                String.valueOf(item.getId()), String.valueOf(item.getUserId()),
                "员工#" + item.getUserId(), "", "", baseSalary,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                baseSalary, baseSalary, BigDecimal.ZERO,
                attSealed, payrollSealed, sealVersion, slipStatus, payStatus, payBatchId,
                historicalReadOnly);
    }

    @Transactional(rollbackFor = Exception.class)
    public void sealPayroll(BasePortalPayrollSealRequest req) {
        long baseId = requirePayrollManagerBase(req.baseId());
        YearMonth ym = parseYearMonth(req.ym());
        BasePortalPayrollFreezeEntity existing = findFreeze(baseId, ym.toString());
        if (existing != null && Boolean.TRUE.equals(existing.getPayrollSealed())) {
            throw BaseOperatingErrorCode.PORTAL_PAYROLL_MONTH_SEALED.of();
        }
        Long actorId = ActorUtils.require().userId();
        if (existing == null) {
            BasePortalPayrollFreezeEntity row = new BasePortalPayrollFreezeEntity();
            row.setZone(BaseOperatingConstants.PORTAL_ZONE);
            row.setBaseId(baseId);
            row.setYm(ym.toString());
            row.setPayrollSealed(Boolean.TRUE);
            row.setSealVersion(1);
            row.setSlipBatchStatus("none");
            row.setPayBatchStatus("none");
            row.setPayBatchId("");
            row.setSealedAt(OaTime.now());
            row.setSealedBy(actorId);
            freezeMapper.insert(row);
        } else {
            int nextVer = (existing.getSealVersion() == null ? 0 : existing.getSealVersion()) + 1;
            existing.setPayrollSealed(Boolean.TRUE);
            existing.setSealVersion(nextVer);
            existing.setSealedAt(OaTime.now());
            existing.setSealedBy(actorId);
            freezeMapper.updateById(existing);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void unsealPayroll(BasePortalPayrollUnsealRequest req) {
        long baseId = requirePayrollManagerBase(req.baseId());
        YearMonth ym = parseYearMonth(req.ym());
        if (req.reason() == null || req.reason().isBlank()) {
            throw BaseOperatingErrorCode.PORTAL_UNSEAL_REASON_REQUIRED.of();
        }
        BasePortalPayrollFreezeEntity existing = findFreeze(baseId, ym.toString());
        if (existing == null || !Boolean.TRUE.equals(existing.getPayrollSealed())) {
            throw BaseOperatingErrorCode.PORTAL_PAYROLL_MONTH_SEALED.withPrefix("", "当前月份尚未计薪封账");
        }
        assertUnsealAllowed(existing.getPayBatchStatus(), existing.getPayBatchId());

        existing.setPayrollSealed(Boolean.FALSE);
        existing.setUnsealedAt(OaTime.now());
        existing.setUnsealedBy(ActorUtils.require().userId());
        existing.setUnsealReason(req.reason().trim());
        freezeMapper.updateById(existing);
    }

    @Transactional(rollbackFor = Exception.class)
    public void saveManualBaseSalary(BasePortalPayrollManualBaseSalaryRequest req) {
        long baseId = requirePayrollManagerBase(req.baseId());
        YearMonth ym = parseYearMonth(req.ym());
        freezeGuard.assertWritable(baseId, ym);
        validateManualBaseSalary(req.baseSalary());

        BasePortalPayrollManualItemEntity existing = manualItemMapper.selectOne(
                Wrappers.<BasePortalPayrollManualItemEntity>lambdaQuery()
                        .eq(BasePortalPayrollManualItemEntity::getZone, BaseOperatingConstants.PORTAL_ZONE)
                        .eq(BasePortalPayrollManualItemEntity::getBaseId, baseId)
                        .eq(BasePortalPayrollManualItemEntity::getYm, ym.toString())
                        .eq(BasePortalPayrollManualItemEntity::getUserId, req.userId())
                        .last("LIMIT 1"));
        Long actorId = ActorUtils.require().userId();
        if (existing == null) {
            BasePortalPayrollManualItemEntity row = new BasePortalPayrollManualItemEntity();
            row.setZone(BaseOperatingConstants.PORTAL_ZONE);
            row.setBaseId(baseId);
            row.setYm(ym.toString());
            row.setUserId(req.userId());
            row.setBaseSalary(req.baseSalary());
            row.setReason(req.reason());
            row.setOperatorId(actorId);
            manualItemMapper.insert(row);
        } else {
            existing.setBaseSalary(req.baseSalary());
            existing.setReason(req.reason());
            existing.setOperatorId(actorId);
            manualItemMapper.updateById(existing);
        }
    }

    /** 纯函数：已进入发薪批或已发薪禁止反封账 */
    public static void assertUnsealAllowed(String payBatchStatus, String payBatchId) {
        boolean hasBatchId = payBatchId != null && !payBatchId.isBlank();
        boolean inPayBatch = "created".equalsIgnoreCase(payBatchStatus)
                || "paid".equalsIgnoreCase(payBatchStatus);
        if (hasBatchId || inPayBatch) {
            throw BaseOperatingErrorCode.PORTAL_PAYROLL_IN_PAY_BATCH.of();
        }
    }

    /** 纯函数：基本工资须大于等于 0 */
    public static void validateManualBaseSalary(BigDecimal baseSalary) {
        if (baseSalary == null || baseSalary.compareTo(BigDecimal.ZERO) < 0) {
            throw BaseOperatingErrorCode.PORTAL_BASE_SALARY_INVALID.of();
        }
    }

    private BasePortalPayrollFreezeEntity findFreeze(Long baseId, String ym) {
        return freezeMapper.selectOne(
                Wrappers.<BasePortalPayrollFreezeEntity>lambdaQuery()
                        .eq(BasePortalPayrollFreezeEntity::getZone, BaseOperatingConstants.PORTAL_ZONE)
                        .eq(BasePortalPayrollFreezeEntity::getBaseId, baseId)
                        .eq(BasePortalPayrollFreezeEntity::getYm, ym)
                        .last("LIMIT 1"));
    }

    private long requirePayrollManagerBase(Long baseId) {
        long verified = scopeService.requireBaseAccess(baseId);
        String role = contextService.context(verified).portalRole();
        if (!BaseOperatingConstants.PORTAL_ROLE_BASE_MANAGER.equals(role)
                && !BaseOperatingConstants.PORTAL_ROLE_HQ_MULTI.equals(role)) {
            throw BaseOperatingErrorCode.PORTAL_PAYROLL_FORBIDDEN.of();
        }
        return verified;
    }

    private static YearMonth parseYearMonth(String ym) {
        try {
            return YearMonth.parse(ym);
        } catch (Exception ex) {
            throw BaseOperatingErrorCode.TASK_YM_INVALID.of();
        }
    }
}
