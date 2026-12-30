package com.jc.oa.hros.payroll.service.support;

import com.jc.oa.common.web.tablefilter.TableFilterLabelSupport;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.hros.payroll.enums.PayrollItemCategoryEnum;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.enums.PayrollOpActionEnum;
import com.jc.oa.hros.payroll.enums.PayrollOpModuleEnum;
import com.jc.oa.hros.payroll.enums.PayrollPayBatchStatusEnum;
import com.jc.oa.hros.payroll.enums.PayrollSlipBatchStatusEnum;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * 薪酬基础配置与批次操作面列白名单注册表 (items / templates / pay-batches / slip-batches / op-logs)。
 */
@Component
public class PayrollCoreFilterRegistry {

    private static final String COL_NAME = "name";
    private static final String COL_STATUS = "status";
    private static final String COL_PERIOD = "period";
    private static final String COL_CREATED_AT = "createdAt";

    private static final String EXPR_CATEGORY = "i.category";
    private static final String EXPR_VALUE_KIND = "i.value_kind";
    private static final String EXPR_ITEM_ATTRS = "CONCAT_WS(',',"
            + " CASE WHEN i.include_gross THEN '参与应发' END,"
            + " CASE WHEN i.taxable THEN '计税' END,"
            + " CASE WHEN i.include_net THEN '参与实发' END,"
            + " CASE WHEN i.include_cost THEN '企业成本' END)";
    private static final String EXPR_ITEM_ENABLED = "CASE WHEN i.enabled THEN 'true' ELSE 'false' END";
    private static final String EXPR_TEMPLATE_ITEMS = "COALESCE(("
            + "SELECT string_agg(COALESCE(NULLIF(BTRIM(i.name), ''), '已删除项目'), ',' ORDER BY elem.ord)"
            + " FROM jsonb_array_elements_text(t.item_ids) WITH ORDINALITY AS elem(val, ord)"
            + " LEFT JOIN hros_sal_item i"
            + " ON i.id = CASE WHEN elem.val ~ '^[0-9]+$' THEN elem.val::bigint ELSE -1 END"
            + " AND i.deleted = false AND i.zone = t.zone"
            + " AND i.base_id IS NOT DISTINCT FROM t.base_id), '')";
    private static final String EXPR_BATCH_PERIOD = "make_date(b.stat_year, b.stat_month, 1)";
    private static final String EXPR_SLIP_CONFIRMED = "COALESCE(sr.confirmed_count, 0)";
    private static final String EXPR_SLIP_DISPUTED = "COALESCE(sr.disputed_count, 0)";

    /** 工资项目列白名单 (兼容主站 PayrollConfigPanel 与基地 BasePayrollConfigPanel 列键)。 */
    public TableFilterRegistry items() {
        return TableFilterRegistry.builder()
                .textCol(COL_NAME, "i.name")
                .intDictCol("category", EXPR_CATEGORY,
                        raw -> TableFilterLabelSupport.intLabel(raw, PayrollItemCategoryEnum::textOf),
                        PayrollCoreFilterRegistry::matchCategories, Set.of("category", "categoryText"))
                .intDictCol("categoryText", EXPR_CATEGORY,
                        raw -> TableFilterLabelSupport.intLabel(raw, PayrollItemCategoryEnum::textOf),
                        PayrollCoreFilterRegistry::matchCategories, Set.of("category", "categoryText"))
                .intDictCol("valueKind", EXPR_VALUE_KIND,
                        raw -> TableFilterLabelSupport.intLabel(raw, PayrollItemValueKindEnum::textOf),
                        PayrollCoreFilterRegistry::matchValueKinds, Set.of("valueKind", "valueKindText"))
                .intDictCol("valueKindText", EXPR_VALUE_KIND,
                        raw -> TableFilterLabelSupport.intLabel(raw, PayrollItemValueKindEnum::textOf),
                        PayrollCoreFilterRegistry::matchValueKinds, Set.of("valueKind", "valueKindText"))
                .multiCol("attrs", EXPR_ITEM_ATTRS, Set.of("attrs"))
                .numberCol("sortOrder", "i.sort_order")
                .numberCol("defaultAmount", "i.default_amount")
                .stringDictCol(COL_STATUS, EXPR_ITEM_ENABLED, "i.enabled",
                        PayrollCoreFilterRegistry::enabledLabel,
                        kw -> PayrollTableSqlSupport.matchBooleanKeys(kw, "启用", "停用"),
                        Set.of(COL_STATUS, "enabled"))
                .stringDictCol("enabled", EXPR_ITEM_ENABLED, "i.enabled",
                        PayrollCoreFilterRegistry::enabledLabel,
                        kw -> PayrollTableSqlSupport.matchBooleanKeys(kw, "启用", "停用"),
                        Set.of(COL_STATUS, "enabled"))
                .build();
    }

