package com.jc.oa.demand.service;

import com.jc.oa.common.web.tablefilter.TableFilterLabelSupport;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.demand.DemandTexts;
import com.jc.oa.demand.enums.DemandPriorityEnum;
import com.jc.oa.demand.enums.DemandStatusEnum;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * 需求列表表头列白名单注册表 (列键与 web/src/views/demand/index.vue 1:1 对齐)。
 */
@Component
public class DemandFilterRegistry {

    private static final String OVERDUE_EXPR = "CASE WHEN d.status = 2 AND d.finished_at IS NOT NULL"
            + " AND (d.finished_at + INTERVAL '7 days') < NOW() THEN '"
            + DemandTexts.OVERDUE_VERIFY + "' ELSE NULL END";

    /** 构建需求列表列白名单。 */
    public TableFilterRegistry registry() {
        return TableFilterRegistry.builder()
                .textCol("code", "d.code", Set.of("code"))
                .textCol("title", "d.title", Set.of("title"))
                .textCol("category", "d.category", Set.of("category"))
                .intDictCol("priority", "d.priority",
                        raw -> TableFilterLabelSupport.intLabel(raw, DemandPriorityEnum::textOf),
                        kw -> TableFilterLabelSupport.matchIntEnum(
                                DemandPriorityEnum.values(), DemandPriorityEnum::code, DemandPriorityEnum::text, kw),
                        Set.of("priority", "priorityText"))
                .intDictCol("status", "d.status",
                        raw -> TableFilterLabelSupport.intLabel(raw, DemandStatusEnum::textOf),
                        kw -> TableFilterLabelSupport.matchIntEnum(
                                DemandStatusEnum.values(), DemandStatusEnum::code, DemandStatusEnum::text, kw),
                        Set.of("status", "statusText"))
                .textCol("submitter", "d.submitter_name", Set.of("submitter", "submitterName"))
                .textCol("handler", "d.handler_name", Set.of("handler", "handlerName"))
                .dateCol("dueDate", "d.due_date", Set.of("dueDate"))
                .textCol("overdue", OVERDUE_EXPR, Set.of("overdue", "overdueVerify"))
                .dateCol("submittedAt", "d.submitted_at", Set.of("submittedAt"))
                .build();
    }
}
