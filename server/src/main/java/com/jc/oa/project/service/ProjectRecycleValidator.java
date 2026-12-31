package com.jc.oa.project.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.ProjectTabScopeRules;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.project.ProjectErrorCode;
import com.jc.oa.project.entity.PrjProjectEntity;
import com.jc.oa.project.mapping.ProjectMapping;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 项目状态逆流转规则闸 (2026-12-18): 行可见性 + 逆向边状态闸 + 原因必填 (多行规则外置, 红线 I-24)。 */
@Component
@RequiredArgsConstructor
public class ProjectRecycleValidator {

    private final RoleViewSource roleViews;
    private final PointGate pointGate;

    /** 行可见性闸: 不可见按不存在回 PRJ-0001 (与 ProjectTouchScopeValidator 同律) */
    public void assertTouchable(PrjProjectEntity current) {
        if (!ProjectTabScopeRules.matchesProject(ProjectPersonnel.tabPeopleOf(current),
                roleViews.current().nickname(), pointGate.heldPoints(ProjectTabScopeRules.ALL_POINTS))) {
            throw ProjectErrorCode.NOT_FOUND.of();
        }
    }

    /** 仅「已收款」(5) 可回「执行中」(1); 其余态 (含已终止) 一律 PRJ-0002 */
    public void assertRecyclable(PrjProjectEntity current) {
        if (!ProjectMapping.recyclable(current.getStatus())) {
            throw ProjectErrorCode.NOT_ADVANCEABLE.of();
        }
    }

    /** 带原态条件的 UPDATE 0 行 = 读取后原态已被并发改动, 回 PRJ-0002 (防双写错态留痕) */
    public void assertApplied(int updated) {
        if (updated == 0) {
            throw ProjectErrorCode.NOT_ADVANCEABLE.of();
        }
    }

    /** 原因必填 (PRJ-0069, 照终止 PRJ-0003 先例不走 @NotBlank); 返回去首尾空白原因 */
    public String requireReason(String reason) {
        String trimmed = OaTexts.trim(reason);
        if (trimmed.isEmpty()) {
            throw ProjectErrorCode.RECYCLE_REASON_REQUIRED.of();
        }
        return trimmed;
    }
}