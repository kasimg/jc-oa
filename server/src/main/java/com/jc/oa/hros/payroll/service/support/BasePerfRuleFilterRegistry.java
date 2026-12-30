package com.jc.oa.hros.payroll.service.support;

import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import org.springframework.stereotype.Component;

/**
 * 基地项目绩效规则列白名单与基础 SQL 构造器 (严格按验证后的 base_id 隔离)。
 */
@Component
public class BasePerfRuleFilterRegistry {

    public static final String PARAM_BASE_ID = "base_perf_base_id";
    public static final String DEFAULT_ORDER_BY =
            "(pr.proj_order_id = 0) ASC, pr.proj_order_id DESC, pr.detail_sort_no ASC,"
                    + " pr.pricing_detail_id ASC, pr.rule_id ASC";

    public static final String FROM_SQL = "("
            + "SELECT d.id AS pricing_detail_id, d.project_id, p.code AS project_code, p.name AS project_name,"
            + " COALESCE(NULLIF(d.stage, ''), pl.stage, '') AS stage, d.data_type, d.unit,"
            + " p.id AS proj_order_id, d.sort_no AS detail_sort_no,"
            + " r.id AS rule_id, r.cycle_type, r.floor_qty, r.base_perf, r.over_unit_price,"
            + " r.version, r.updated_by_name, r.updated_at"
            + " FROM prj_pricing_base pb"
            + " JOIN prj_pricing d ON d.id = pb.execution_detail_id AND d.deleted = false AND d.supplier_id IS NULL"
            + " JOIN prj_project p ON p.id = d.project_id AND p.deleted = false"
            + " LEFT JOIN prj_pricing_line pl ON pl.id = d.parent_line_id AND pl.deleted = false"
            + " LEFT JOIN base_perf_rule r ON r.base_id = pb.base_id"
            + " AND r.pricing_detail_id = d.id AND r.deleted = false"
            + " WHERE pb.base_id = :" + PARAM_BASE_ID + " AND pb.deleted = false"
            + " UNION ALL"
            + " SELECT d.id AS pricing_detail_id, d.project_id, p.code AS project_code, p.name AS project_name,"
            + " COALESCE(NULLIF(d.stage, ''), pl.stage, '') AS stage, d.data_type, d.unit,"
            + " 0::bigint AS proj_order_id, 0 AS detail_sort_no,"
            + " r.id AS rule_id, r.cycle_type, r.floor_qty, r.base_perf, r.over_unit_price,"
            + " r.version, r.updated_by_name, r.updated_at"
            + " FROM base_perf_rule r"
            + " LEFT JOIN prj_pricing d ON d.id = r.pricing_detail_id AND d.deleted = false AND d.supplier_id IS NULL"
            + " LEFT JOIN prj_project p ON p.id = d.project_id AND p.deleted = false"
            + " LEFT JOIN prj_pricing_line pl ON pl.id = d.parent_line_id AND pl.deleted = false"
            + " WHERE r.base_id = :" + PARAM_BASE_ID + " AND r.deleted = false"
            + " AND NOT EXISTS ("
            + " SELECT 1 FROM prj_pricing_base pb WHERE pb.base_id = r.base_id"
            + " AND pb.execution_detail_id = r.pricing_detail_id AND pb.deleted = false"
            + " )"
            + ") pr";

    private static final String EXPR_PROJECT_LABEL = "CONCAT(COALESCE(pr.project_name, ''), ' (',"
            + " COALESCE(pr.project_code, ''), ') · ',"
            + " CASE WHEN COALESCE(pr.stage, '') <> '' THEN pr.stage || ' / ' ELSE '' END,"
            + " COALESCE(pr.data_type, ''), ' (', COALESCE(pr.unit, ''), ')')";

    /** 绩效规则列白名单。 */
    public TableFilterRegistry registry() {
        return TableFilterRegistry.builder()
                .textCol("projectName", EXPR_PROJECT_LABEL)
                .textCol("configured",
                        "CASE WHEN pr.rule_id IS NOT NULL THEN '已配置 · v' || pr.version ELSE '未配置规则' END")
                .textCol("cycleTypeText",
                        "CASE pr.cycle_type WHEN 'DAILY' THEN '按日' WHEN 'MONTHLY' THEN '按月' ELSE NULL END")
                .numberCol("floorQty", "pr.floor_qty")
                .numberCol("basePerf", "pr.base_perf")
                .numberCol("overUnitPrice", "pr.over_unit_price")
                .dateCol("updatedAt", "pr.updated_at")
                .build();
    }
}
