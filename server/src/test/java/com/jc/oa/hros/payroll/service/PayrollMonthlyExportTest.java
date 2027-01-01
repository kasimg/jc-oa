package com.jc.oa.hros.payroll.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jc.oa.common.web.BizException;
import com.jc.oa.hros.payroll.PayrollMonthlyExportConstants;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.entity.PayrollMonthlyEntity;
import com.jc.oa.hros.payroll.mapper.PayrollAttendanceRefMapper.AttMonthlyRow;
import com.jc.oa.hros.payroll.service.PayrollMonthlyExportService.ExportPlan;
import com.jc.oa.hros.payroll.service.support.PayrollMonthlyExportXlsxSupport;
import com.jc.oa.hros.payroll.service.support.PayrollMonthlyExportXlsxSupport.Column;
import com.jc.oa.hros.payroll.service.support.PayrollMonthlyExportXlsxSupport.Row;
import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 月度计薪单 xlsx 导出单测 (2026-12-01 导出重构): 列计划落位/追加顺序、逐行 R/X/Y/Z 平账、
 * 两级表头与合并区、考勤闸点名与超长截断。纯 JUnit + POI, 不起 Spring。
 */
class PayrollMonthlyExportTest {

    private static final String TEST_TITLE = "2026年12月 月度计薪单 · 测试组";

    /** 测试项目集: 命中固定列 + 自定义应发 1 条 + 未匹配扣项 4 条 (宿舍费/旷工/入职折算/离职折算, 不导出)
     *  + 日报扣款/全勤奖扣除落 Q 列合计; 对应模板 23 固定列 + 1 追加应发列 = 24 金额列 */
    private static List<PayrollItemEntity> testItems() {
        return List.of(
                item(1, "基本工资", 1), item(2, "岗位津贴", 1), item(3, "全勤奖", 1),
                item(4, "养老", 2), item(5, "医疗", 2), item(6, "失业", 2), item(7, "补充医疗", 2),
                item(8, "公积金", 2), item(9, "全勤补充", 1), item(10, "宿舍费", 2),
                item(11, "团队策划补贴", 1), item(12, "日报扣款", 2), item(13, "全勤奖扣除", 2),
                item(14, "旷工扣除", 2), item(15, "入职折算扣款", 2), item(16, "离职折算扣款", 2));
    }

    private static PayrollItemEntity item(long id, String name, int category) {
        PayrollItemEntity item = new PayrollItemEntity();
        item.setId(id);
        item.setName(name);
        item.setCategory(category);
        return item;
    }

    private static PayrollMonthlyEntity monthly(long id, long employeeId, String gross, String tax, String net) {
        PayrollMonthlyEntity monthly = new PayrollMonthlyEntity();
        monthly.setId(id);
        monthly.setEmployeeId(employeeId);
        monthly.setGrossAmount(new BigDecimal(gross));
        monthly.setTaxAmount(new BigDecimal(tax));
        monthly.setNetAmount(new BigDecimal(net));
        return monthly;
    }

    /** 单行样例: 基本 1215 + 全勤补充 30 (可视收入 1245) / 五险一金 245 / Q 列 7+3=10 / 未匹配扣项 50 不导出;
     *  引擎口径 (V248): gross = 收入 − 五险一金 = 1000, net = gross − 税 = 990 */
    private static Row sampleRow(ExportPlan plan) {
        Map<Long, BigDecimal> amounts = new LinkedHashMap<>();
        amounts.put(1L, new BigDecimal("1215"));
        amounts.put(4L, new BigDecimal("100"));
        amounts.put(5L, new BigDecimal("50"));
        amounts.put(6L, new BigDecimal("10"));
        amounts.put(7L, new BigDecimal("5"));
        amounts.put(8L, new BigDecimal("80"));
        amounts.put(9L, new BigDecimal("30"));
        amounts.put(10L, new BigDecimal("50"));
        amounts.put(12L, new BigDecimal("7"));
        amounts.put(13L, new BigDecimal("3"));
        AttMonthlyRow att = new AttMonthlyRow(100L, 0, 0, 0, 0, BigDecimal.ZERO, 1, 0, new BigDecimal("20"));
        Row assembled = PayrollMonthlyExportService.rowOf(
                monthly(1L, 100L, "1000", "10", "990"), amounts, att, plan);
        return new Row("张三", "zhangsan", assembled.attendDays(), assembled.amounts());
    }

