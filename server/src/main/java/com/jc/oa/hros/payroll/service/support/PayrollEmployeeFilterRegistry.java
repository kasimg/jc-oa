package com.jc.oa.hros.payroll.service.support;

import com.jc.oa.common.web.tablefilter.TableFilterLabelSupport;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.enums.PayrollMonthlyStatusEnum;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * 薪酬员工面与绩效规则列白名单注册表 (monthlies / monthly-grid / archives / archive-grid / settlements / baseArchives)。
 */
@Component
public class PayrollEmployeeFilterRegistry {

    private static final String COL_EMPLOYEE_NAME = "employeeName";
    private static final String COL_STATUS = "status";
    private static final String COL_GROSS = "grossAmount";
    private static final String COL_TAX = "taxAmount";
    private static final String COL_NET = "netAmount";
    private static final String EXPR_EMP_NAME = "e.emp_name";
    private static final String EXPR_ATT_UNCONFIRMED = "CASE WHEN EXISTS ("
            + "SELECT 1 FROM hros_att_monthly att"
            + " WHERE att.employee_id = m.employee_id AND att.stat_year = m.stat_year"
            + " AND att.stat_month = m.stat_month AND att.deleted = false AND att.confirm_status = 0)"
            + " THEN '考勤未确认' ELSE NULL END";

    /** 月度计薪单列白名单。 */
    public TableFilterRegistry monthlies(Map<String, String> groupLabels) {
        return TableFilterRegistry.builder()
                .textCol(COL_EMPLOYEE_NAME, EXPR_EMP_NAME)
                .longDictCol("groupName", "m.group_id", "NULLIF(BTRIM(ag.name), '')",
                        groupLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(groupLabels, kw),
                        Set.of("groupName", "groupId"))
                .dateCol("period", "make_date(m.stat_year, m.stat_month, 1)",
                        Set.of("period", "statYear", "statMonth"))
                .intDictCol(COL_STATUS, "m.status",
                        raw -> TableFilterLabelSupport.intLabel(raw, PayrollMonthlyStatusEnum::textOf),
                        PayrollEmployeeFilterRegistry::matchMonthlyStatuses, Set.of(COL_STATUS))
                .numberCol(COL_GROSS, "m.gross_amount")
                .numberCol(COL_TAX, "m.tax_amount")
                .numberCol(COL_NET, "m.net_amount")
                .textCol("att", EXPR_ATT_UNCONFIRMED, Set.of("att", "attUnconfirmed"))
                .build();
    }

    /** 月度计薪整表网格列白名单 (含动态薪资项目金额列与基地项目绩效列)。 */
    public TableFilterRegistry monthlyGrid(List<PayrollItemEntity> items) {
        TableFilterRegistry.Builder builder = TableFilterRegistry.builder()
                .textCol(COL_EMPLOYEE_NAME, EXPR_EMP_NAME)
                .numberCol(COL_GROSS, "m.gross_amount")
                .numberCol(COL_TAX, "m.tax_amount")
                .numberCol(COL_NET, "m.net_amount")
                .intDictCol(COL_STATUS, "m.status",
                        raw -> TableFilterLabelSupport.intLabel(raw, PayrollMonthlyStatusEnum::textOf),
                        PayrollEmployeeFilterRegistry::matchMonthlyStatuses, Set.of(COL_STATUS));
        for (PayrollItemEntity item : items) {
            String expr = jsonbItemAmountExpr("m.item_values", item.getId(), BigDecimal.ZERO);
            builder.numberCol("col_" + item.getId(), expr);
            if (Integer.valueOf(PayrollItemValueKindEnum.BASE_PROJECT_PERF.code()).equals(item.getValueKind())) {
                builder.numberCol("basePerf", expr);
            }
        }
        return builder.build();
    }

