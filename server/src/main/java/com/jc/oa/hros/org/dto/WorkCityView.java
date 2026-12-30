package com.jc.oa.hros.org.dto;

/**
 * 已用城市聚合行 (GET /api/org/work-places/work-city-list, 原站 work_city_list)。
 * 只出现工作地点里实际用到的城市, 不是区划字典全量 (§7.7)。
 */
public record WorkCityView(
        String cityId,
        String cityName,
        String provinceId,
        String provinceName,
        Integer workPlaceCount) {
}