    private static byte[] buildSample(ExportPlan plan) {
        return PayrollMonthlyExportXlsxSupport.build(TEST_TITLE, plan.columns(),
                List.of(sampleRow(plan)));
    }

    @Test
    @DisplayName("列计划: 26 列固定骨架 D..Z 按图落位, 工资收入 11 列 / 其他事项 3 列 / 扣除项目 7 列")
    void planOfLaysOutFixedColumns() {
        ExportPlan plan = PayrollMonthlyExportService.planOf(List.of());
        List<Column> columns = plan.columns();
        assertThat(columns).hasSize(23);
        List<String> fixedHeads = List.of(
                PayrollMonthlyExportConstants.EXPORT_HEAD_BASE, PayrollMonthlyExportConstants.EXPORT_HEAD_POSITION,
                PayrollMonthlyExportConstants.EXPORT_HEAD_HOUSE, PayrollMonthlyExportConstants.EXPORT_HEAD_FULL_ATTEND,
                PayrollMonthlyExportConstants.EXPORT_HEAD_SENIORITY, PayrollMonthlyExportConstants.EXPORT_HEAD_PROJECT_BONUS,
                PayrollMonthlyExportConstants.EXPORT_HEAD_PERF, PayrollMonthlyExportConstants.EXPORT_HEAD_PERF_BONUS,
                PayrollMonthlyExportConstants.EXPORT_HEAD_OVERTIME, PayrollMonthlyExportConstants.EXPORT_HEAD_PART_TIME,
                PayrollMonthlyExportConstants.EXPORT_HEAD_TEAM_BONUS, PayrollMonthlyExportConstants.EXPORT_HEAD_PERSONAL_LEAVE,
                PayrollMonthlyExportConstants.EXPORT_HEAD_SICK_LEAVE, PayrollMonthlyExportConstants.EXPORT_HEAD_DAILY_DEDUCT,
                PayrollMonthlyExportConstants.EXPORT_HEAD_GROSS, PayrollMonthlyExportConstants.EXPORT_HEAD_PENSION,
                PayrollMonthlyExportConstants.EXPORT_HEAD_MEDICAL, PayrollMonthlyExportConstants.EXPORT_HEAD_UNEMPLOYMENT,
                PayrollMonthlyExportConstants.EXPORT_HEAD_MAJOR_MEDICAL, PayrollMonthlyExportConstants.EXPORT_HEAD_FUND,
                PayrollMonthlyExportConstants.EXPORT_HEAD_INSURANCE, PayrollMonthlyExportConstants.EXPORT_HEAD_TAX,
                PayrollMonthlyExportConstants.EXPORT_HEAD_NET);
        assertThat(columns).extracting(Column::header).containsExactlyElementsOf(fixedHeads);
        assertThat(columns.subList(0, 11)).extracting(Column::group)
                .containsOnly(PayrollMonthlyExportConstants.EXPORT_GROUP_INCOME);
        assertThat(columns.subList(11, 14)).extracting(Column::group)
                .containsOnly(PayrollMonthlyExportConstants.EXPORT_GROUP_OTHER);
        assertThat(columns.subList(15, 22)).extracting(Column::group)
                .containsOnly(PayrollMonthlyExportConstants.EXPORT_GROUP_DEDUCTION);
        assertThat(columns.get(14).header()).as("应发工资 (图样原 R 列)").isEqualTo("应发工资");
        assertThat(columns.get(14).group()).isNull();
        assertThat(columns.get(22).group()).isNull();
    }

