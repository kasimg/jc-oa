package com.jc.oa.hros.approval.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.hros.approval.entity.ApprovalFlowDefEntity;
import com.jc.oa.hros.approval.entity.ApprovalRouteEntity;
import com.jc.oa.hros.approval.mapper.ApprovalFlowDefMapper;
import com.jc.oa.hros.approval.mapper.ApprovalRouteMapper;
import com.jc.oa.hros.approval.util.ApprovalFlowLabelRefsUtils;
import com.jc.oa.hros.org.service.OrgEmployeeLabelMergeHandler;
import com.jc.oa.hros.org.service.OrgEmployeeLabelMergeNotifier;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 员工标签合并承接 (刀④, 审批侧): 组织域删旧标签前, 把流程定义树与旧路由节点里对源标签的
 * 引用改指目标标签 (五类落点单源 {@link ApprovalFlowLabelRefsUtils}); 同事务直调, 任一行改写
 * 失败整体回滚 —— 旧标签消失后不允许留下悬空标签引用。
 */
@Component
@RequiredArgsConstructor
public class ApprovalEmployeeLabelMergeHandler implements OrgEmployeeLabelMergeHandler {

    private final ApprovalFlowDefMapper flowDefMapper;
    private final ApprovalRouteMapper routeMapper;

    @Override
    @Transactional
    public void onEmployeeLabelMerged(OrgEmployeeLabelMergeNotifier.EmployeeLabelMerged fact) {
        for (ApprovalFlowDefEntity def : flowDefMapper.selectList(Wrappers.lambdaQuery())) {
            String rewritten = ApprovalFlowLabelRefsUtils.rewriteTree(def.getTree(),
                    fact.srcId(), fact.destId());
            if (rewritten == null || Objects.equals(rewritten, def.getTree())) {
                continue;
            }
            ApprovalFlowDefEntity patch = new ApprovalFlowDefEntity();
            patch.setId(def.getId());
            patch.setTree(rewritten);
            flowDefMapper.updateById(patch);
        }
        for (ApprovalRouteEntity route : routeMapper.selectList(Wrappers.lambdaQuery())) {
            String rewritten = ApprovalFlowLabelRefsUtils.rewriteNodes(route.getNodes(),
                    fact.srcId(), fact.destId());
            if (rewritten == null || Objects.equals(rewritten, route.getNodes())) {
                continue;
            }
            ApprovalRouteEntity patch = new ApprovalRouteEntity();
            patch.setId(route.getId());
            patch.setNodes(rewritten);
            routeMapper.updateById(patch);
        }
    }
}