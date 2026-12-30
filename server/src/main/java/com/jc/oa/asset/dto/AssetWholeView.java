package com.jc.oa.asset.dto;

import java.util.List;

/** 写后整键出参 ({assetItems, assetLogs} 两段, 与 bootstrap 同形 —— 前端整包重注)。 */
public record AssetWholeView(List<AssetItemView> assetItems, List<AssetLogView> assetLogs) {
}
