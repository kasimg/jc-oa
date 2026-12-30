package com.jc.oa.hros.org.factory;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.entity.OrgAgencyEntity;
import com.jc.oa.hros.org.entity.OrgCompanyEntity;
import org.springframework.stereotype.Component;

/**
 * 组织形态写路径实体造行单源 (红线 E20: new + set 住 factory/)。
 * 架构图只造两类行: 管理机构 (带名称/排序) 与公司根单例 (固定 id=1, 缺省名「公司」)。
 */
@Component
public class OrgChartFactory {

    /** 管理机构实体: 名称 trim; type 不落列 (出参恒 4), 负责人本轮无写口置空 */
    public OrgAgencyEntity agency(String name) {
        OrgAgencyEntity entity = new OrgAgencyEntity();
        entity.setName(OaTexts.text(OaTexts.trim(name)));
        entity.setLeaderName(OaConstants.EMPTY);
        entity.setSort(OrgConstants.AGENCY_DEFAULT_SORT);
        return entity;
    }

    /** 公司根单例: 首次写负责人时建档, 名称落缺省「公司」, 架构图展示位缺省 false */
    public OrgCompanyEntity company(Long leaderEmpId, String leaderName, String leaderJobTitle) {
        OrgCompanyEntity entity = new OrgCompanyEntity();
        entity.setId(OrgConstants.COMPANY_SINGLETON_ID);
        entity.setName(OrgConstants.COMPANY_DEFAULT_NAME);
        entity.setLeaderEmpId(leaderEmpId);
        entity.setLeaderName(OaTexts.text(leaderName));
        entity.setLeaderJobTitle(OaTexts.text(leaderJobTitle));
        entity.setShowOrganization(Boolean.FALSE);
        return entity;
    }
}