    @Test
    @DisplayName("列计划: 应发追加并入工资收入接 N 后 / 扣除项目固定 7 列")
    void planOfAppendsUnmatchedItems() {
        ExportPlan plan = PayrollMonthlyExportService.planOf(testItems());
        List<Column> columns = plan.columns();
        assertThat(columns).hasSize(24);
        assertThat(columns.get(11).header()).isEqualTo("全勤补充");
        assertThat(columns.get(11).group()).isEqualTo(PayrollMonthlyExportConstants.EXPORT_GROUP_INCOME);
        assertThat(plan.columnItemIds().get(11)).containsExactly(9L);
        assertThat(columns.subList(12, 15)).extracting(Column::header).containsExactly(
                PayrollMonthlyExportConstants.EXPORT_HEAD_PERSONAL_LEAVE,
                PayrollMonthlyExportConstants.EXPORT_HEAD_SICK_LEAVE,
                PayrollMonthlyExportConstants.EXPORT_HEAD_DAILY_DEDUCT);
        assertThat(columns.subList(12, 15)).extracting(Column::group)
                .containsOnly(PayrollMonthlyExportConstants.EXPORT_GROUP_OTHER);
        assertThat(columns.get(15).header()).isEqualTo(PayrollMonthlyExportConstants.EXPORT_HEAD_GROSS);
        assertThat(columns.get(15).group()).isNull();
        assertThat(columns.subList(16, 23)).extracting(Column::header).containsExactly(
                PayrollMonthlyExportConstants.EXPORT_HEAD_PENSION,
                PayrollMonthlyExportConstants.EXPORT_HEAD_MEDICAL,
                PayrollMonthlyExportConstants.EXPORT_HEAD_UNEMPLOYMENT,
                PayrollMonthlyExportConstants.EXPORT_HEAD_MAJOR_MEDICAL,
                PayrollMonthlyExportConstants.EXPORT_HEAD_FUND,
                PayrollMonthlyExportConstants.EXPORT_HEAD_INSURANCE,
                PayrollMonthlyExportConstants.EXPORT_HEAD_TAX);
        assertThat(columns.subList(16, 23)).extracting(Column::group)
                .containsOnly(PayrollMonthlyExportConstants.EXPORT_GROUP_DEDUCTION);
        assertThat(plan.columnItemIds().subList(16, 21)).containsExactly(
                List.of(4L), List.of(5L), List.of(6L), List.of(7L), List.of(8L));
        assertThat(columns.get(10).header()).isEqualTo(PayrollMonthlyExportConstants.EXPORT_HEAD_TEAM_BONUS);
        assertThat(columns.get(10).group()).isEqualTo(PayrollMonthlyExportConstants.EXPORT_GROUP_INCOME);
        assertThat(plan.columnItemIds().get(10)).as("团队策划补贴落 N 列").containsExactly(11L);
        assertThat(plan.columnItemIds().get(14)).as("Q 列合计日报扣款 + 全勤奖扣除").containsExactly(12L, 13L);
        assertThat(columns.get(23).header()).isEqualTo(PayrollMonthlyExportConstants.EXPORT_HEAD_NET);
        assertThat(columns.get(23).group()).isNull();
        assertThat(plan.grossCol()).isEqualTo(15);
        assertThat(plan.insuranceCols()).containsExactly(16, 17, 18, 19, 20);
        assertThat(plan.deductTotalCol()).isEqualTo(21);
        assertThat(plan.taxCol()).isEqualTo(22);
        assertThat(plan.netCol()).isEqualTo(23);
    }

    @Test
    @DisplayName("列计划: 未匹配扣项不导出 (宿舍费/旷工/入职折算/离职折算), 扣除项目固定 7 列")
    void unmatchedDeductionItemsAreNotExported() {
        ExportPlan plan = PayrollMonthlyExportService.planOf(testItems());
        assertThat(plan.columns()).extracting(Column::header).doesNotContain(
                "宿舍费", "日报扣款", "全勤奖扣除", "旷工扣除", "入职折算扣款", "离职折算扣款");
        assertThat(plan.columnItemIds().stream().flatMap(List::stream).toList())
                .doesNotContain(10L, 14L, 15L, 16L).contains(12L, 13L);
        assertThat(plan.columns().stream()
                .filter(c -> PayrollMonthlyExportConstants.EXPORT_GROUP_DEDUCTION.equals(c.group()))
                .toList()).as("扣除项目组只有固定 7 列").hasSize(7);
    }

