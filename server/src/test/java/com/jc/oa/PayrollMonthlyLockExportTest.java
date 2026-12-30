package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.hros.payroll.dto.PayrollSelfSlipsReadResult;
import com.jc.oa.hros.payroll.service.PayrollSlipQueryService;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 切片 4 端到端 (计划 §3.1 #6/#7/#18/#19; 方案 D11/D12/D20/D26/D34/D36):
 * 月度单基准值格读写同锁 (SAL-1124 / 详情 editable=false)、每月手填格照旧可改、
 * 月度单导出剔除固定值四关列且统计列保留、工资条中间量每次现查 (不重启上下文)。
 */
@Tag("data-safety")
class PayrollMonthlyLockExportTest extends PayrollEngineTestSupport {

    @Autowired
    private PayrollSlipQueryService slipQueryService;

    @BeforeEach
    void purgeSlipFixtures() {
        jdbc.update("delete from hros_sal_slip_row where batch_id in "
                + "(select id from hros_sal_slip_batch where stat_year = ?)", YEAR);
        jdbc.update("delete from hros_sal_slip_batch where stat_year = ?", YEAR);
    }

    /** 详情读面单列 (列名命中; 未命中回空 Map) */
    private Map<?, ?> detailColumn(long employeeId, String itemName) {
        String resp = get("/api/payroll/monthly?id=" + monthlyIdOf(employeeId));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        for (Map<?, ?> col : JsonPath.<List<Map<?, ?>>>read(resp, "$.data.rows.columns")) {
            if (itemName.equals(col.get("itemName"))) {
                return col;
            }
        }
        return Map.of();
    }

    /** 自建固定值项目 (extra = fixedValueMode / 四布尔等), 返回 id */
    private long newItem(String name, Map<String, Object> extra) {
        String resp = saveItem(null, name, 1, extra);
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        return Long.parseLong(dataValue(resp, "id"));
    }

    private String editValue(long employeeId, long itemId, String amount) {
        return post("/api/payroll/monthly/edit-value", Map.of(
                "monthlyId", String.valueOf(monthlyIdOf(employeeId)),
                "itemId", String.valueOf(itemId),
                "amount", amount));
    }

    @Test
    @DisplayName("固定值基准值格 (3.1 #6): 详情 editable=false, 人工改值拒 SAL-1124 (历史基准项同样锁)")
    void baseValueFixedColumnLocked() {
        String name = "锁定基准项" + SEQ.incrementAndGet();
        long lockedItem = newItem(name, Map.of("fixedValueMode", 1));
        long groupId = group(template(List.of(baseId, lockedItem)));
        long e = onboard(uniq(), "锁格员工" + SEQ.incrementAndGet(), 0, LocalDate.of(2024, 1, 5));
        bind(groupId, e);
        assertThat(code(generateAndCalculate(groupId))).isEqualTo("OK");

        assertThat(detailColumn(e, name).get("editable")).as("基准值格读侧锁灰").isEqualTo(false);
        assertThat(detailColumn(e, "基本工资").get("editable")).as("V281 存量固定值归基准值").isEqualTo(false);
        String rejected = editValue(e, lockedItem, "123");
        assertThat(code(rejected)).as(rejected).isEqualTo("SAL-1124");
        assertThat(code(editValue(e, baseId, "123"))).as("基本工资同为基准值").isEqualTo("SAL-1124");
        assertThat(statusOf(e)).as("拒在落库前, 状态不动").isEqualTo(2);
    }

    @Test
    @DisplayName("固定值每月手填格 (3.1 #7): 详情 editable=true, 人工改值照旧持久值直改回待计算")
    void monthlyFillFixedColumnEditable() {
        String name = "月填绩效项" + SEQ.incrementAndGet();
        long handFill = newItem(name, Map.of("fixedValueMode", 2));
        long groupId = group(template(List.of(handFill)));
        long e = onboard(uniq(), "手填员工" + SEQ.incrementAndGet(), 0, LocalDate.of(2024, 1, 5));
        bind(groupId, e);
        assertThat(code(generateAndCalculate(groupId))).isEqualTo("OK");

        assertThat(detailColumn(e, name).get("editable")).as("每月手填格不锁").isEqualTo(true);
        String resp = editValue(e, handFill, "900");
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        assertThat(columnsOf(e).get(name)).isEqualByComparingTo("900");
        assertThat(statusOf(e)).as("固定值直改回待计算 (既有语义)").isEqualTo(1);
    }

    @Test
    @DisplayName("月度单导出 (3.1 #18): 剔除固定值四布尔全关的基数列, 统计列与三合计保留")
    void exportSkipsCarrierColumnsButKeepsStat() throws IOException {
        String statName = "导出统计列" + SEQ.incrementAndGet();
        long stat = statItem(statName, List.of(baseId));
        long groupId = group(template(List.of(baseId, itemId("社保基数"), itemId("公积金基数"), stat)));
        long e = onboard(uniq(), "导出员工" + SEQ.incrementAndGet(), 0, LocalDate.of(2024, 1, 5));
        bind(groupId, e);
        seedSealedMonth(groupId);
        // 导出闸 (SAL-1131) 前置: 该员工该月已确认月报
        jdbc.update("insert into hros_att_monthly (employee_id, stat_year, stat_month, attend_days, confirm_status) "
                + "values (?, ?, ?, ?, 1)", e, YEAR, MONTH, 19);

        String resp = post("/api/payroll/monthly/export", period(groupId));
        assertThat(code(resp)).as(resp).isEqualTo("OK");
        String header = headerText(JsonPath.<String>read(resp, "$.data.xlsxBase64"));
        assertThat(header).contains("基本工资").contains(statName)
                .contains("应发工资").contains("个人所得税").contains("实发工资")
                .doesNotContain("社保基数").doesNotContain("公积金基数");
    }

    /** xlsx 两级表头拼接 (纵向合并列名在行1, 分组列名在行2) */
    private static String headerText(String base64) throws IOException {
        try (XSSFWorkbook wb = new XSSFWorkbook(
                new ByteArrayInputStream(Base64.getDecoder().decode(base64)))) {
            StringBuilder text = new StringBuilder();
            for (int r = 1; r <= 2; r++) {
                for (int c = 0; c < wb.getSheetAt(0).getRow(r).getLastCellNum(); c++) {
                    Cell cell = wb.getSheetAt(0).getRow(r).getCell(c);
                    text.append(cell == null ? "" : cell.getStringCellValue()).append(',');
                }
            }
            return text.toString();
        }
    }

    @Test
    @DisplayName("工资条中间量现查 (3.1 #19/D36): 首次读面后新建四布尔全关固定值项目, 列清单即时剔除")
    void slipCarrierColumnsRecomputedEachRead() {
        long groupId = group(template(List.of(baseId)));
        long e = onboard(uniq(), "工资条现查员" + SEQ.incrementAndGet(), 0, LocalDate.of(2024, 1, 5));
        bind(groupId, e);
        assertThat(code(generateAndCalculate(groupId))).isEqualTo("OK");
        assertThat(code(post("/api/payroll/monthly/confirm", period(groupId)))).isEqualTo("OK");
        String created = post("/api/payroll/slip-batch/create", Map.of("statYear", YEAR, "statMonth", MONTH));
        assertThat(code(created)).as(created).isEqualTo("OK");
        long batch = Long.parseLong(String.valueOf(JsonPath.parse(created).read("$.data", Object.class)));
        String sent = post("/api/payroll/slip-batch/send", Map.of("id", String.valueOf(batch)));
        assertThat(code(sent)).as(sent).isEqualTo("OK");

        // 第一次读: 旧实现把项目面装进进程级缓存的口子就在这一次
        assertThat(selfSlipItems(e)).extracting(PayrollSelfSlipsReadResult.SlipItem::itemName)
                .contains("基本工资");
        String carrierName = "现查载体系项" + SEQ.incrementAndGet();
        long carrier = newItem(carrierName, Map.of(
                "includeGross", false, "taxable", false, "includeNet", false, "includeCost", false));
        // 载体列直接追加进工资条行快照 (照月度单快照形状; 避免重启上下文即可复现旧缓存的漏网)
        String snapshot = jdbc.queryForObject(
                "select item_values from hros_sal_slip_row where employee_id = ?", String.class, e);
        List<PayrollCalcSupport.Column> columns = new ArrayList<>(PayrollCalcSupport.readColumns(snapshot));
        columns.add(PayrollCalcSupport.Column.of(carrier, carrierName, 1, BigDecimal.ZERO));
        jdbc.update("update hros_sal_slip_row set item_values = cast(? as jsonb) where employee_id = ?",
                PayrollCalcSupport.writeColumns(columns), e);

        assertThat(selfSlipItems(e)).extracting(PayrollSelfSlipsReadResult.SlipItem::itemName)
                .as("每次现查项目设置: 新建中间量列不出现 (D36)")
                .contains("基本工资").doesNotContain(carrierName);
    }

    /** 本人工资条列 (单行夹具: 仅一条已发送批行) */
    private List<PayrollSelfSlipsReadResult.SlipItem> selfSlipItems(long employeeId) {
        List<PayrollSelfSlipsReadResult.SelfSlipRow> rows = slipQueryService.selfSlips(employeeId);
        assertThat(rows).hasSize(1);
        return rows.get(0).items();
    }
}