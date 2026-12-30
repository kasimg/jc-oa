package com.jc.oa.demand.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.tablefilter.TableFilterSqlSupport;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 需求列表基础查询 SQL 谓词装配 (与分面共享同一基础表与行级可见范围谓词)。
 */
public final class DemandSqlSupport {

    public static final String FROM_SQL = "demand_main d";
    public static final String DEFAULT_ORDER_BY = "d.submitted_at DESC NULLS LAST, d.id DESC";

    private DemandSqlSupport() {
    }

    /** 构造需求列表顶栏/既有筛选与当事人范围过滤谓词。 */
    public static List<String> buildBasePredicates(Long submitterId, Long handlerId, Integer status,
            String category, String keyword, Map<String, Object> params) {
        List<String> predicates = new ArrayList<>();
        predicates.add("d.deleted = false");
        if (submitterId != null) {
            predicates.add("d.submitter_user_id = :base_submitter_id");
            params.put("base_submitter_id", submitterId);
        }
        if (handlerId != null) {
            predicates.add("d.handler_user_id = :base_handler_id");
            params.put("base_handler_id", handlerId);
        }
        if (status != null) {
            predicates.add("d.status = :base_status");
            params.put("base_status", status);
        }
        if (category != null) {
            predicates.add("d.category = :base_category");
            params.put("base_category", category);
        }
        appendKeyword(keyword, predicates, params);
        return predicates;
    }

    private static void appendKeyword(String keyword, List<String> predicates,
            Map<String, Object> params) {
        String trimmed = OaTexts.trim(keyword);
        if (!OaTexts.hasText(trimmed)) {
            return;
        }
        params.put("base_kw",
                "%" + TableFilterSqlSupport.escapeLike(trimmed.toLowerCase(Locale.ROOT)) + "%");
        predicates.add("(LOWER(COALESCE(d.code, '')) LIKE :base_kw ESCAPE '\\'"
                + " OR LOWER(COALESCE(d.title, '')) LIKE :base_kw ESCAPE '\\'"
                + " OR LOWER(COALESCE(d.description, '')) LIKE :base_kw ESCAPE '\\')");
    }
}
