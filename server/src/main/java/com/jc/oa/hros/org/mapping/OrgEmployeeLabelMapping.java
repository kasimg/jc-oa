package com.jc.oa.hros.org.mapping;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.org.dto.EmployeeLabelView;
import com.jc.oa.hros.org.entity.OrgEmployeeLabelEntity;

/**
 * 员工标签读映射单源 (红线 E20: 纯函数单向 entity→view)。
 * add_dt 由 created_at 折毫秒; employeeNumber 为统计列, 一期恒 0。
 */
public final class OrgEmployeeLabelMapping {

    private OrgEmployeeLabelMapping() {
    }

    /** 标签行视图 */
    public static EmployeeLabelView employeeLabelView(OrgEmployeeLabelEntity e) {
        Long millis = e.getCreatedAt() == null ? null
                : e.getCreatedAt().atZone(OaTime.ZONE).toInstant().toEpochMilli();
        return new EmployeeLabelView(e.getId(), OaTexts.text(e.getLabelName()),
                Boolean.TRUE.equals(e.getDisabled()), e.getEmployeeNumber(), e.getSort(),
                e.getCreatedBy(), millis);
    }
}
