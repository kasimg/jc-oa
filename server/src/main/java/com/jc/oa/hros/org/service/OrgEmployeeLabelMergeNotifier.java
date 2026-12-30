package com.jc.oa.hros.org.service;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 员工标签合并事实分发器 (刀④): 组织域只声明「源标签并入目标标签」, 不直接改审批流程定义
 * (审批已依赖组织域, 反向注入会成环; 照 {@link OrgDepartmentMergeNotifier} 分发器形态)。
 * 承接域实现 {@link OrgEmployeeLabelMergeHandler} 自动登记, 在合并事务内同事务直调,
 * 承接失败整体回滚 —— 流程引用悬空与标签消失必须同生共死。
 */
@Component
@RequiredArgsConstructor
public class OrgEmployeeLabelMergeNotifier {

    private final List<OrgEmployeeLabelMergeHandler> handlers;

    /** 合并事实 (承接方按源/目标标签 id 改流程定义与路由里的引用) */
    public record EmployeeLabelMerged(Long srcId, Long destId) {
    }

    /** 合并校验通过后分发; 同事务直调, 承接失败合并整体回滚 */
    public void publish(Long srcId, Long destId) {
        EmployeeLabelMerged fact = new EmployeeLabelMerged(srcId, destId);
        handlers.forEach(h -> h.onEmployeeLabelMerged(fact));
    }
}