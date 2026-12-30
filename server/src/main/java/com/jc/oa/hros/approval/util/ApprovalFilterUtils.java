package com.jc.oa.hros.approval.util;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.approval.dto.ApprovalListFilterRequest;
import com.jc.oa.hros.approval.dto.ApprovalListQueryParams;

/**
 * 审批读侧筛选参数解析 (归所按红线 C16b: import 含业务模块即本模块 util/)。
 * 口径同 org/personnel: 筛选值非法 (非数字/未登记码) 同「未筛选」折 null, 不报错。
 */
public final class ApprovalFilterUtils {

    private ApprovalFilterUtils() {
    }

    /** 类型/状态筛选值解析 (未传/空/非数字 → null = 不筛选; 值域闸交给 DB CHECK 同源枚举) */
    public static Integer parseCodeOrNull(String raw) {
        String trimmed = OaTexts.trim(OaTexts.text(raw));
        if (!OaTexts.hasText(trimmed)) {
            return null;
        }
        return OaTexts.intOr(trimmed, null);
    }

    /** 查询参数转为内部筛选请求对象。 */
    public static ApprovalListFilterRequest toFilter(ApprovalListQueryParams query) {
        if (query == null) {
            return new ApprovalListFilterRequest(null, null, null, null, null, null);
        }
        return new ApprovalListFilterRequest(
                parseCodeOrNull(query.formType()),
                parseCodeOrNull(query.status()),
                query.kw(),
                query.colFilters(),
                query.sortKey(),
                query.sortDir());
    }
}