    @Test
    @DisplayName("列计划: N 长名候选命中 / Q 列聚合 日报扣款 + 全勤奖扣除（旧名兼容）")
    void candidateAliasesMatchFixedColumns() {
        ExportPlan team = PayrollMonthlyExportService.planOf(
                List.of(item(1, "团队策划补贴/项目奖励/证书补贴", 1)));
        assertThat(team.columnItemIds().get(10)).as("N 列完整长名候选").containsExactly(1L);
        ExportPlan both = PayrollMonthlyExportService.planOf(
                List.of(item(2, "日报扣款", 2), item(3, "全勤奖扣除", 2), item(5, "日报及迟到早退扣款", 2)));
        assertThat(both.columnItemIds().get(13)).as("Q 列三项并存合计 (新名 + 旧名兼容)").containsExactly(2L, 3L, 5L);
        ExportPlan single = PayrollMonthlyExportService.planOf(List.of(item(4, "全勤奖扣除", 2)));
        assertThat(single.columnItemIds().get(13)).as("Q 列单挂只取其一").containsExactly(4L);
        ExportPlan legacy = PayrollMonthlyExportService.planOf(List.of(item(6, "日报及迟到早退扣款", 2)));
        assertThat(legacy.columnItemIds().get(13)).as("Q 列旧名候选兼容未改名区").containsExactly(6L);
    }

