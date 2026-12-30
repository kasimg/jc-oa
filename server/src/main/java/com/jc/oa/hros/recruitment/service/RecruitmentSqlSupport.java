package com.jc.oa.hros.recruitment.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.tablefilter.TableFilterSqlSupport;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 招聘域分页查询公共 SQL 装配辅助 (避免五读服务重复样板)。
 */
final class RecruitmentSqlSupport {

    static final String PARAM_POS_SCOPE = "base_pos_scope";
    static final String PARAM_KW = "base_kw";

    private RecruitmentSqlSupport() {
    }

    static void appendPositionScope(String posExpr, Set<Long> visiblePositions,
            List<String> predicates, Map<String, Object> params) {
        if (visiblePositions != null) {
            predicates.add(posExpr + " IN (:" + PARAM_POS_SCOPE + ")");
            params.put(PARAM_POS_SCOPE, visiblePositions);
        }
    }

    static void appendKeywordLike(String keyword, List<String> colExprs,
            List<String> predicates, Map<String, Object> params) {
        String trimmed = OaTexts.trim(keyword);
        if (!OaTexts.hasText(trimmed)) {
            return;
        }
        params.put(PARAM_KW, "%" + TableFilterSqlSupport.escapeLike(
                trimmed.toLowerCase(Locale.ROOT)) + "%");
        List<String> ors = colExprs.stream()
                .map(expr -> "LOWER(COALESCE(" + expr + ", '')) LIKE :" + PARAM_KW + " ESCAPE '\\'")
                .toList();
        predicates.add("(" + String.join(" OR ", ors) + ")");
    }
}
