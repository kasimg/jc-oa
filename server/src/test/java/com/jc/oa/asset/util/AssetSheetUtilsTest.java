package com.jc.oa.asset.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.support.ExcelTypeEnum;
import com.jc.oa.asset.enums.AssetColumnEnum;
import com.jc.oa.common.web.BizException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import com.alibaba.excel.write.builder.ExcelWriterSheetBuilder;

/**
 * xlsx/xls 读取原语单测 (文件轨): easyexcel 写 fixture 再读回, 锁 {@link AssetSheetUtils}
 * 三件事 —— 单元格转字符串形态 (数字 toPlainString/日期 ISO/布尔 是否)、sheet 认主
 * (名字含「资产/台账」, 否则第一张)、坏文件折 AST-0028。与 AssetCsvUtils 同构, 下游
 * AssetImportParser 两轨共用即靠这份同构兜底。
 */
class AssetSheetUtilsTest {

    private static final List<Object> HEADER = List.of("资产编号", "公司", "名称", "价格", "购入日期", "是否租赁");

    /** 写一张表: rows 为数据行 (Object 单元格); 返回 xlsx 字节 */
    private static byte[] xlsx(String sheetName, List<List<Object>> rows) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        EasyExcel.write(out).sheet(sheetName).doWrite(rows);
        return out.toByteArray();
    }

    private static List<Object> row(Object... cells) {
        return new ArrayList<>(List.of(cells));
    }

    private static List<List<Object>> sheet(List<Object>... dataRows) {
        List<List<Object>> rows = new ArrayList<>();
        rows.add(HEADER);
        rows.addAll(List.of(dataRows));
        return rows;
    }

    @Test
    void readsCellsToStringShapes() {
        byte[] x = xlsx("固定资产台账", sheet(
                row("JC-ZGS-2026-0001", "总公司", "笔记本A", new BigDecimal("1234.50"),
                        LocalDate.of(2026, 8, 15), Boolean.TRUE)));
        List<List<String>> raw = AssetSheetUtils.read(x);
        assertThat(raw.get(0)).containsExactly("资产编号", "公司", "名称", "价格", "购入日期", "是否租赁");
        // 布尔单元格 easyexcel 出字符串 true/false —— 有意不做是/否转换, 值域报错在 bind 层兜底
        assertThat(raw.get(1)).containsExactly("JC-ZGS-2026-0001", "总公司", "笔记本A",
                "1234.5", "2026-08-15", "true");
    }

    @Test
    void picksLedgerSheetNotChoiceSheet() {
        // 「下拉选项」在前, 主表在后 —— 认主表 (oa-src 同判: 名字含 资产/台账, 否则第一张)
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (var writer = EasyExcel.write(out).build()) {
            writer.write(List.<List<Object>>of(row("公司")), EasyExcel.writerSheet(0, "下拉选项").build());
            writer.write(sheet(row("JC-01", "总公司", "笔记本B")), EasyExcel.writerSheet(1, "固定资产台账").build());
        }
        List<List<String>> raw = AssetSheetUtils.read(out.toByteArray());
        assertThat(raw.get(0)).containsExactly("资产编号", "公司", "名称", "价格", "购入日期", "是否租赁");
    }

    @Test
    void fallsBackToFirstSheetWithoutMarker() {
        byte[] x = xlsx("Sheet1", sheet(row("JC-02", "总公司", "台式机C")));
        assertThat(AssetSheetUtils.read(x).get(1)).contains("JC-02");
    }

    @Test
    void padsEmptyRowsSoLineNoStaysTrue() {
        // 中间空行: 读侧行号要对得上用户文件里的行 (issues 的 lineNo 指得准)
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (var writer = EasyExcel.write(out).build()) {
            ExcelWriterSheetBuilder s = EasyExcel.writerSheet(0, "Sheet1");
            List<List<Object>> rows = new ArrayList<>();
            rows.add(HEADER);
            rows.add(row("JC-03", "总公司", "第一件"));
            rows.add(null); // 空行
            rows.add(row("JC-04", "总公司", "第三件"));
            writer.write(rows, s.build());
        }
        List<List<String>> raw = AssetSheetUtils.read(out.toByteArray());
        assertThat(raw).hasSize(4);
        assertThat(raw.get(1)).contains("第一件");
        assertThat(raw.get(2)).isEmpty(); // 空行补位
        assertThat(raw.get(3)).contains("第三件");
    }

    @Test
    void readsLegacyXls() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        EasyExcel.write(out).excelType(ExcelTypeEnum.XLS).sheet("固定资产台账")
                .doWrite(sheet(row("JC-05", "总公司", "老格式", new BigDecimal("7"),
                        LocalDate.of(2025, 1, 2), Boolean.FALSE)));
        List<List<String>> raw = AssetSheetUtils.read(out.toByteArray());
        assertThat(raw.get(1)).containsExactly("JC-05", "总公司", "老格式", "7", "2025-01-02", "false");
    }

    @Test
    void rejectsCorruptZipBytes() {
        // 纯文本会被 easyexcel 当 CSV 宽容读掉 (那是合法路径, 折 AST-0012); 真折 AST-0028 的是「zip 魔数开头但内容烂」
        byte[] corrupt = new byte[] {'P', 'K', 3, 4, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16};
        assertThatThrownBy(() -> AssetSheetUtils.read(corrupt))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("读不了");
    }

    @Test
    void writeLedgerReadsBackRoundTrip() {
        // 导出 xlsx 喂回读侧 = 往返自洽 (台账主表名含「台账」被认, 隐藏「选项」表不抢主表)
        String[] headers = AssetColumnEnum.ledgerHeaders();
        List<Object> data = row("JC-ZGS-2026-0001", "总公司", "笔记本A", "电脑", "MacBook", "SN1",
                "2026-08-15", "1234.50", "购买", "否", "否", "", "工位", "研发部", "公共设备", "备注", "在库", "", "闲置");
        Map<Integer, List<String>> opts = new LinkedHashMap<>();
        opts.put(1, List.of("总公司", "子公司"));
        byte[] x = AssetSheetUtils.writeLedger(headers, List.of(data), opts, false);
        List<List<String>> raw = AssetSheetUtils.read(x);
        assertThat(raw.get(0)).containsExactly(headers);
        assertThat(raw.get(1)).containsExactly(data.stream().map(String::valueOf).toArray(String[]::new));
    }

    @Test
    void writeTemplateHeaderOnlyNoDataRows() {
        // 下载模板 hideData=true: 读回只剩表头一行
        String[] headers = AssetColumnEnum.ledgerHeaders();
        byte[] x = AssetSheetUtils.writeLedger(headers, List.of(), Map.of(), true);
        List<List<String>> raw = AssetSheetUtils.read(x);
        assertThat(raw).hasSize(1);
        assertThat(raw.get(0)).containsExactly(headers);
    }

    @Test
    void dropdownsNeverLockInput() throws Exception {
        // 持有人列 (2026-11-02) 挂「在库/公共」两值下拉靠的是: 本仓下拉一律不锁输入 (POI 默认 showErrorBox=false,
        // 列表外值照收, 人名照手打)。此断言钉住该默认 —— POI 升级若翻转, 这里先红, 再决定是否显式关
        String[] headers = AssetColumnEnum.ledgerHeaders();
        Map<Integer, List<String>> opts = new LinkedHashMap<>();
        opts.put(1, List.of("总公司"));
        opts.put(15, List.of("在库", "公共"));
        byte[] x = AssetSheetUtils.writeLedger(headers, List.of(), opts, true);
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(x))) {
            List<? extends DataValidation> validations = wb.getSheet("资产台账").getDataValidations();
            assertThat(validations).hasSize(2);
            for (DataValidation v : validations) {
                assertThat(v.getShowErrorBox()).isFalse();
                assertThat(v.getValidationConstraint().getFormula1()).contains("选项");
            }
            assertThat(validations.stream().map(v -> v.getRegions().getCellRangeAddress(0).getFirstColumn()))
                    .containsExactlyInAnyOrder(1, 15);
        }
    }
}
