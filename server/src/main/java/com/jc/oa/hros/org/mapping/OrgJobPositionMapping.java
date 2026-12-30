package com.jc.oa.hros.org.mapping;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.dto.JobPositionView;
import com.jc.oa.hros.org.entity.OrgJobPositionEntity;

/**
 * 职务读映射单源 (红线 E20: 纯函数单向 entity→view)。
 * sort_text 按原站定宽补零; add_dt 由 created_at 折毫秒。
 */
public final class OrgJobPositionMapping {

    private OrgJobPositionMapping() {
    }

    /** 职务行视图 (empCount 为统计列, 一期恒 0) */
    public static JobPositionView jobPositionView(OrgJobPositionEntity e) {
        Long millis = e.getCreatedAt() == null ? null
                : e.getCreatedAt().atZone(OaTime.ZONE).toInstant().toEpochMilli();
        int sort = e.getSort() == null ? OrgConstants.DEFAULT_SORT : e.getSort();
        return new JobPositionView(e.getId(), OaTexts.text(e.getName()),
                OaTexts.text(e.getSerialNo()), OaTexts.text(e.getDescription()),
                OaTexts.text(e.getCompetence()), e.getEmpCount(), sort,
                OaTexts.pad(sort, OrgConstants.JOB_POSITION_SORT_WIDTH),
                e.getCreatedBy(), millis);
    }
}
