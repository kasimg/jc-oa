package com.jc.oa.hros.org.factory;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.dto.EmployeeLabelCreateRequest;
import com.jc.oa.hros.org.entity.OrgEmployeeLabelEntity;
import com.jc.oa.hros.org.entity.OrgEmployeeLabelRelEntity;
import org.springframework.stereotype.Component;

/**
 * 员工标签写路径实体造行单源 (红线 E20: new + set 住 factory/)。
 * 名称 trim; disabled 新建恒 false (原站启停写口不可观测), 员工数统计列恒 0。
 */
@Component
public class OrgEmployeeLabelFactory {

    /** 新增标签实体 (名称唯一性由写服务 + 部分唯一索引双保险) */
    public OrgEmployeeLabelEntity employeeLabel(EmployeeLabelCreateRequest req) {
        OrgEmployeeLabelEntity e = new OrgEmployeeLabelEntity();
        e.setLabelName(OaTexts.text(OaTexts.trim(req.labelName())));
        e.setDisabled(false);
        e.setEmployeeNumber(0);
        e.setSort(OrgConstants.DEFAULT_SORT);
        return e;
    }

    /** 标签↔员工绑定行 (挂人整批覆盖与合并迁人共用; 去重由调用方按集合保证) */
    public OrgEmployeeLabelRelEntity rel(Long labelId, Long employeeId) {
        OrgEmployeeLabelRelEntity e = new OrgEmployeeLabelRelEntity();
        e.setLabelId(labelId);
        e.setEmployeeId(employeeId);
        return e;
    }
}
