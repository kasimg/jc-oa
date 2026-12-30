package com.jc.oa.asset.dto;

/**
 * 库存预警配置行出参 (AS6, oa-src 2792ce9 ③): assetCat=字典行 id (sys_dict_data.id 存文本,
 * S3 起; 不是中文名 —— 名称随时能改, 按名称存等于改名就丢配置; 显示名前端按 id 反查)。
 * minQty null = 不预警 (不是 0)。
 */
public record AssetWarnView(String assetCat, Integer minQty) {
}
