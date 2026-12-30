package com.jc.oa.ai.mapping;

import com.jc.oa.ai.AiConstants;
import com.jc.oa.ai.dto.AiCustomerCandidateView;
import com.jc.oa.ai.dto.AiCustomerResolveItemView;
import com.jc.oa.ai.dto.AiCustomerResolveView;
import com.jc.oa.ai.enums.AiMatchStatusEnum;
import com.jc.oa.ai.mapper.AiCustomerRefMapper.CustomerRow;
import com.jc.oa.common.base.OaTexts;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 客户解析读映射单源: 规范化 key / 匹配索引 / 候选装配 / 汇总计数全在此 (纯函数)。
 */
public final class AiCustomerMapping {

    private AiCustomerMapping() {
    }

    /** 匹配规范化: trim + 小写 (ASCII 大小写忽略) */
    public static String norm(String raw) {
        return OaTexts.trim(raw).toLowerCase(Locale.ROOT);
    }

    /**
     * 匹配索引: 每行取非空白 name/shortName/code 规范化成 key, 同 key 同客户去重保序
     * (行序 = id 升序, 故桶内候选天然 id 升序)。LinkedHashMap 保首现序。
     */
    public static Map<String, List<CustomerRow>> indexOf(List<CustomerRow> rows) {
        Map<String, List<CustomerRow>> index = new LinkedHashMap<>();
        for (CustomerRow row : rows) {
            for (String raw : List.of(OaTexts.text(row.name()), OaTexts.text(row.shortName()),
                    OaTexts.text(row.code()))) {
                String key = norm(raw);
                if (key.isEmpty()) {
                    continue;
                }
                List<CustomerRow> bucket = index.computeIfAbsent(key, k -> new ArrayList<>());
                if (!bucket.contains(row)) {
                    bucket.add(row);
                }
            }
        }
        return index;
    }

    /** 命中行 → 逐项视图: 0 项 NOT_FOUND / 1 项 MATCHED / >1 项 AMBIGUOUS */
    public static AiCustomerResolveItemView itemOf(String sourceRef, List<CustomerRow> hits) {
        if (hits.isEmpty()) {
            return new AiCustomerResolveItemView(sourceRef, AiMatchStatusEnum.NOT_FOUND,
                    AiConstants.CODE_CUSTOMER_NOT_FOUND, AiConstants.TEXT_NOT_FOUND, List.of());
        }
        List<AiCustomerCandidateView> candidates = hits.stream()
                .map(AiCustomerMapping::candidateOf).toList();
        if (hits.size() > 1) {
            return new AiCustomerResolveItemView(sourceRef, AiMatchStatusEnum.AMBIGUOUS,
                    AiConstants.CODE_CUSTOMER_AMBIGUOUS, AiConstants.TEXT_AMBIGUOUS, candidates);
        }
        return new AiCustomerResolveItemView(sourceRef, AiMatchStatusEnum.MATCHED,
                AiConstants.OK_CODE, AiConstants.OK_TEXT, candidates);
    }

    /** 客户行 → 候选视图 (id 出字符串) */
    public static AiCustomerCandidateView candidateOf(CustomerRow row) {
        return new AiCustomerCandidateView(String.valueOf(row.id()), row.code(), row.name(),
                row.shortName());
    }

    /** 逐项结果 → 汇总壳 (四项计数由逐项态现算) */
    public static AiCustomerResolveView viewOf(List<AiCustomerResolveItemView> items) {
        return new AiCustomerResolveView(items.size(), countOf(items, AiMatchStatusEnum.MATCHED),
                countOf(items, AiMatchStatusEnum.AMBIGUOUS),
                countOf(items, AiMatchStatusEnum.NOT_FOUND), items);
    }

    private static int countOf(List<AiCustomerResolveItemView> items, AiMatchStatusEnum status) {
        return (int) items.stream().filter(item -> item.status() == status).count();
    }
}
