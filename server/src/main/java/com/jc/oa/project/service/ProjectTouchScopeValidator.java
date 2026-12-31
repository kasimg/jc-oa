package com.jc.oa.project.service;

import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.ProjectTabScopeRules;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.project.ProjectErrorCode;
import com.jc.oa.project.entity.PrjProjectEntity;
import com.jc.oa.project.mapper.PrjProjectMapper;
import com.jc.oa.project.service.support.ProjectPricingSupport;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 项目写范围闸: 项目不在当前账号项目页签可见范围 (act:project.tab.all ∪ 已持个人签命中业务关系) 时按不存在处理 (PRJ-0001),
 * 项目主档与计价写入口 (update/party-add/party-remove/pricing-save/range-save/range-del) 共用同一判据.
 */
@Component
@RequiredArgsConstructor
public class ProjectTouchScopeValidator {

    private final PrjProjectMapper projectMapper;
    private final RoleViewSource roleViews;
    private final PointGate pointGate;

    public PrjProjectEntity require(String id) {
        PrjProjectEntity project = ProjectPricingSupport.require(projectMapper, id);
        assertTouchable(project);
        return project;
    }

    /** 项目维护写入口: 先锁主档行再重读最新事实 (并发换客户/生产写入串行化), 范围闸同 require */
    public PrjProjectEntity requireForUpdate(String id) {
        PrjProjectEntity seed = ProjectPricingSupport.require(projectMapper, id);
        ProjectErrorCode.NOT_FOUND.require(projectMapper.lockById(seed.getId()));
        PrjProjectEntity project = ProjectPricingSupport.require(projectMapper, id);
        assertTouchable(project);
        return project;
    }

    private void assertTouchable(PrjProjectEntity project) {
        if (!ProjectTabScopeRules.matchesProject(ProjectPersonnel.tabPeopleOf(project),
                roleViews.current().nickname(), pointGate.heldPoints(ProjectTabScopeRules.ALL_POINTS))) {
            throw ProjectErrorCode.NOT_FOUND.of();
        }
    }
}
