package com.jc.oa.ai.mapping;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.permission.RowProjView;
import com.jc.oa.settle.dto.OperatingAnalysisRowView;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * AI 经营查询映射单源: 审计参数 JSON 与返回行项目编号收集 (纯函数)。
 */
public final class AiOperatingMapping {

    private AiOperatingMapping() {
    }

    /** 审计 params: 依次吃 key/value 对, 空白值跳过 → JSON 串 */
    public static String paramsOf(String... keyValues) {
        Map<String, Object> params = new LinkedHashMap<>();
        for (int i = 0; i + 1 < keyValues.length; i += 2) {
            if (OaTexts.hasText(keyValues[i]) && OaTexts.hasText(keyValues[i + 1])) {
                params.put(keyValues[i], keyValues[i + 1]);
            }
        }
        return OaJsonb.write(params);
    }

    /** 查询返回行上的项目编号去重列表 (审计 biz_codes); 非列表/非项目行 → 空表 */
    public static List<String> projCodes(Object rows) {
        if (!(rows instanceof List<?> list)) {
            return List.of();
        }
        Set<String> out = new LinkedHashSet<>();
        for (Object item : list) {
            String proj = projOf(item);
            if (OaTexts.hasText(proj)) {
                out.add(proj);
            }
        }
        return List.copyOf(out);
    }

    private static String projOf(Object item) {
        if (item instanceof RowProjView view) {
            return OaTexts.trim(OaTexts.text(view.rowProj()));
        }
        if (item instanceof OperatingAnalysisRowView view) {
            return OaTexts.trim(view.proj());
        }
        return "";
    }
}
