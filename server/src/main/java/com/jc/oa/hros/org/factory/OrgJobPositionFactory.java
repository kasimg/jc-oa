package com.jc.oa.hros.org.factory;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.dto.JobPositionAddRequest;
import com.jc.oa.hros.org.entity.OrgJobPositionEntity;
import org.springframework.stereotype.Component;

/**
 * 职务字典写路径实体造行单源 (红线 E20: new + set 住 factory/)。
 * 文本归一与缺省值在此收口; 职务与岗位/职级零交叉, 无归属校验。
 */
@Component
public class OrgJobPositionFactory {

    /** 新增职务实体 (编号/描述/能力空串入库, empCount 恒 0, sort 缺省 0) */
    public OrgJobPositionEntity jobPosition(JobPositionAddRequest req) {
        OrgJobPositionEntity e = new OrgJobPositionEntity();
        e.setName(OaTexts.text(OaTexts.trim(req.name())));
        e.setSerialNo(OaTexts.text(OaTexts.trim(req.serialNo())));
        e.setDescription(OaTexts.text(OaTexts.trim(req.description())));
        e.setCompetence(OaTexts.text(OaTexts.trim(req.competence())));
        e.setEmpCount(0);
        e.setSort(req.sort() == null ? OrgConstants.DEFAULT_SORT : req.sort());
        return e;
    }
}
