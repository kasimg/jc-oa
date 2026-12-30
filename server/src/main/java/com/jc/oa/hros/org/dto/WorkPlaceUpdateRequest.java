package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** POST /api/org/work-place/update 请求体 (原站 work_place/update: 名称/地址/区划可改)。 */
public record WorkPlaceUpdateRequest(
        @NotBlank(message = "工作地点 id 为必填") String id,
        @NotBlank(message = "地点名称为必填") @Size(max = 100, message = "地点名称过长") String name,
        @NotBlank(message = "详细地址为必填") @Size(max = 200, message = "详细地址过长") String address,
        @NotBlank(message = "省份为必填") @Size(max = 20, message = "省份编码过长") String provinceId,
        @Size(max = 20, message = "城市编码过长") String cityId,
        Integer sort) {
}
