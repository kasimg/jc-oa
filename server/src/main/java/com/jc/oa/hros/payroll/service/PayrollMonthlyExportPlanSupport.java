package com.jc.oa.hros.payroll.service;

import static com.jc.oa.hros.payroll.service.support.PayrollMonthlyExportXlsxSupport.FIXED_COLUMNS;

import com.jc.oa.hros.payroll.PayrollMonthlyExportConstants;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.enums.PayrollItemCategoryEnum;
import com.jc.oa.hros.payroll.service.PayrollMonthlyExportService.ExportPlan;
import com.jc.oa.hros.payroll.service.support.PayrollMonthlyExportXlsxSupport.Column;
import com.jc.oa.hros.payroll.service.support.PayrollMonthlyExportXlsxSupport.FixedColumn;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 月度计薪单 xlsx 导出列计划装配辅助 (从 PayrollMonthlyExportService 拆出以控文件长度)。
 */
final class PayrollMonthlyExportPlanSupport {

    /** 固定列下标: N 工资收入末列 / O~Q 其他事项 / R 应发工资 / S~W 保险 / X 保险合计 / Y 个税 / Z 实发 */
    private static final int COL_N = 10;
    private static final int COL_Q = 13;
    private static final int COL_R = 14;
    private static final int COL_S = 15;
    private static final int COL_W = 19;
    private static final int COL_X = 20;
    private static final int WIDTH_APPEND = 12;

    private PayrollMonthlyExportPlanSupport() {
    }

    static ExportPlan planOf(List<PayrollItemEntity> items) {
        List<List<Long>> fixedItemIds = new ArrayList<>();
        Set<Long> used = new LinkedHashSet<>();
        for (FixedColumn fixed : FIXED_COLUMNS) {
            fixedItemIds.add(matchItemIds(fixed, items, used));
        }
        List<PayrollItemEntity> incomeExtra = items.stream()
                .filter(i -> !used.contains(i.getId()))
                .filter(PayrollMonthlyExportPlanSupport::isIncome)
                .toList();
        return assemble(fixedItemIds, incomeExtra);
    }

    private static ExportPlan assemble(List<List<Long>> fixedItemIds, List<PayrollItemEntity> incomeExtra) {
        List<Column> columns = new ArrayList<>();
        List<List<Long>> ids = new ArrayList<>();
        for (int i = 0; i <= COL_N; i++) {
            addFixed(columns, ids, i, fixedItemIds);
        }
        for (PayrollItemEntity item : incomeExtra) {
            addExtra(columns, ids, item, PayrollMonthlyExportConstants.EXPORT_GROUP_INCOME);
        }
        for (int i = COL_N + 1; i <= COL_Q; i++) {
            addFixed(columns, ids, i, fixedItemIds);
        }
        int grossCol = columns.size();
        addFixed(columns, ids, COL_R, fixedItemIds);
        for (int i = COL_S; i <= COL_W; i++) {
            addFixed(columns, ids, i, fixedItemIds);
        }
        int deductTotalCol = columns.size();
        for (int i = COL_X; i < FIXED_COLUMNS.size(); i++) {
            addFixed(columns, ids, i, fixedItemIds);
        }
        List<Integer> insuranceCols = new ArrayList<>();
        for (int i = COL_S; i <= COL_W; i++) {
            insuranceCols.add(grossCol + 1 + i - COL_S);
        }
        return new ExportPlan(columns, ids, grossCol, insuranceCols,
                deductTotalCol, deductTotalCol + 1, deductTotalCol + 2);
    }

    private static List<Long> matchItemIds(FixedColumn fixed, List<PayrollItemEntity> items, Set<Long> used) {
        boolean aggregate = PayrollMonthlyExportConstants.EXPORT_HEAD_DAILY_DEDUCT.equals(fixed.header());
        List<Long> ids = new ArrayList<>();
        for (PayrollItemEntity item : items) {
            if (used.contains(item.getId()) || !fixed.candidates().contains(item.getName())) {
                continue;
            }
            used.add(item.getId());
            ids.add(item.getId());
            if (!aggregate) {
                break;
            }
        }
        return List.copyOf(ids);
    }

    private static void addFixed(List<Column> columns, List<List<Long>> ids, int at, List<List<Long>> fixedItemIds) {
        FixedColumn fixed = FIXED_COLUMNS.get(at);
        columns.add(new Column(fixed.header(), fixed.group(), fixed.width(), fixed.fillHex()));
        ids.add(fixedItemIds.get(at));
    }

    private static void addExtra(List<Column> columns, List<List<Long>> ids, PayrollItemEntity item, String group) {
        columns.add(new Column(item.getName(), group, WIDTH_APPEND, null));
        ids.add(List.of(item.getId()));
    }

    private static boolean isIncome(PayrollItemEntity item) {
        return Integer.valueOf(PayrollItemCategoryEnum.GROSS.code()).equals(item.getCategory());
    }
}
