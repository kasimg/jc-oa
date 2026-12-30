package com.jc.oa.settle.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.accounting.ProjectAccountingConstants;
import com.jc.oa.accounting.service.ProjectAccountingWriteService;
import com.jc.oa.ar.service.ArInvoiceLinkWriteService;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.DupKeyGuard;
import com.jc.oa.project.service.ProjectCrossWriteService;
import com.jc.oa.reconcile.service.ReconcileDiffRecheckWriteService;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.dto.SettleCustomerSaveRequest;
import com.jc.oa.settle.dto.SettleCustomerView;
import com.jc.oa.settle.entity.SettleCustomerEntity;
import com.jc.oa.settle.entity.SettleCustomerLineEntity;
import com.jc.oa.settle.factory.SettleCustomerFactory;
import com.jc.oa.settle.mapper.SettleCustomerMapper;
import com.jc.oa.settle.mapper.SettleProjectRefMapper;
import com.jc.oa.settle.mapping.SettleCustomerPeriodMapping;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 客户结算写服务 (POST /api/settle/customer-save): 业务闸 requireBizViewer → 归属月/起止日期校验 →
 * 按客户计价项生成明细快照 (同项可多行, 行 id 标识身份见 {@link SettleCustomerLineWriter}) →
 * 新建或更正原记录 (敏感字段更正必填原因 STL-0054, 时间线同事务留痕)。
 * 项目×归属月仅一张客户结算: 新建/迁月先在咨询锁内占用校验 (STL-0063), 存量同月多笔只允许
 * 按原记录逐笔更正; 金额按逐行最终入账金额相加 (ADR 0005); 含税总额模式只计确认总额, 不叠加/推导明细。
 */
@Transactional
@Service
@RequiredArgsConstructor
public class SettleCustomerWriteService {

    private final SettleCustomerMapper customerMapper;
    private final SettleCustomerFactory factory;
    private final SettleCustomerValidator validator;
    private final SettleCustomerPeriodValidator periodValidator;
    private final SettleBizApproveGate bizGate;
    private final SettleCustomerQueryService queryService;
    private final SettleCustomerLineWriter lineWriter;
    private final SettleCustomerTrailWriter trailWriter;
    private final ReconcileDiffRecheckWriteService reconcileSync;
    private final ArInvoiceLinkWriteService arLinkWrite;
    private final ProjectAccountingWriteService accounting;
    private final SettlePricingHistoryHook pricingHistoryHook;
    private final ProjectCrossWriteService projectWindow;

    /** 保存/更正客户结算期 (响应 = 归属月读口视图形状) */
    public SettleCustomerView save(SettleCustomerSaveRequest req) {
        SettleProjectRefMapper.CustomerProjRef project = lockAndReloadProject(req.project());
        validator.requireCustomerNotDeleting(project.customerId());
        validator.requireProjectNotDeleting(project.pid());
        bizGate.requireBizViewer(project.pid());
        SettleCustomerEntity existing = periodValidator.requireExisting(req.recordId(), project.pid());
        periodValidator.requireVersion(req.version(), existing);
        String month = periodValidator.resolveMonth(req, existing);
        Long currentId = existing == null ? null : existing.getId();
        SettleCustomerPeriodValidator.DateRange dates = periodValidator.resolveDates(req, existing);
        String mode = periodValidator.resolveMode(req, existing);
        List<SettleCustomerLineEntity> oldLines = existing == null ? List.of()
                : lineWriter.linesOf(existing.getId());
        List<SettleCustomerLineWriter.Draft> drafts =
                lineWriter.drafts(project, req, mode, oldLines, existing != null);
        BigDecimal total = totalOf(req, existing, mode, drafts);
        String remark = resolveRemark(req.remark(), existing);
        SettleCustomerPeriodDiffSupport.ChangeSet change = SettleCustomerPeriodDiffSupport.withHeadRemark(
                lineWriter.changeSet(existing, month, dates, mode, total, oldLines, drafts),
                existing == null ? "" : existing.getRemark(), remark);
        periodValidator.requireCorrectionReason(existing != null && change.sensitiveChanged(), req.reason());
        if (existing != null && !change.anyChanged()) {
            return queryService.loadView(project, month);
        }
        if (existing == null || !month.equals(existing.getPeriod())) {
            periodValidator.lockAndRequireMonthFree(project.pid(), month, currentId);
        }
        SettleCustomerEntity saved = persist(project, existing, month, dates, mode, total, remark);
        lineWriter.syncLines(saved.getId(), drafts, oldLines);
        recordTrail(project, existing, saved, dates, change, req.reason());
        pricingHistoryHook.recordCustomerSaved(saved, lineWriter.linesOf(saved.getId()),
                existing != null, req.reason());
        if (existing != null) {
            arLinkWrite.syncSettleAmount(saved.getId(), saved.getAmountTotal());
            reconcileSync.recheckForSettle(saved.getId());
        }
        accounting.recompute(project.pid(), ProjectAccountingConstants.TRIGGER_CUSTOMER_SETTLE);
        return queryService.loadView(project, month);
    }

