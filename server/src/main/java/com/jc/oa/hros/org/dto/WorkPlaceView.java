package com.jc.oa.hros.org.dto;

/**
 * 工作地点行视图 (GET /api/org/work-places, 原站 work_place/list 行形态超集)。
 * provinceName/cityName 由区划字典现拼 (原站区划 id 不可观测, 沙箱用 GB/T 2260 码)。
 */
public record WorkPlaceView(
        Long id,
        String name,
        String address,
        String provinceId,
        String provinceName,
        String cityId,
        String cityName,
        Integer sort) {
}
