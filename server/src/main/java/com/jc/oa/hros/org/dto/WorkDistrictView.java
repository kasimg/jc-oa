package com.jc.oa.hros.org.dto;

/**
 * 区划下拉行 (GET /api/org/work-districts): 省份 level=1 (parentId 空), 城市 level=2。
 * 沙箱自建演示字典, 原站区划 id 体系不可观测 (偏离见 V130 头注)。
 */
public record WorkDistrictView(
        String id,
        String name,
        String parentId,
        Integer level) {
}
