package com.jc.oa.asset.dto;

import java.util.List;

/**
 * POST /api/asset/warn 请求体 (AS6 库存预警配置保存): 前端按字典现渲染后整组提交 ——
 * 一类一行 (含未设值的 null 行), 字典里已删的类别不在提交集里, 服务端按提交集同步清行。
 *
 * @param rows 一类一行的完整提交集 (assetCat=类别编码; minQty null = 不预警)
 */
public record AssetWarnSaveRequest(List<AssetWarnRow> rows) {

    /** 一行配置: assetCat 必填; minQty 可空 (null = 不预警) */
    public record AssetWarnRow(String assetCat, Integer minQty) {
    }
}
