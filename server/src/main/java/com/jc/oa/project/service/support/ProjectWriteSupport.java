package com.jc.oa.project.service.support;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.project.dto.ProjectSaveRequest;
import com.jc.oa.project.entity.PrjPricingEntity;
import com.jc.oa.project.mapper.PrjProjectMapper;
import com.jc.oa.project.mapping.ProjectMapping;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** 项目写服务共享小件 (计价留痕比对): 旧/新客户侧组合行可比对文本。 */
public final class ProjectWriteSupport {

    private ProjectWriteSupport() {
    }

    /** 项目编号发号 (project-yyyyMMdd-N, 递增; 含软删行占号, 同事务咨询锁防并发撞号) */
    public static String nextCode(PrjProjectMapper projectMapper) {
        String prefix = ProjectConstants.CODE_PREFIX + OaTime.today().format(DateTimeFormatter.BASIC_ISO_DATE)
                + ProjectConstants.SEP_DASH;
        projectMapper.lockCodeDay("prj_project_code:" + prefix);
        int n = 1;
        while (projectMapper.countByCodeIncludingDeleted(prefix + n) > 0) {
            n++;
        }
        return prefix + n;
    }

    /** 客户环节级承接价入参: 显式 ar 优先, 缺省从 legacy pricing[].ar 取首个非空 (老前端兼容) */
    public static Object arFrom(ProjectSaveRequest req) {
        if (req.ar() != null) {
            return req.ar();
        }
        if (req.pricing() == null) {
            return null;
        }
        for (ProjectSaveRequest.Line row : req.pricing()) {
            if (ProjectMapping.num(row.ar()) != null) {
                return row.ar();
            }
        }
        return null;
    }

    /** 计价段留痕文案: 组合可比对文本变了出「x 行 → y 行」, 否则普通维护文案 */
    public static String pricingDetail(List<PrjPricingEntity> oldRows, List<PrjPricingEntity> newRows) {
        if (!comparable(oldRows).equals(comparable(newRows))) {
            return String.format(ProjectConstants.FMT_PRICING_DETAIL, oldRows.size(), newRows.size());
        }
        return ProjectConstants.LOG_MAINTAIN_PLAIN;
    }

    private static List<String> comparable(List<PrjPricingEntity> rows) {
        return rows.stream().map(r -> String.join(ProjectConstants.SEP_BAR,
                OaTexts.text(r.getFactorVals()), OaTexts.text(r.getStage()),
                OaTexts.text(r.getQueue()),
                ProjectMapping.num(r.getEstQty()) == null ? OaConstants.EMPTY : ProjectMapping.num(r.getEstQty()).toPlainString(),
                ProjectMapping.num(r.getDoneManual()) == null ? OaConstants.EMPTY : ProjectMapping.num(r.getDoneManual()).toPlainString(),
                OaTexts.text(r.getRemark()))).toList();
    }
}
