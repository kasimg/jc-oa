package com.jc.oa.project.service;

import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.permission.ScopeRules;
import com.jc.oa.project.ProjectErrorCode;
import com.jc.oa.project.entity.PrjProjectEntity;
import com.jc.oa.project.mapper.PrjProjectMapper;
import com.jc.oa.project.service.support.ProjectPricingSupport;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 项目写范围闸: 项目不在当前角色可见范围 (mine) 时按不存在处理 (PRJ-0001),
 * 项目主档与计价写入口 (update/party-add/party-remove/pricing-save/range-save/range-del) 共用同一判据.
 */
@Component
@RequiredArgsConstructor
public class ProjectTouchScopeValidator {

    private final PrjProjectMapper projectMapper;
    private final RoleViewSource roleViews;

    public PrjProjectEntity require(String id) {
        PrjProjectEntity project = ProjectPricingSupport.require(projectMapper, id);
        if (!ScopeRules.touchable(ProjectPersonnel.scopeOf(project), roleViews.current())) {
            throw ProjectErrorCode.NOT_FOUND.of();
        }
        return project;
    }

    /** 项目维护写入口: 先锁主档行再重读最新事实 (并发换客户/生产写入串行化), 范围闸同 require */
    public PrjProjectEntity requireForUpdate(String id) {
        PrjProjectEntity seed = ProjectPricingSupport.require(projectMapper, id);
        ProjectErrorCode.NOT_FOUND.require(projectMapper.lockById(seed.getId()));
        PrjProjectEntity project = ProjectPricingSupport.require(projectMapper, id);
        if (!ScopeRules.touchable(ProjectPersonnel.scopeOf(project), roleViews.current())) {
            throw ProjectErrorCode.NOT_FOUND.of();
        }
        return project;
    }
}
