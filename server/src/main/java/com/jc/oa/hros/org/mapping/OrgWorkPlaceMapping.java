package com.jc.oa.hros.org.mapping;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.OrgWorkDistrictConstants.City;
import com.jc.oa.hros.org.OrgWorkDistrictConstants.Province;
import com.jc.oa.hros.org.dto.WorkDistrictView;
import com.jc.oa.hros.org.dto.WorkPlaceView;
import com.jc.oa.hros.org.entity.OrgWorkPlaceEntity;
import com.jc.oa.hros.org.util.OrgWorkDistrictUtils;

/**
 * 工作地点读映射单源 (红线 E20: 纯函数). 省市名称由沙箱区划字典现拼,
 * 字典查无折空串 (存量脏值不炸读口)。
 */
public final class OrgWorkPlaceMapping {

    /** 区划下拉层级: 省 1 / 市 2 */
    private static final int DISTRICT_PROVINCE_LEVEL = 1;
    private static final int DISTRICT_CITY_LEVEL = 2;

    private OrgWorkPlaceMapping() {
    }

    /** 地点行视图 */
    public static WorkPlaceView placeView(OrgWorkPlaceEntity e) {
        Province province = OrgWorkDistrictUtils.provinceOrNull(e.getProvinceId());
        City city = OrgWorkDistrictUtils.cityOrNull(province, e.getCityId());
        return new WorkPlaceView(e.getId(), OaTexts.text(e.getName()),
                OaTexts.text(e.getAddress()), OaTexts.text(e.getProvinceId()),
                province == null ? OaConstants.EMPTY : province.name(),
                OaTexts.text(e.getCityId()),
                city == null ? OaConstants.EMPTY : city.name(), e.getSort());
    }

    /** 省份下拉行 (parentId 空) */
    public static WorkDistrictView provinceView(Province province) {
        return new WorkDistrictView(province.id(), province.name(), null,
                DISTRICT_PROVINCE_LEVEL);
    }

    /** 城市下拉行 (parentId = 省份码) */
    public static WorkDistrictView cityView(Province province, City city) {
        return new WorkDistrictView(city.id(), city.name(), province.id(),
                DISTRICT_CITY_LEVEL);
    }
}