    /** 计薪模板列白名单。 */
    public TableFilterRegistry templates() {
        return TableFilterRegistry.builder()
                .textCol(COL_NAME, "t.name")
                .numberCol("colCount", "jsonb_array_length(t.item_ids)")
                .multiCol("cols", EXPR_TEMPLATE_ITEMS, Set.of("cols", "itemIds"))
                .multiCol("itemIds", EXPR_TEMPLATE_ITEMS, Set.of("cols", "itemIds"))
                .dateCol(COL_CREATED_AT, "t.created_at")
                .build();
    }

    /** 工资发放批列白名单 (兼容主站 month 与基地 period 列键)。 */
    public TableFilterRegistry payBatches() {
        return TableFilterRegistry.builder()
                .textCol(COL_NAME, "b.name")
                .dateCol("month", EXPR_BATCH_PERIOD, Set.of("month", COL_PERIOD, "statYear", "statMonth"))
                .dateCol(COL_PERIOD, EXPR_BATCH_PERIOD, Set.of("month", COL_PERIOD, "statYear", "statMonth"))
                .intDictCol(COL_STATUS, "b.status",
                        raw -> TableFilterLabelSupport.intLabel(raw, PayrollPayBatchStatusEnum::textOf),
                        PayrollCoreFilterRegistry::matchPayStatuses, Set.of(COL_STATUS))
                .numberCol("employeeCount", "COALESCE(ps.employee_count, 0)")
                .numberCol("totalNet", "COALESCE(ps.total_net, 0)")
                .dateCol("payDate", "b.pay_date")
                .build();
    }

    /** 电子工资条批列白名单。 */
    public TableFilterRegistry slipBatches() {
        return TableFilterRegistry.builder()
                .textCol(COL_NAME, "b.name")
                .dateCol(COL_PERIOD, EXPR_BATCH_PERIOD, Set.of(COL_PERIOD, "statYear", "statMonth"))
                .intDictCol(COL_STATUS, "b.status",
                        raw -> TableFilterLabelSupport.intLabel(raw, PayrollSlipBatchStatusEnum::textOf),
                        PayrollCoreFilterRegistry::matchSlipStatuses, Set.of(COL_STATUS))
                .numberCol("slipCount", "b.slip_count")
                .numberCol("confirmedCount", EXPR_SLIP_CONFIRMED)
                .numberCol("disputedCount", EXPR_SLIP_DISPUTED)
                .dateCol("sentAt", "b.sent_at")
                .build();
    }

    /** 薪酬操作记录列白名单。 */
    public TableFilterRegistry opLogs() {
        return TableFilterRegistry.builder()
                .dateCol(COL_CREATED_AT, "l.created_at")
                .intDictCol("module", "l.module",
                        raw -> TableFilterLabelSupport.intLabel(raw, PayrollOpModuleEnum::textOf),
                        PayrollCoreFilterRegistry::matchOpModules, Set.of("module"))
                .intDictCol("action", "l.action",
                        raw -> TableFilterLabelSupport.intLabel(raw, PayrollOpActionEnum::textOf),
                        PayrollCoreFilterRegistry::matchOpActions, Set.of("action"))
                .textCol("target", "l.target")
                .textCol("detail", "l.detail")
                .textCol("operatorName", "l.operator_name")
                .build();
    }

    private static List<String> matchCategories(String kw) {
        return TableFilterLabelSupport.matchIntEnum(PayrollItemCategoryEnum.values(),
                PayrollItemCategoryEnum::code, PayrollItemCategoryEnum::text, kw);
    }

    private static List<String> matchValueKinds(String kw) {
        return TableFilterLabelSupport.matchIntEnum(PayrollItemValueKindEnum.values(),
                PayrollItemValueKindEnum::code, PayrollItemValueKindEnum::text, kw);
    }

    private static String enabledLabel(String raw) {
        return "true".equals(raw) ? "启用" : "停用";
    }

    private static List<String> matchPayStatuses(String kw) {
        return TableFilterLabelSupport.matchIntEnum(PayrollPayBatchStatusEnum.values(),
                PayrollPayBatchStatusEnum::code, PayrollPayBatchStatusEnum::text, kw);
    }

    private static List<String> matchSlipStatuses(String kw) {
        return TableFilterLabelSupport.matchIntEnum(PayrollSlipBatchStatusEnum.values(),
                PayrollSlipBatchStatusEnum::code, PayrollSlipBatchStatusEnum::text, kw);
    }

    private static List<String> matchOpModules(String kw) {
        return TableFilterLabelSupport.matchIntEnum(PayrollOpModuleEnum.values(),
                PayrollOpModuleEnum::code, PayrollOpModuleEnum::text, kw);
    }

    private static List<String> matchOpActions(String kw) {
        return TableFilterLabelSupport.matchIntEnum(PayrollOpActionEnum.values(),
                PayrollOpActionEnum::code, PayrollOpActionEnum::text, kw);
    }
}
