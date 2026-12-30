package com.jc.oa.asset.util;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.asset.AssetConstants;
import com.jc.oa.common.base.OaTexts;

/**
 * 持有人哨兵归一 (2026-11-02 公共持有人刀): 写入口 (导入 bindHolder / 手动分配 issue) 共用 ——
 * 去空白后等于「在库」按空收、等于「公共」落 {@link AssetConstants#HOLDER_PUBLIC}
 * (词面单源 state-texts.json asset.holder 族); 其余 trim 原样当人名 ——
 * 变体词 (共用/公供) 不猜 (宁拦不猜), 落成一个"人"在前端按人查看标「查无此人」显形。
 */
public final class AssetHolderUtils {

    private AssetHolderUtils() {
    }

    /** 持有人原文 → 落库值: 在库 → 空串; 公共 (容空白) → 常量; 其余 trim 原样 */
    public static String normalize(String raw) {
        String s = OaTexts.trim(raw);
        String squashed = s.replaceAll(AssetConstants.RE_WS, EMPTY);
        if (AssetConstants.HOLDER_IN_STOCK.equals(squashed)) {
            return EMPTY;
        }
        if (AssetConstants.HOLDER_PUBLIC.equals(squashed)) {
            return AssetConstants.HOLDER_PUBLIC;
        }
        return s;
    }
}