    @Test
    @DisplayName("造表: 标题/两级表头/纵向与横向合并区落位")
    void buildWritesTwoLevelHeaderAndMerges() throws Exception {
        ExportPlan plan = PayrollMonthlyExportService.planOf(testItems());
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(buildSample(plan)))) {
            Sheet sheet = wb.getSheetAt(0);
            assertThat(sheet.getSheetName()).isEqualTo(PayrollMonthlyExportConstants.EXPORT_SHEET_NAME);
            assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).isEqualTo(TEST_TITLE);
            assertThat((int) sheet.getRow(0).getHeight())
                    .isEqualTo(PayrollMonthlyExportConstants.EXPORT_ROW_HEIGHT_TITLE_TWIPS);
            assertThat((int) sheet.getRow(2).getHeight())
                    .isEqualTo(PayrollMonthlyExportConstants.EXPORT_ROW_HEIGHT_HEAD_TWIPS);
            assertThat(sheet.getRow(2).getCell(3).getStringCellValue())
                    .isEqualTo(PayrollMonthlyExportConstants.EXPORT_HEAD_BASE);
            assertThat(sheet.getRow(2).getCell(17).getStringCellValue())
                    .isEqualTo(PayrollMonthlyExportConstants.EXPORT_HEAD_DAILY_DEDUCT);
            assertThat(sheet.getRow(1).getCell(3).getStringCellValue())
                    .isEqualTo(PayrollMonthlyExportConstants.EXPORT_GROUP_INCOME);
            assertThat(sheet.getRow(1).getCell(15).getStringCellValue())
                    .isEqualTo(PayrollMonthlyExportConstants.EXPORT_GROUP_OTHER);
            assertThat(sheet.getRow(1).getCell(19).getStringCellValue())
                    .isEqualTo(PayrollMonthlyExportConstants.EXPORT_GROUP_DEDUCTION);
            assertThat(sheet.getRow(1).getCell(3 + plan.grossCol()).getStringCellValue())
                    .isEqualTo(PayrollMonthlyExportConstants.EXPORT_HEAD_GROSS);
            assertThat(sheet.getRow(1).getCell(3 + plan.netCol()).getStringCellValue())
                    .isEqualTo(PayrollMonthlyExportConstants.EXPORT_HEAD_NET);
            assertThat(merged(sheet, 1, 2, 0, 0)).as("A 行1-2 纵向合并").isTrue();
            assertThat(merged(sheet, 1, 1, 3, 14)).as("D..O 工资收入(含追加应发列)横向合并").isTrue();
            assertThat(merged(sheet, 1, 1, 15, 17)).as("其他事项横向合并").isTrue();
            assertThat(merged(sheet, 1, 1, 19, 25)).as("扣除项目固定 S..Y 横向合并").isTrue();
            assertThat(merged(sheet, 1, 2, 3 + plan.grossCol(), 3 + plan.grossCol())).isTrue();
            assertThat(merged(sheet, 1, 2, 3 + plan.netCol(), 3 + plan.netCol())).isTrue();
        }
    }

    @Test
    @DisplayName("造表: A/B/C 数据与 0.00 金额, 逐行 Z = R − X − Y 平账")
    void buildWritesBalancedAmountRow() throws Exception {
        ExportPlan plan = PayrollMonthlyExportService.planOf(testItems());
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(buildSample(plan)))) {
            Sheet sheet = wb.getSheetAt(0);
            assertThat(sheet.getRow(3).getCell(0).getStringCellValue()).isEqualTo("张三");
            assertThat(sheet.getRow(3).getCell(1).getStringCellValue()).isEqualTo("zhangsan");
            assertThat(sheet.getRow(3).getCell(2).getStringCellValue()).isEqualTo("20");
            assertThat(number(sheet, 3, 3)).isEqualTo(1215.0);
            double gross = number(sheet, 3, 3 + plan.grossCol());
            double insurance = number(sheet, 3, 3 + plan.deductTotalCol());
            double tax = number(sheet, 3, 3 + plan.taxCol());
            double net = number(sheet, 3, 3 + plan.netCol());
            assertThat(gross).as("R = 引擎应发 1000 + 五险一金 245 (V248 五项均参与应发)").isEqualTo(1245.0);
            assertThat(insurance).as("X = 养老+医疗+失业+补充医疗+公积金, 不含未匹配扣项 50").isEqualTo(245.0);
            assertThat(number(sheet, 3, 3 + 14)).as("Q = 日报扣款 7 + 全勤奖扣除 3").isEqualTo(10.0);
            assertThat(tax).isEqualTo(10.0);
            assertThat(net).isEqualTo(990.0);
            assertThat(net).as("Z = R − X − Y").isEqualTo(gross - insurance - tax);
            assertThat(sheet.getRow(3).getCell(3 + plan.grossCol()).getCellStyle().getDataFormatString())
                    .isEqualTo(PayrollMonthlyExportConstants.EXPORT_MONEY_FORMAT);
        }
    }

    @Test
    @DisplayName("V332 实出勤列小数去尾零: 22.500 → 22.5")
    void attendDaysDecimalTextStripsZeros() throws Exception {
        ExportPlan plan = PayrollMonthlyExportService.planOf(testItems());
        Row row = new Row("李四", "lisi", new BigDecimal("22.500"), sampleRow(plan).amounts());
        byte[] bytes = PayrollMonthlyExportXlsxSupport.build(TEST_TITLE, plan.columns(), List.of(row));
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            assertThat(wb.getSheetAt(0).getRow(3).getCell(2).getStringCellValue()).isEqualTo("22.5");
        }
    }

    @Test
    @DisplayName("考勤闸: 无月报或未确认整单拒导并点名")
    void attendanceGateNamesBadRows() {
        List<PayrollMonthlyEntity> rows = List.of(
                monthly(1L, 100L, "0", "0", "0"), monthly(2L, 200L, "0", "0", "0"));
        Map<Long, AttMonthlyRow> attByRowId = new LinkedHashMap<>();
        attByRowId.put(1L, new AttMonthlyRow(100L, 0, 0, 0, 0, BigDecimal.ZERO, 0, 0, new BigDecimal("20")));
        Map<Long, String> names = new LinkedHashMap<>();
        names.put(100L, "张三");
        names.put(200L, "李四");

        assertThatThrownBy(() -> PayrollMonthlyExportService.requireAttendanceConfirmed(rows, attByRowId, names))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("张三")
                .hasMessageContaining("李四")
                .satisfies(e -> assertThat(((BizException) e).getErrorCode().code()).isEqualTo("SAL-1131"));
    }

    @Test
    @DisplayName("考勤闸: 点名名单超 50 人截断为前 50 + 总人数")
    void attendanceGateTruncatesLongNames() {
        List<String> many = new ArrayList<>();
        for (int i = 1; i <= PayrollMonthlyExportConstants.EXPORT_ATT_NAMES_MAX + 1; i++) {
            many.add(String.format("员工%d", i));
        }
        int total = PayrollMonthlyExportConstants.EXPORT_ATT_NAMES_MAX + 1;
        assertThat(PayrollMonthlyExportService.namesText(many)).contains(String.format("…（共%d人）", total));
    }

    private static boolean merged(Sheet sheet, int firstRow, int lastRow, int firstCol, int lastCol) {
        return sheet.getMergedRegions().stream().anyMatch(r -> r.getFirstRow() == firstRow
                && r.getLastRow() == lastRow && r.getFirstColumn() == firstCol
                && r.getLastColumn() == lastCol);
    }

    private static double number(Sheet sheet, int rowIndex, int col) {
        return sheet.getRow(rowIndex).getCell(col).getNumericCellValue();
    }
}
