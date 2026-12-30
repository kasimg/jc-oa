package com.jc.oa.hros.org.util;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import java.util.ArrayList;
import java.util.List;

/**
 * 组织架构域 id 解析小工具 (仅本域使用, 归所按红线 C16b: import 含业务模块即本模块 util/)。
 * 请求体 id 一律字符串 (全局 Jackson 把 Long 序列化成字符串, 前端回传原样), 非数字与空同折 null。
 */
public final class OrgIdUtils {

    private OrgIdUtils() {
    }

    /** 可空语义方法 (红线 D 族「查无」口径): null = 未传 / 空串 / 非数字, 调用方按场景折业务码 */
    public static Long parseOrNull(String id) {
        String trimmed = OaTexts.trim(OaTexts.text(id));
        if (!OaTexts.hasText(trimmed)) {
            return null;
        }
        // 非数字 id 归入「查无」语义 (照 CustomerWriteService.loadOrNull 先例), 不升 500
        return OaTexts.longOr(trimmed, null);
    }

    /** 逗号分隔 id 清单 (2026-11-07 人员入口统一刀): 非法段跳过; 空串/无有效段 = 空清单 (同未筛选) */
    public static List<Long> parseIds(String csv) {
        List<Long> out = new ArrayList<>();
        for (String part : OaTexts.text(csv).split(OaConstants.CSV_SEP)) {
            Long id = parseOrNull(part);
            if (id != null) {
                out.add(id);
            }
        }
        return out;
    }
}