    /** 先锁项目行并记锁定事实, 再重读项目取最新归属快照 (与换客户保存串行化) */
    private SettleProjectRefMapper.CustomerProjRef lockAndReloadProject(String code) {
        SettleProjectRefMapper.CustomerProjRef seed = validator.requireProject(code);
        projectWindow.recordCustomerSettle(seed.pid());
        return validator.requireProject(code);
    }

    /** 本期入账金额: 含税总额模式取客户确认总额, 明细模式取逐行舍入后合计 */
    private BigDecimal totalOf(SettleCustomerSaveRequest req, SettleCustomerEntity existing,
            String mode, List<SettleCustomerLineWriter.Draft> drafts) {
        if (SettleCustomerPeriodMapping.isGross(mode)) {
            return periodValidator.requireGrossTotal(req, existing);
        }
        return lineWriter.totalOf(drafts);
    }

    /** 结算说明: 缺省 (null) 更正保留原说明; 空串清除 */
    private static String resolveRemark(String raw, SettleCustomerEntity existing) {
        if (raw == null) {
            return existing == null ? null : existing.getRemark();
        }
        return OaTexts.blankToNull(raw);
    }

    /** 落库: 新建采集归属快照; 更正保留原快照并 CAS 递增版本 */
    private SettleCustomerEntity persist(SettleProjectRefMapper.CustomerProjRef project,
            SettleCustomerEntity existing, String month, SettleCustomerPeriodValidator.DateRange dates,
            String mode, BigDecimal total, String remark) {
        if (existing == null) {
            List<String> owners = SettleCustomerPeriodMapping.ownersOf(project.pbiz(), project.pbiz1());
            SettleCustomerEntity created = factory.period(project, month, dates.startOn(),
                    dates.endOn(), mode, total, owners, remark, SettleSession.currentName());
            DupKeyGuard.guard(() -> customerMapper.insert(created), SettleErrorCode.DUP_UKS);
            return created;
        }
        existing.setPeriod(month);
        existing.setStartOn(dates.startOn());
        existing.setEndOn(dates.endOn());
        existing.setSettlementMode(mode);
        existing.setAmountTotal(total);
        existing.setRemark(null);
        int currentVersion = existing.getVersion() == null ? 1 : existing.getVersion();
        existing.setVersion(currentVersion + 1);
        int[] updated = new int[1];
        DupKeyGuard.guard(() -> updated[0] = customerMapper.update(existing,
                Wrappers.<SettleCustomerEntity>lambdaUpdate()
                        .eq(SettleCustomerEntity::getId, existing.getId())
                        .eq(SettleCustomerEntity::getVersion, currentVersion)
                        .set(SettleCustomerEntity::getRemark, remark)),
                SettleErrorCode.DUP_UKS);
        periodValidator.requireVersionUpdated(updated[0]);
        return existing;
    }

    private void recordTrail(SettleProjectRefMapper.CustomerProjRef project,
            SettleCustomerEntity existing, SettleCustomerEntity saved,
            SettleCustomerPeriodValidator.DateRange dates,
            SettleCustomerPeriodDiffSupport.ChangeSet change, String reason) {
        LocalDate occurredOn = dates.endOn() != null ? dates.endOn() : saved.getEndOn();
        String projectName = OaTexts.firstNonBlank(saved.getSnapshotProjectName(), project.pname());
        String action = existing == null ? "CREATE" : "CORRECT";
        String trailReason = existing == null
                ? OaTexts.firstNonBlank(OaTexts.trim(reason), SettleCustomerPeriodDiffSupport.DEFAULT_CREATE_REASON)
                : OaTexts.trim(reason);
        int version = saved.getVersion() == null ? 1 : saved.getVersion();
        trailWriter.record(saved.getId(), version, project.pcode(), projectName, occurredOn,
                action, trailReason, change.changes());
    }
}
