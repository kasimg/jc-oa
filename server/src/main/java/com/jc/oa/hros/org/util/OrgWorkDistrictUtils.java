package com.jc.oa.hros.org.util;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.OrgWorkDistrictConstants;
import com.jc.oa.hros.org.OrgWorkDistrictConstants.City;
import com.jc.oa.hros.org.OrgWorkDistrictConstants.Province;

/**
 * 工作地点区划查表小工具 (仅本域使用, 归所按红线 C16b)。
 * 字典本体在 OrgWorkDistrictConstants; 这里只做可空查表, 不做校验抛错 (业务码在写服务)。
 */
public final class OrgWorkDistrictUtils {

    private OrgWorkDistrictUtils() {
    }

    /** 按省份码查省份 (可空语义: null = 空/未知) */
    public static Province provinceOrNull(String provinceId) {
        if (!OaTexts.hasText(provinceId)) {
            return null;
        }
        for (Province province : OrgWorkDistrictConstants.PROVINCES) {
            if (province.id().equals(provinceId)) {
                return province;
            }
        }
        return null;
    }

    /** 在指定省份下按城市码查城市 (可空语义: null = 空/未知/不属于该省) */
    public static City cityOrNull(Province province, String cityId) {
        if (province == null || !OaTexts.hasText(cityId)) {
            return null;
        }
        for (City city : province.cities()) {
            if (city.id().equals(cityId)) {
                return city;
            }
        }
        return null;
    }
}
