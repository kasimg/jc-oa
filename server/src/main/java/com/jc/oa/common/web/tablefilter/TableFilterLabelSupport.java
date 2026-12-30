package com.jc.oa.common.web.tablefilter;

import com.jc.oa.common.base.OaTexts;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.ToIntFunction;

/**
 * 列表表头筛选枚举与维表标签反查公共辅助 (供各域 FilterRegistry 复用, 避免重复样板)。
 */
public final class TableFilterLabelSupport {

    private TableFilterLabelSupport() {
    }

    /** 按关键词不区分大小写反查维表键值集。 */
    public static List<String> matchMapKeys(Map<String, String> labels, String kw) {
        String lower = OaTexts.trim(kw).toLowerCase(Locale.ROOT);
        List<String> matched = new ArrayList<>();
        for (Map.Entry<String, String> entry : labels.entrySet()) {
            if (entry.getValue() != null
                    && entry.getValue().toLowerCase(Locale.ROOT).contains(lower)) {
                matched.add(entry.getKey());
            }
        }
        return matched;
    }

    /** 整型字典码转展示文案。 */
    public static String intLabel(String raw, IntFunction<String> textOf) {
        Integer code = OaTexts.intOr(raw, null);
        return code == null ? raw : textOf.apply(code);
    }

    /** 按关键词反查整型枚举码串列表。 */
    public static <E> List<String> matchIntEnum(E[] values, ToIntFunction<E> codeOf,
            Function<E, String> textOf, String kw) {
        String lower = OaTexts.trim(kw).toLowerCase(Locale.ROOT);
        List<String> matched = new ArrayList<>();
        for (E item : values) {
            String text = textOf.apply(item);
            if (text != null && text.toLowerCase(Locale.ROOT).contains(lower)) {
                matched.add(String.valueOf(codeOf.applyAsInt(item)));
            }
        }
        return matched;
    }
}
