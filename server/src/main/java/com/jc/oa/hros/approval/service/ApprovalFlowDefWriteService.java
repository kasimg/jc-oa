package com.jc.oa.hros.approval.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.dto.ApprovalFlowDefSaveRequest;
import com.jc.oa.hros.approval.entity.ApprovalFlowDefEntity;
import com.jc.oa.hros.approval.enums.ApprovalDedupModeEnum;
import com.jc.oa.hros.approval.enums.ApprovalEmptyNodeModeEnum;
import com.jc.oa.hros.approval.mapper.ApprovalFlowDefMapper;
import com.jc.oa.hros.approval.util.ApprovalFlowTreeParser;
import com.jc.oa.hros.approval.util.ApprovalFlowTreeParser.FlowItem;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 流程模板保存服务 (V163 定义保存; V172 拆多变体, 刀2 变体体系与发起范围双退役):
 * 每型恰一默认行按型 upsert (部分唯一索引兜底)。发起全员, 树内 initiator 条件只做路由
 * 分流 (ApprovalFlowResolveService), 流程级 scope 两列已 DROP。闸序 = 类型 →
 * 名 → 整树 (parser 单源, 含 initiator 维闸) → 维度 (树内条件 ∈ presetDims 预设集,
 * 按类型/控件/组件推导; condDims 开关机制退役, 列留库不写不清) → 链级配置码 → 落库。
 * 保存口全部显式拒 (APR-1093 族) —— 配置错会导致单据走错人, 不静默折默认。
 */
@Service
@RequiredArgsConstructor
public class ApprovalFlowDefWriteService {

    private final ApprovalFlowDefMapper flowDefMapper;
    private final ApprovalFlowDefValidator flowDefValidator;

    /** 该型默认流程行 (未删; 无定义 null) — 读轨经服务层取 (controller 禁直连 mapper) */
    @Transactional(readOnly = true)
    public ApprovalFlowDefEntity byType(Integer formType) {
        return flowDefMapper.defaultByType(formType);
    }

    /** 保存: 按型 upsert 默认行 (每型恰一, 唯一索引兜底并发); 回库行 */
    @Transactional
    public ApprovalFlowDefEntity save(ApprovalFlowDefSaveRequest req) {
        flowDefValidator.checkTypeAllowed(req.formType());
        flowDefValidator.checkNameRequired(req.name());
        List<FlowItem> tree = ApprovalFlowTreeParser.parse(req.tree());
        flowDefValidator.checkDims(req.formType(), tree);
        flowDefValidator.checkChainModes(req.dedupMode(), req.emptyNodeMode());
        ApprovalFlowDefEntity existing = flowDefMapper.defaultByType(req.formType());
        ApprovalFlowDefEntity entity = existing == null ? new ApprovalFlowDefEntity() : existing;
        applyCommon(entity, req);
        entity.setDefKind(ApprovalConstants.DEF_KIND_DEFAULT);
        if (existing == null) {
            flowDefMapper.insert(entity);
        } else {
            flowDefMapper.updateById(entity);
        }
        return entity;
    }

    /** 名称/树/链级配置落列 (form_type 恒随请求 —— 插入路径必赋值, 更新路径幂等)。
     *  cond_dims 列已退役 (条件维刀): 停写不清, 存量值无人消费 */
    private void applyCommon(ApprovalFlowDefEntity entity, ApprovalFlowDefSaveRequest req) {
        entity.setFormType(req.formType());
        entity.setName(OaTexts.trim(req.name()));
        entity.setTree(req.tree());
        entity.setDedupMode(req.dedupMode() == null
                ? ApprovalDedupModeEnum.KEEP_ALL.code() : req.dedupMode());
        entity.setEmptyNodeMode(req.emptyNodeMode() == null
                ? ApprovalEmptyNodeModeEnum.REJECT.code() : req.emptyNodeMode());
        entity.setEnabled(req.enabled() == null || req.enabled());
    }
}
