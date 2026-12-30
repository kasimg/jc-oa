package com.jc.oa.reconcile.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.reconcile.ReconcileConstants;
import com.jc.oa.reconcile.dto.ReconInvoiceDiffView;
import com.jc.oa.reconcile.entity.ReconInvoiceDiffEntity;
import com.jc.oa.reconcile.factory.ReconcileDiffFactory;
import com.jc.oa.reconcile.mapper.ReconInvoiceDiffEventMapper;
import com.jc.oa.reconcile.mapper.ReconInvoiceDiffMapper;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper.InvoiceRef;
import com.jc.oa.reconcile.service.ReconcileDiffCalcSupport.Calc;
import com.jc.oa.reconcile.service.ReconcileDiffCalcSupport.Next;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 逐票结算开票差异自动重核写服务 (ticket 07): 开票/关联/解除关联/发票更正/客户结算更正后同事务重核。
 * 作为跨域触发门面被 ar/settle 写服务注入 (只暴露 recheckInvoice/recheckForSettle/recheckRequired)。
 * 首次相符不创建差异事项 (进度空); 非零差额待确认/待处理; 依据变化仍差异回到待确认/待处理并清当前
 * 有效说明与确认 (旧快照与事件保留); 差额消失一致/已解决; 失去关联待关联结算/待办。
 */
@Service
@RequiredArgsConstructor
public class ReconcileDiffRecheckWriteService {

    private final ReconcileRefMapper refMapper;
    private final ReconInvoiceDiffMapper diffMapper;
    private final ReconInvoiceDiffEventMapper eventMapper;
    private final ReconcileDiffValidator validator;
    private final ReconcileDiffFactory factory;
    private final ReconcileDiffTrailWriter trailWriter;
    private final ReconcileDiffQueryService queryService;
    private final RoleViewSource roles;

    /** 跨域钩子: 重核单张销项发票 (非销项/不存在静默跳过, 不阻断原业务) */
    @Transactional
    public void recheckInvoice(Long invoiceId) {
        InvoiceRef inv = validator.salesInvoiceOrNull(invoiceId);
        if (inv == null) {
            return;
        }
        applyRecheck(inv);
    }

    /** 跨域钩子: 客户结算期变更后重核其关联发票 */
    @Transactional
    public void recheckForSettle(Long settleCustomerId) {
        if (settleCustomerId == null) {
            return;
        }
        for (Long invoiceId : refMapper.invoiceIdsBySettle(settleCustomerId)) {
            recheckInvoice(invoiceId);
        }
    }

    /** 手动重新核对 (POST /api/reconcile/diff-recheck): 校验发票后重算并返回最新行 */
    @Transactional
    public ReconInvoiceDiffView recheckRequired(String rawInvoiceId) {
        InvoiceRef inv = validator.requireSalesInvoice(rawInvoiceId);
        validator.requireVisibleProject(inv.projectCode());
        applyRecheck(inv);
        return queryService.rowOf(inv.id(), roles.current());
    }

    private void applyRecheck(InvoiceRef inv) {
        // 按发票主键事务级咨询锁: 并发首插与更新串行, 消除首插 500 与上游写事务互相回滚
        diffMapper.lockByInvoice(inv.id());
        for (int attempt = 0; ; attempt++) {
            Calc calc = ReconcileDiffCalcSupport.calc(inv, refMapper.linksByInvoice(inv.id()));
            ReconInvoiceDiffEntity existing = diffMapper.selectOne(
                    Wrappers.<ReconInvoiceDiffEntity>lambdaQuery()
                            .eq(ReconInvoiceDiffEntity::getInvoiceId, inv.id()).last("limit 1"));
            Next next = ReconcileDiffCalcSupport.next(existing, calc);
            if (existing == null) {
                insertNew(inv, calc, next);
                return;
            }
            boolean significant = next.basisChanged() || next.stateChanged() || next.diffChanged();
            if (!significant && !metadataChanged(existing, inv)) {
                return;
            }
            String oldCheck = existing.getCheckState();
            String oldProgress = existing.getProgressState();
            String oldPair = ReconcileDiffCalcSupport.pair(oldCheck, oldProgress);
            int expected = existing.getLockVersion() == null ? 0 : existing.getLockVersion();
            factory.apply(existing, inv, calc, next);
            existing.setLockVersion(expected + 1);
            int updated = diffMapper.update(existing, Wrappers.<ReconInvoiceDiffEntity>lambdaUpdate()
                    .eq(ReconInvoiceDiffEntity::getId, existing.getId())
                    .eq(ReconInvoiceDiffEntity::getLockVersion, expected));
            if (updated == 1) {
                if (significant) {
                    recordRecheckEvent(existing, oldCheck, oldProgress, oldPair, next.reason());
                }
                return;
            }
            if (attempt >= 2) {
                validator.requireCasUpdated(updated);
            }
        }
    }

    private void insertNew(InvoiceRef inv, Calc calc, Next next) {
        ReconInvoiceDiffEntity row = factory.create(inv, calc, next);
        diffMapper.insert(row);
        String actor = ActorUtils.nicknameOrSystem();
        eventMapper.insert(factory.event(row, ReconcileConstants.EVENT_CREATED, "", "",
                next.reason(), actor));
        trailWriter.recordRecheck(row, "CREATE", "", next.reason());
    }

    private void recordRecheckEvent(ReconInvoiceDiffEntity row, String oldCheck, String oldProgress,
            String oldPair, String reason) {
        String actor = ActorUtils.nicknameOrSystem();
        eventMapper.insert(factory.event(row, ReconcileConstants.EVENT_RECHECK, oldCheck, oldProgress,
                reason, actor));
        trailWriter.recordRecheck(row, "RECHECK", oldPair, reason);
    }

    private static boolean metadataChanged(ReconInvoiceDiffEntity existing, InvoiceRef inv) {
        return !Objects.equals(OaTexts.text(existing.getInvoiceNo()), OaTexts.text(inv.invoiceNo()))
                || !Objects.equals(OaTexts.text(existing.getProjectCode()), OaTexts.text(inv.projectCode()))
                || !Objects.equals(OaTexts.text(existing.getProjectName()), OaTexts.text(inv.projectName()))
                || !Objects.equals(OaTexts.text(existing.getCustomerName()), OaTexts.text(inv.customerName()))
                || !Objects.equals(existing.getInvoiceVersion(), inv.version());
    }
}
