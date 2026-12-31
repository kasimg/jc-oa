package com.jc.oa.project.service;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.permission.ProjectTabScopeRules;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.project.ProjectErrorCode;
import com.jc.oa.project.entity.PrjProjectEntity;
import com.jc.oa.project.mapping.ProjectMapping;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 日报删除闸 (规则外置, 照总纲 I24; 无库依赖纯静态): 项目相关人闸照 dailyAdd 同款 ProjectTabScopeRules 判定,
 * 日期归一 = 可解析且 ≤ 今天 (PRJ-0012), 去重保序 —— 删除幂等按此语义。
 */
public final class ProjectDailyDelValidator {

    private ProjectDailyDelValidator() {
    }

    /** 项目相关人闸 (无关人一律查无 NOT_FOUND, 不给探子信号) */
    public static void checkTouchable(PrjProjectEntity project, RoleView role, Set<String> heldPoints) {
        if (!ProjectTabScopeRules.matchesProject(ProjectPersonnel.tabPeopleOf(project), role.nickname(), heldPoints)) {
            throw ProjectErrorCode.NOT_FOUND.of();
        }
    }

    /** 日期串归一: 空表 = PRJ-0068 (requireNonEmpty 单行式); 逐个可解析且 ≤ 今天 (PRJ-0012), 去重保序 */
    public static List<LocalDate> checkDates(List<String> raws) {
        List<LocalDate> out = new ArrayList<>();
        for (String raw : ProjectErrorCode.DAILY_DEL_EMPTY.requireNonEmpty(raws)) {
            LocalDate date = ProjectMapping.parseDate(raw);
            if (date == null || date.isAfter(OaTime.today())) {
                throw ProjectErrorCode.DAILY_FUTURE.of();
            }
            if (!out.contains(date)) {
                out.add(date);
            }
        }
        return out;
    }
}
