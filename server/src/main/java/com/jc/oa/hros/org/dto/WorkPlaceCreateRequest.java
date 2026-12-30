package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/org/work-place/create 请求体 (原站 work_place/create)。
 * 必填链照 §7.7 实测: name + address (详细地址) + province_id; city_id 可空。
 */
public record WorkPlaceCreateRequest(
        @NotBlank(message = "地点名称为必填") @Size(max = 100, message = "地点名称过长") String name,
        @NotBlank(message = "详细地址为必填") @Size(max = 200, message = "详细地址过长") String address,
        @NotBlank(message = "省份为必填") @Size(max = 20, message = "省份编码过长") String provinceId,
        @Size(max = 20, message = "城市编码过长") String cityId,
        Integer sort) {
}
