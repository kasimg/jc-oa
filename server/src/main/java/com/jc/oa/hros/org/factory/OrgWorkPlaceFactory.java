package com.jc.oa.hros.org.factory;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.OrgConstants;
import com.jc.oa.hros.org.entity.OrgWorkPlaceEntity;
import org.springframework.stereotype.Component;

/**
 * 工作地点写路径实体造行单源 (红线 E20: new + set 住 factory/)。
 * 区划合法性由写服务先校验; 这里只做文本归一与排序缺省。
 */
@Component
public class OrgWorkPlaceFactory {

    /** 地点实体 (cityId 可空; sort 缺省 0) */
    public OrgWorkPlaceEntity place(String name, String address, String provinceId,
            String cityId, Integer sort) {
        OrgWorkPlaceEntity e = new OrgWorkPlaceEntity();
        e.setName(OaTexts.text(OaTexts.trim(name)));
        e.setAddress(OaTexts.text(OaTexts.trim(address)));
        e.setProvinceId(OaTexts.text(OaTexts.trim(provinceId)));
        e.setCityId(OaTexts.blankToNull(OaTexts.trim(cityId)));
        e.setSort(sort == null ? OrgConstants.DEFAULT_SORT : sort);
        return e;
    }
}