    /** 本部/保密区薪资档案台账列白名单。 */
    public TableFilterRegistry archives() {
        String totalExpr = "COALESCE((SELECT SUM(COALESCE((elem->>'amount')::numeric, 0))"
                + " FROM jsonb_array_elements(cur.item_values) elem), 0)";
        return TableFilterRegistry.builder()
                .textCol(COL_EMPLOYEE_NAME, EXPR_EMP_NAME)
                .numberCol("currentTotal", totalExpr)
                .numberCol("versionCount", "arch_agg.version_count")
                .dateCol("latestEnableDate", "cur.enable_date")
                .build();
    }

    /** 薪资档案基准值网格列白名单 (含动态基准项目列)。 */
    public TableFilterRegistry archiveGrid(List<PayrollItemEntity> items) {
        TableFilterRegistry.Builder builder = TableFilterRegistry.builder()
                .textCol(COL_EMPLOYEE_NAME, EXPR_EMP_NAME);
        for (PayrollItemEntity item : items) {
            String expr = jsonbItemAmountExpr("eff.item_values", item.getId(), item.getDefaultAmount());
            builder.numberCol(String.valueOf(item.getId()), expr);
        }
        return builder.build();
    }

    /** 离职结算台账列白名单。 */
    public TableFilterRegistry settlements() {
        String empExpr = "COALESCE(NULLIF(BTRIM(e.emp_name), ''), '"
                + PayrollConstants.EMPLOYEE_DELETED_TEXT + "')";
        return TableFilterRegistry.builder()
                .textCol(COL_EMPLOYEE_NAME, empExpr)
                .dateCol("hireDate", "e.hire_date")
                .dateCol("formalDate", "e.formal_dt")
                .dateCol("leaveDate", "s.leave_date")
                .dateCol("settlementDate", "s.settlement_date")
                .numberCol("totalAmount", "s.total_amount")
                .build();
    }

    /** 基地花名册个人定薪列白名单。 */
    public TableFilterRegistry baseArchives(List<PayrollItemEntity> baseItems,
            Map<String, String> deptLabels) {
        String totalExpr = "COALESCE((SELECT SUM(COALESCE((elem->>'amount')::numeric, 0))"
                + " FROM jsonb_array_elements(COALESCE(cur.item_values, '[]'::jsonb)) elem), 0)";
        TableFilterRegistry.Builder builder = TableFilterRegistry.builder()
                .textCol("empNo", "e.emp_no")
                .textCol(COL_EMPLOYEE_NAME, EXPR_EMP_NAME)
                .longDictCol("deptName", "e.department_id", "NULLIF(BTRIM(d.name), '')",
                        deptLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(deptLabels, kw),
                        Set.of("deptName", "departmentId"))
                .numberCol("currentTotal", totalExpr)
                .dateCol("latestEnableDate", "cur.enable_date")
                .numberCol("versionCount", "COALESCE(arch_agg.version_count, 0)");
        for (PayrollItemEntity item : baseItems) {
            String expr = jsonbItemAmountExpr("COALESCE(cur.item_values, '[]'::jsonb)",
                    item.getId(), BigDecimal.ZERO);
            builder.numberCol("item_" + item.getId(), expr);
        }
        return builder.build();
    }

    private static String jsonbItemAmountExpr(String jsonCol, Long itemId, BigDecimal fallback) {
        String sub = "(SELECT (elem->>'amount')::numeric FROM jsonb_array_elements(" + jsonCol + ") elem"
                + " WHERE CASE WHEN elem->>'itemId' ~ '^[0-9]+$' THEN (elem->>'itemId')::bigint ELSE -1 END = "
                + itemId + " LIMIT 1)";
        if (fallback == null) {
            return sub;
        }
        return "COALESCE(" + sub + ", " + fallback.toPlainString() + ")";
    }

    private static List<String> matchMonthlyStatuses(String kw) {
        return TableFilterLabelSupport.matchIntEnum(PayrollMonthlyStatusEnum.values(),
                PayrollMonthlyStatusEnum::code, PayrollMonthlyStatusEnum::text, kw);
    }
}
