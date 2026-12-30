package com.jc.oa.settle.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.service.NotifyWriteService;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.mapping.SettleMapping;
import com.jc.oa.settle.notify.SettleNotifyTemplateSource;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 结算流转通知入口: 每个状态动作给一个语义方法, 业务服务只管在正确时点调用。
 * 变量/受众/渠道全部下沉到通知基座, 本类只把结算单转成类型化变量集 + scope。
 */
@Component
@RequiredArgsConstructor
public class SettleApplyNotifier {

    private final NotifyWriteService notifyWriteService;

    /** 提交/草稿提交/重新提交 → 项目商务负责人 */
    public void submitted(SettleApplyEntity row) {
        notifyWriteService.send(SettleNotifyTemplateSource.SUBMITTED, applyVars(row), scopeOf(row));
    }

    /** 商务通过 → 供应商确认 */
    public void supplierConfirm(SettleApplyEntity row) {
        notifyWriteService.send(SettleNotifyTemplateSource.SUPPLIER_CONFIRM, applyVars(row), scopeOf(row));
    }

    /** 供应商确认后 → 总经办审批权限人 */
    public void gm(SettleApplyEntity row) {
        notifyWriteService.send(SettleNotifyTemplateSource.GM, applyVars(row), scopeOf(row));
    }

    /** 总经办通过后 → 财务审批权限人 */
    public void fin(SettleApplyEntity row) {
        notifyWriteService.send(SettleNotifyTemplateSource.FIN, applyVars(row), scopeOf(row));
    }

    /** 已结算 → 发起人 + 供应商 */
    public void done(SettleApplyEntity row) {
        notifyWriteService.send(SettleNotifyTemplateSource.DONE, applyVars(row), scopeOf(row));
    }

    /** 任一节点驳回 → 发起人 (node = 驳回节点名, reason = 驳回意见) */
    public void rejected(SettleApplyEntity row, String node, String reason) {
        SettleNotifyTemplateSource.RejectVars vars = new SettleNotifyTemplateSource.RejectVars(
                OaTexts.text(row.getCode()), OaTexts.text(node), OaTexts.text(reason));
        notifyWriteService.send(SettleNotifyTemplateSource.REJECTED, vars, scopeOf(row));
    }


    /** 商务通过批 → 每行一条 supplier_confirm (按行发送, ADMIN 路由随发送粒度) */
    public void supplierConfirmBatch(List<SettleApplyEntity> rows) {
        rows.forEach(this::supplierConfirm);
    }

    /** 全员确认批 → 代表行 (id 最小) 一条 settle_apply_gm */
    public void gmBatch(List<SettleApplyEntity> rows) {
        gm(repOf(rows));
    }

    /** 总经办通过批 → 代表行一条 settle_apply_fin */
    public void finBatch(List<SettleApplyEntity> rows) {
        fin(repOf(rows));
    }

    /**
     * 财务通过批 → 代表行按全 scope 一条 (发起人 + 管理员), 其余每行只带 supplierId 的 scope 一条
     * (各家供应商一条, 发起人受众不重复; ADMIN 路由随发送粒度照发)。
     */
    public void doneBatch(List<SettleApplyEntity> rows) {
        SettleApplyEntity rep = repOf(rows);
        done(rep);
        for (SettleApplyEntity row : rows) {
            if (row != rep) {
                notifyWriteService.send(SettleNotifyTemplateSource.DONE, applyVars(row), supplierScopeOf(row));
            }
        }
    }

    /** 驳回批 (任一节点, 含门户供应商驳回) → 代表行一条 settle_rejected */
    public void rejectedBatch(List<SettleApplyEntity> rows, String node, String reason) {
        rejected(repOf(rows), node, reason);
    }

    /**
     * 商务退回 (status 2/3/4) → 同批各供应商门户账号各一条专用通知 (不发给总经办/财务);
     * 逐行原因取生效原因 map, 只带 supplierId scope 命中 SUPPLIER 受众.
     */
    public void bizReturnedToSuppliers(List<SettleApplyEntity> rows, Map<Long, String> reasons) {
        for (SettleApplyEntity row : rows) {
            SettleNotifyTemplateSource.RejectVars vars = new SettleNotifyTemplateSource.RejectVars(
                    OaTexts.text(row.getCode()), SettleConstants.NODE_BIZ_RETURN,
                    OaTexts.text(reasons.get(row.getId())));
            notifyWriteService.send(SettleNotifyTemplateSource.BIZ_RETURNED, vars, supplierScopeOf(row));
        }
    }

    /** 整批推进到 next 后按批去重发对应节点通知 */
    public void advancedBatch(List<SettleApplyEntity> rows, int next) {
        switch (next) {
            case 2 -> supplierConfirmBatch(rows);
            case 3 -> gmBatch(rows);
            case 4 -> finBatch(rows);
            case 5 -> doneBatch(rows);
            default -> {
            }
        }
    }

    private static SettleNotifyTemplateSource.ApplyVars applyVars(SettleApplyEntity row) {
        return new SettleNotifyTemplateSource.ApplyVars(OaTexts.text(row.getCode()),
                OaTexts.text(row.getProjectName()), OaTexts.text(row.getSupplierName()),
                OaTexts.text(row.getPeriod()), SettleMapping.money(row.getAmountTotal()),
                OaTexts.text(row.getInitiatorName()));
    }

    /** 代表行 = 批内 id 最小行 (锁批已按 id 升序) */
    private static SettleApplyEntity repOf(List<SettleApplyEntity> rows) {
        return rows.get(0);
    }

    /** 已完成通知的其余行 scope: 只带 supplierId (只命中 SUPPLIER 受众) */
    private static Map<String, Object> supplierScopeOf(SettleApplyEntity row) {
        Map<String, Object> scope = new LinkedHashMap<>();
        scope.put(NotifyConstants.SCOPE_SUPPLIER_ID, row.getSupplierId());
        return scope;
    }

    private static Map<String, Object> scopeOf(SettleApplyEntity row) {
        Map<String, Object> scope = new LinkedHashMap<>();
        scope.put(NotifyConstants.SCOPE_INITIATOR_ID, row.getCreatedBy());
        scope.put(NotifyConstants.SCOPE_INITIATOR_NAME, row.getInitiatorName());
        scope.put(NotifyConstants.SCOPE_SUPPLIER_ID, row.getSupplierId());
        scope.put(NotifyConstants.SCOPE_PROJECT_ID, row.getProjectId());
        return scope;
    }
}
