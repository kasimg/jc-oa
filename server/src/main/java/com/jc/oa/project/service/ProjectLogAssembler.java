package com.jc.oa.project.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.project.dto.ProjectDailyLogView;
import com.jc.oa.project.dto.ProjectLogView;
import com.jc.oa.project.dto.ProjectPricingLogView;
import com.jc.oa.project.entity.DailyReportLogEntity;
import com.jc.oa.project.entity.PrjChangeLogEntity;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.mapping.ProjectMapping;
import com.jc.oa.project.enums.ProjectLogActionEnum;

/**
 * 项目留痕视图组装 (纯静态): change_log 一张表在 bootstrap 行内的三个投影
 * (logs / pricingLogs 分流, urges 现算) + dailyLogs。形状单源 = 契约 §1。
 */
final class ProjectLogAssembler {

    private ProjectLogAssembler() {
    }

    /** logs 投影: {at,act,who,detail}, created_at/id 正序 (A8, 前端 unshift 展示);
     */
    static List<ProjectLogView> logs(List<PrjChangeLogEntity> logs, Map<Long, String> nicks) {
        List<ProjectLogView> out = new ArrayList<>();
        for (PrjChangeLogEntity l : logs) {
            if (ProjectLogActionEnum.isPricing(l.getAction())) {
                continue;
            }
            out.add(new ProjectLogView(ProjectMapping.dateTime(l.getCreatedAt()),
                    l.getAction() != null ? l.getAction() : OaTexts.text(l.getFieldKey()),
                    who(l, nicks), OaTexts.text(l.getDetail())));
        }
        return out;
    }

    /** pricingLogs 投影: 价格类 action 子集 {at,act,who,target,from,to} (from/to=old/new_value) */
    static List<ProjectPricingLogView> pricingLogs(List<PrjChangeLogEntity> logs, Map<Long, String> nicks) {
        List<ProjectPricingLogView> out = new ArrayList<>();
        for (PrjChangeLogEntity l : logs) {
            if (!ProjectLogActionEnum.isPricing(l.getAction())) {
                continue;
            }
            out.add(new ProjectPricingLogView(ProjectMapping.dateTime(l.getCreatedAt()),
                    l.getAction(), who(l, nicks), l.getTarget(), l.getOldValue(), l.getNewValue()));
        }
        return out;
    }

    /** urges 现算: action='催办' 的 target (供应商编号) 列表, id ASC (契约 §5-B) */
    static List<String> urges(List<PrjChangeLogEntity> logs) {
        List<String> targets = new ArrayList<>();
        for (PrjChangeLogEntity l : logs) {
            if (ProjectLogActionEnum.URGE.code().equals(l.getAction()) && l.getTarget() != null) {
                targets.add(l.getTarget());
            }
        }
        return targets;
    }

    /** dailyLogs 投影: {at,action,detail,operator} */
    static List<ProjectDailyLogView> dailyLogs(List<DailyReportLogEntity> logs) {
        List<ProjectDailyLogView> out = new ArrayList<>();
        for (DailyReportLogEntity l : logs) {
            out.add(new ProjectDailyLogView(ProjectMapping.dateTime(l.getCreatedAt()),
                    OaTexts.text(l.getAction()), OaTexts.text(l.getDetail()),
                    OaTexts.text(l.getOperatorName())));
        }
        return out;
    }

    /** 留痕 who = created_by → sys_user.nickname (读侧还原; 无档回退 "") */
    private static String who(PrjChangeLogEntity l, Map<Long, String> nicks) {
        return l.getCreatedBy() == null ? EMPTY : nicks.getOrDefault(l.getCreatedBy(), EMPTY);
    }
}
