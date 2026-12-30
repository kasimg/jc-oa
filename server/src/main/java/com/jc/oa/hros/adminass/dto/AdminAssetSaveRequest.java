package com.jc.oa.hros.adminass.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/adminasset/asset/save 请求体 (登记/编辑合一)。
 * id 空 = 登记 (status 不经本口, 登记走 DB 默认闲置; 领用/归还/报废只走动作口);
 * 编辑时 status/holder 列不在实体上出现 = updateById 不覆盖保留原值 (同薪酬口径)。
 */
public record AdminAssetSaveRequest(
        String id,
        @NotBlank(message = "资产编号为必填") @Size(max = 50, message = "资产编号过长") String assetNo,
        @NotBlank(message = "资产名称为必填") @Size(max = 100, message = "资产名称过长") String assetName,
        Integer category,
        @Size(max = 200, message = "备注过长") String remark) {
}
