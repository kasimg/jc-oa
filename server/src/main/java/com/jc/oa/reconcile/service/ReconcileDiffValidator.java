package com.jc.oa.reconcile.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.reconcile.ReconcileConstants;
import com.jc.oa.reconcile.ReconcileErrorCode;
import com.jc.oa.reconcile.entity.ReconInvoiceDiffEntity;
import com.jc.oa.reconcile.mapper.ReconInvoiceDiffMapper;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper;
import com.jc.oa.reconcile.mapper.ReconcileRefMapper.InvoiceRef;
import com.jc.oa.reconcile.service.ReconcileDiffCalcSupport.Calc;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 逐票差异核对规则闸 (ticket 07): 销项发票定位、差异记录必备、说明/确认状态与依据版本校验、
 * 财务确认权限兜底、确认原因与结论规范化。失败抛域错误码, 服务仅编排与落库。
 */
@Component
@RequiredArgsConstructor
public class ReconcileDiffValidator {

    private final ReconcileRefMapper refMapper;
    private final ReconInvoiceDiffMapper diffMapper;
    private final PointGate pointGate;
    private final RoleViewSource roles;

    /** 解析发票 id 并取销项发票 (不存在/已删除/非销项 → RCN-0001) */
    public InvoiceRef requireSalesInvoice(String rawId) {
        Long id = invoiceIdOf(rawId);
        InvoiceRef inv = refMapper.invoiceById(id);
        if (inv == null || !Integer.valueOf(ReconcileConstants.DIRECTION_SALES).equals(inv.direction())) {
            throw ReconcileErrorCode.INVOICE_NOT_FOUND.of();
        }
        return inv;
    }

    /** 写链钩子用: 销项发票存在即返回, 否则 null (非销项/空 id 静默跳过, 不阻断原业务) */
    public InvoiceRef salesInvoiceOrNull(Long invoiceId) {
        if (invoiceId == null) {
            return null;
        }
        InvoiceRef inv = refMapper.invoiceById(invoiceId);
        if (inv == null || !Integer.valueOf(ReconcileConstants.DIRECTION_SALES).equals(inv.direction())) {
            return null;
        }
        return inv;
    }

    /** 按发票 id 取核对状态行 (缺 → RCN-0002) */
    public ReconInvoiceDiffEntity requireDiff(Long invoiceId) {
        ReconInvoiceDiffEntity row = invoiceId == null ? null
                : diffMapper.selectOne(Wrappers.<ReconInvoiceDiffEntity>lambdaQuery()
                        .eq(ReconInvoiceDiffEntity::getInvoiceId, invoiceId)
                        .last("limit 1"));
        if (row == null) {
            throw ReconcileErrorCode.DIFF_NOT_FOUND.of();
        }
        return row;
    }

    /** 差异说明非空 (空白 → RCN-0006) */
    public String requireNote(String raw) {
        String note = OaTexts.trim(raw);
        if (!OaTexts.hasText(note)) {
            throw ReconcileErrorCode.EXPLAIN_NOTE_REQUIRED.of();
        }
        return note;
    }

    /** 说明前校验: 依据未变且当前处于待确认差异 (依据变 → RCN-0008, 状态不符 → RCN-0007) */
    public void requireExplainable(ReconInvoiceDiffEntity diff, Calc calc) {
        if (!Objects.equals(diff.getBasisKey(), calc.basisKey())) {
            throw ReconcileErrorCode.EXPLAIN_STALE.of();
        }
        if (!ReconcileConstants.CHECK_TO_CONFIRM.equals(diff.getCheckState())) {
            throw ReconcileErrorCode.EXPLAIN_NOT_ALLOWED.of();
        }
    }

    /**
     * 财务确认前校验 (过期拦截优先): 实时依据须与库内一致且请求 basisVersion 为最新 → 否则 RCN-0003;
     * 仅待确认非零差异可确认 → 否则 RCN-0004; 确认原因必填 → 否则 RCN-0005。
     */
    public void requireConfirmable(ReconInvoiceDiffEntity diff, Calc calc, Integer reqBasisVersion,
            String reason) {
        requireFreshBasis(diff, calc, reqBasisVersion);
        requirePendingDiff(diff, calc);
        requireConfirmReason(reason);
    }

    private void requireFreshBasis(ReconInvoiceDiffEntity diff, Calc calc, Integer reqBasisVersion) {
        int storedVersion = diff.getBasisVersion() == null ? 1 : diff.getBasisVersion();
        if (!Objects.equals(diff.getBasisKey(), calc.basisKey())
                || reqBasisVersion == null || reqBasisVersion != storedVersion) {
            throw ReconcileErrorCode.BASIS_STALE.of();
        }
    }

    private void requirePendingDiff(ReconInvoiceDiffEntity diff, Calc calc) {
        boolean pending = ReconcileConstants.CHECK_TO_CONFIRM.equals(diff.getCheckState())
                && calc.diffAmount() != null && calc.diffAmount().signum() != 0;
        if (!pending) {
            throw ReconcileErrorCode.NOT_CONFIRMABLE.of();
        }
    }

    private void requireConfirmReason(String reason) {
        if (!OaTexts.hasText(OaTexts.trim(reason))) {
            throw ReconcileErrorCode.CONFIRM_REASON_REQUIRED.of();
        }
    }

    /** 商务基线仅可查看/处理自己负责项目的差异 (财务/管理员等不受限); 越权 → RCN-0010 */
    public void requireVisibleProject(String projectCode) {
        RoleView role = roles.current();
        if (role == null) {
            throw ReconcileErrorCode.DIFF_FORBIDDEN.of();
        }
        if (!ReconcileConstants.BASE_BUSINESS.equals(role.base())) {
            return;
        }
        if (!refMapper.projectCodesByBizOwner(OaTexts.text(role.nickname())).contains(projectCode)) {
            throw ReconcileErrorCode.DIFF_FORBIDDEN.of();
        }
    }

    /** 财务确认权限服务侧兜底 (仅财务/管理员持 reconcile.confirm; 写闸之外再加一道) */
    public void requireFinanceConfirm() {
        if (!pointGate.holds(ReconcileConstants.CONFIRM_POINT)) {
            throw ReconcileErrorCode.CONFIRM_FINANCE_ONLY.of();
        }
    }

    /** 乐观锁 CAS 更新影响行数校验: 非 1 行 = 版本已变 → RCN-0012 */
    public void requireCasUpdated(int updated) {
        if (updated != 1) {
            throw ReconcileErrorCode.VERSION_CONFLICT.of();
        }
    }

    /** 确认结论规范化 (缺省「接受差异」; 超长截到列宽) */
    public String conclusionOf(String raw, String defaultConclusion) {
        String text = OaTexts.trim(raw);
        if (!OaTexts.hasText(text)) {
            return defaultConclusion;
        }
        return text.length() > 255 ? text.substring(0, 255) : text;
    }

    private static Long invoiceIdOf(String raw) {
        Long id = OaTexts.longOr(OaTexts.trim(raw), null);
        if (id == null) {
            throw ReconcileErrorCode.INVOICE_NOT_FOUND.of();
        }
        return id;
    }
}
