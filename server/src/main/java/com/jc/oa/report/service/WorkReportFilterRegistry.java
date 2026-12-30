package com.jc.oa.report.service;

import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * 工作汇报部门/全员分页列表表头列白名单注册表
 * (列键与 web/src/components/WorkReportQueryList.vue 1:1 对齐)。
 */
@Component
public class WorkReportFilterRegistry {

    private static final String RECEIVERS_EXPR = "(SELECT string_agg(r->>'name', ',')"
            + " FROM jsonb_array_elements(COALESCE(wr.receivers, '[]'::jsonb)) AS r)";

    private static final String ATTACH_COUNT_EXPR =
            "NULLIF(jsonb_array_length(COALESCE(wr.attachments, '[]'::jsonb)), 0)";

    /** 构建工作汇报分页列白名单。 */
    public TableFilterRegistry registry() {
        return TableFilterRegistry.builder()
                .dateCol("periodDate", "wr.period_date", Set.of("periodDate"))
                .textCol("reporterName", "wr.reporter_name", Set.of("reporterName"))
                .textCol("departmentName", "d.name", Set.of("departmentName"))
                .textCol("today", "wr.content->>'today'", Set.of("today"))
                .multiCol("receivers", RECEIVERS_EXPR, Set.of("receivers"))
                .numberCol("attachments", ATTACH_COUNT_EXPR, Set.of("attachments"))
                .dateCol("updatedAt", "wr.updated_at", Set.of("updatedAt"))
                .build();
    }
}
