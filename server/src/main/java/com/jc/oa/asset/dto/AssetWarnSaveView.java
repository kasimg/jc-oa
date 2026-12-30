package com.jc.oa.asset.dto;

import java.util.List;

/**
 * POST /api/asset/warn 返回体 (AS6): 保存后的配置全量 (assetWarn 键, 前端原地重注 ——
 * 写后整键先例的资产域变体, 只回本配置段不牵台账两键)。
 */
public record AssetWarnSaveView(List<AssetWarnView> assetWarn) {
}
