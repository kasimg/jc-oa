package com.jc.oa.asset.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.asset.AssetConstants;
import com.jc.oa.asset.entity.AssetItemEntity;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import com.jc.oa.asset.util.AssetImportBindUtils;
import com.jc.oa.asset.util.AssetCsvUtils;
import com.jc.oa.common.sheet.CsvUtils;

/**
 * CSV 声明式绑定层单测 (B 刀②): 无 DB 纯函数, 锁 {@link AssetImportBindUtils} 归一/回写两面行为
 * 与重写前同判 —— 字典译码、千分位、斜杠日期、值域报错首因、空格不改; AS6: 是否租赁空按购买收、
 * 「到期时间」一格按是否租赁路由 leaseTo/useTo (保修至列退役)。
 */
class AssetExcelTest {

    private static final String HEADER = "资产编号,资产名称,资产类别,使用部门,型号,序列号SN,购入日期,价格,"
            + "是否租赁,是否易耗品,到期时间,存放地,使用区域,使用项目,备注";

    private static List<List<String>> rowsOf(String dataRow) {
        return CsvUtils.parseCsv(HEADER + "\n" + dataRow);
    }

    private static Map<String, int[]> colsOf(List<List<String>> raw) {
        return AssetCsvUtils.findCols(raw);
    }

    /** 字典桩 (CT3 起 bind 译码由调用方注入): 本类锁绑面行为, 译码真源归 AssetDomainTest 走 V41 种子;
     *  S3 起译码=归一三认 → 行 id 文本 (桩值用 id 形状, 真源三认钉在 AssetDomainTest) */
    private static final Map<String, String> CAT_DICT = Map.of("BJBDN", "101", "笔记本电脑", "101");
    private static final Map<String, String> ORG_DICT = Map.of("ZGS", "202", "总公司", "202");

    private static String catOf(String raw) {
        return CAT_DICT.getOrDefault(raw, "");
    }

    private static String orgOf(String raw) {
        return ORG_DICT.getOrDefault(raw, "");
    }

    private static String bind(AssetExcelRow e, List<String> row, Map<String, int[]> cols) {
        return AssetImportBindUtils.bind(e, row, cols, Function.identity(),
                AssetExcelTest::catOf, () -> "笔记本电脑 / 台式机",
                AssetExcelTest::orgOf, () -> "总公司");
    }

    @Test
    void bindsFullRowDeclaratively() {
        List<List<String>> raw = rowsOf(
                "JC-01-2026-0001,笔记本A,笔记本电脑,总公司,X1,SN001,2026/3/5,\"1,234.50\","
                        + "租赁,否,2028/3/5,机房,IT部,项目A,备注x");
        Map<String, int[]> cols = colsOf(raw);
        AssetExcelRow e = new AssetExcelRow();
        String bad = bind(e, raw.get(1), cols);
        assertThat(bad).isEmpty();
        assertThat(e.getName()).isEqualTo("笔记本A");
        assertThat(e.getCat()).isEqualTo("101");
        assertThat(e.getOrg()).isEqualTo("202");
        assertThat(e.getBuyOn()).isEqualTo(LocalDate.of(2026, 3, 5));
        assertThat(e.getLease()).isTrue();
        assertThat(e.getConsumable()).isFalse();
        assertThat(e.getLeaseTo()).isEqualTo(LocalDate.of(2028, 3, 5));
        assertThat(e.getUseTo()).isNull();
        assertThat(e.getPrice()).isEqualByComparingTo("1234.50");
        assertThat(e.getProject()).isEqualTo("项目A");
        // patch 键序 = 实体声明序; USE_TO 不在 (租赁行到期落 leaseTo); AS6 保修至列退役;
        // ID 在首 (编号人工化 24a7cd93: 编号列必读, patch 带编号键)
        assertThat(AssetImportBindUtils.patchOf(e).keySet()).containsExactly(
                AssetConstants.ID, AssetConstants.NAME, AssetConstants.CAT, AssetConstants.ORG, AssetConstants.MODEL,
                AssetConstants.SN, AssetConstants.PLACE, AssetConstants.NOTE, AssetConstants.DEPT,
                AssetConstants.PROJECT, AssetConstants.BUY_ON, AssetConstants.LEASE,
                AssetConstants.CONSUMABLE, AssetConstants.IS_PUBLIC, AssetConstants.LEASE_TO,
                AssetConstants.PRICE);
        assertThat(AssetImportBindUtils.patchOf(e).get(AssetConstants.BUY_ON)).isEqualTo(LocalDate.of(2026, 3, 5));
    }

    @Test
    void leaseEmptyMeansBuyAndDueLandsUseTo() {
        // 是否租赁空着按购买收 (存量老资产同理解); 到期时间落 useTo 键
        List<List<String>> raw = rowsOf("A1,笔记本A,BJBDN,总公司,X1,SN1,2026/3/5,800,,,2029/1/2,机房,,,");
        AssetExcelRow e = new AssetExcelRow();
        assertThat(bind(e, raw.get(1), colsOf(raw))).isEmpty();
        assertThat(e.getLease()).isFalse();
        assertThat(e.getUseTo()).isEqualTo(LocalDate.of(2029, 1, 2));
        assertThat(e.getLeaseTo()).isNull();
    }

    @Test
    void chineseDatesAcceptedAndIncompleteRejected() {
        // 中文日期只认全格式 Y年M月D日 (前缀匹配, 「2026年10月3日 14:30」兼容); 缺日/夹空格不认 —— 宁报错不猜
        List<List<String>> ok = rowsOf("A1,笔记本A,BJBDN,总公司,X1,SN1,2026年10月3日,1,,,2027年10月3日,,");
        AssetExcelRow okRow = new AssetExcelRow();
        assertThat(bind(okRow, ok.get(1), colsOf(ok))).isEmpty();
        assertThat(okRow.getBuyOn()).isEqualTo(LocalDate.of(2026, 10, 3));
        assertThat(okRow.getUseTo()).isEqualTo(LocalDate.of(2027, 10, 3));
        List<List<String>> noDay = rowsOf("A1,笔记本A,BJBDN,总公司,X1,SN2,2026年10月3,,,,,,,,");
        AssetExcelRow noDayRow = new AssetExcelRow();
        assertThat(bind(noDayRow, noDay.get(1), colsOf(noDay)))
                .isEqualTo(String.format(AssetConstants.FMT_NOT_DATE,
                        AssetConstants.LABEL_BUY_ON, "2026年10月3"));
        List<List<String>> spaced = rowsOf("A1,笔记本A,BJBDN,总公司,X1,SN3,2026 年 10 月 3 日,,,,,,,,");
        AssetExcelRow spacedRow = new AssetExcelRow();
        assertThat(bind(spacedRow, spaced.get(1), colsOf(spaced)))
                .isEqualTo(String.format(AssetConstants.FMT_NOT_DATE,
                        AssetConstants.LABEL_BUY_ON, "2026 年 10 月 3 日"));
    }

    @Test
    void leaseUnknownValueRejected() {
        // 写了别的拦下 —— 它决定到期时间落哪个键, 猜错等于存进错的那一栏
        List<List<String>> raw = rowsOf("A1,笔记本A,BJBDN,总公司,X1,SN1,,,借的,,,");
        AssetExcelRow e = new AssetExcelRow();
        assertThat(bind(e, raw.get(1), colsOf(raw)))
                .isEqualTo(String.format(AssetConstants.FMT_LEASE_BAD, "借的"));
    }

    @Test
    void reportsFirstValueDomainErrorOnly() {
        List<List<String>> raw = rowsOf("A1,笔记本A,不存在的类别,不存在公司,X1,,-5,,,,,,,, ");
        AssetExcelRow e = new AssetExcelRow();
        String bad = bind(e, raw.get(1), colsOf(raw));
        assertThat(bad).isEqualTo(
                String.format(AssetConstants.FMT_CAT_UNKNOWN, "不存在的类别", "笔记本电脑 / 台式机"));
        assertThat(e.getCat()).isNull();
    }

    @Test
    void rejectsNegativeAndBadNumericFormats() {
        List<List<String>> raw = rowsOf("A1,笔记本A,BJBDN,总公司,X1,,,-5,,,,,,,, ");
        AssetExcelRow e = new AssetExcelRow();
        assertThat(bind(e, raw.get(1), colsOf(raw)))
                .isEqualTo(String.format(AssetConstants.FMT_NEGATIVE, AssetConstants.LABEL_PRICE));
        assertThat(e.getPrice()).isNull();
    }

    @Test
    void emptyCellsMeanNoChange() {
        List<List<String>> raw = rowsOf(" "); // 单空格行: 全列空 (CsvUtils.parseCsv 不落纯空行)
        AssetExcelRow e = new AssetExcelRow();
        String bad = bind(e, raw.get(1), colsOf(raw));
        assertThat(bad).isEmpty();
        // lease/consumable/isPublic 三布尔恒出 (空按购买/否收); 其余空 = 不进 patch
        Map<String, Object> patch = AssetImportBindUtils.patchOf(e);
        assertThat(patch).containsOnlyKeys(AssetConstants.LEASE, AssetConstants.CONSUMABLE,
                AssetConstants.IS_PUBLIC);
        assertThat(patch.get(AssetConstants.LEASE)).isEqualTo(Boolean.FALSE);
        assertThat(patch.get(AssetConstants.CONSUMABLE)).isEqualTo(Boolean.FALSE);
        assertThat(patch.get(AssetConstants.IS_PUBLIC)).isEqualTo(Boolean.FALSE);
    }

    /** 带「是否公共」列的 16 列头 (V330): 主 HEADER 不带该列 (缺列 = 空 = 否), 本测试专用 */
    private static final String HEADER_PUBLIC = "资产编号,资产名称,资产类别,使用部门,型号,序列号SN,购入日期,价格,"
            + "是否租赁,是否易耗品,是否公共,到期时间,存放地,使用区域,使用项目,备注";

    private static List<List<String>> rowsWithPublic(String dataRow) {
        return CsvUtils.parseCsv(HEADER_PUBLIC + "\n" + dataRow);
    }

    @Test
    void publicFlagThreeWaysYesAliasEmptyAndOutOfRange() {
        // V330 三支路: 「是」/「公共」→TRUE; 「否」与空→FALSE; 值域外整行拦指名报错
        List<List<String>> raw = rowsWithPublic("A1,空调A,BJBDN,总公司,X1,SN1,,,,,是,,,,");
        AssetExcelRow yes = new AssetExcelRow();
        assertThat(bind(yes, raw.get(1), colsOf(raw))).isEmpty();
        assertThat(yes.getIsPublic()).isTrue();
        List<List<String>> alias = rowsWithPublic("A1,空调B,BJBDN,总公司,X1,SN2,,,,,公共,,,,");
        AssetExcelRow aliasRow = new AssetExcelRow();
        assertThat(bind(aliasRow, alias.get(1), colsOf(alias))).isEmpty();
        assertThat(aliasRow.getIsPublic()).isTrue();
        List<List<String>> empty = rowsWithPublic("A1,桌子,BJBDN,总公司,X1,SN3,,,,,,,,,");
        AssetExcelRow emptyRow = new AssetExcelRow();
        assertThat(bind(emptyRow, empty.get(1), colsOf(empty))).isEmpty();
        assertThat(emptyRow.getIsPublic()).isFalse();
        List<List<String>> bad = rowsWithPublic("A1,胡写档,BJBDN,总公司,X1,SN4,,,,,大概,,,,");
        AssetExcelRow badRow = new AssetExcelRow();
        assertThat(bind(badRow, bad.get(1), colsOf(bad)))
                .isEqualTo(String.format(AssetConstants.FMT_PUBLIC_BAD, "大概"));
    }

    @Test
    void consumableThreeWaysYesEmptyAndOutOfRange() {
        // AB4 三支路: 「是」→TRUE; 「否」与空 →FALSE (存量按否同一口径); 值域外整行拦指名报错
        List<List<String>> raw = rowsOf("A1,耗材A,BJBDN,总公司,X1,SN1,,,,是,,,,,");
        AssetExcelRow yes = new AssetExcelRow();
        assertThat(bind(yes, raw.get(1), colsOf(raw))).isEmpty();
        assertThat(yes.getConsumable()).isTrue();
        List<List<String>> empty = rowsOf("A1,耗材B,BJBDN,总公司,X1,SN2,,,,,,, ,");
        AssetExcelRow blank = new AssetExcelRow();
        assertThat(bind(blank, empty.get(1), colsOf(raw))).isEmpty();
        assertThat(blank.getConsumable()).isFalse();
        List<List<String>> no = rowsOf("A1,耗材C,BJBDN,总公司,X1,SN3,,,,否,,,,,");
        AssetExcelRow noRow = new AssetExcelRow();
        assertThat(bind(noRow, no.get(1), colsOf(raw))).isEmpty();
        assertThat(noRow.getConsumable()).isFalse();
        List<List<String>> bad = rowsOf("A1,耗材D,BJBDN,总公司,X1,SN4,,,,大概,,,,,");
        AssetExcelRow badRow = new AssetExcelRow();
        assertThat(bind(badRow, bad.get(1), colsOf(raw)))
                .isEqualTo(String.format(AssetConstants.FMT_CONSUMABLE_BAD, "大概"));
        assertThat(badRow.getConsumable()).isNull();
    }

    @Test
    void publicHolderSentinelNormalizedAndStillNeedsFirstOn() {
        // 2026-11-02 公共持有人: 「公 共」去空白归一为常量 (与人名同路补记领用, 起提日期照旧必填);
        // 「在库」按空收; 变体词 (共用) 不猜 —— 原样当人名落 holder
        String header = HEADER + ",当前持有人,起提日期";
        List<List<String>> raw = CsvUtils.parseCsv(header + "\nA1,空调,BJBDN,总公司,X1,SN1,,,,,,,,,,公 共,2026-01-01");
        AssetExcelRow e = new AssetExcelRow();
        assertThat(bind(e, raw.get(1), colsOf(raw))).isEmpty();
        assertThat(e.getHolder()).isEqualTo(AssetConstants.HOLDER_PUBLIC);
        assertThat(e.getFirstOn()).isEqualTo(LocalDate.of(2026, 1, 1));
        List<List<String>> noDate = CsvUtils.parseCsv(header + "\nA1,空调,BJBDN,总公司,X1,SN1,,,,,,,,,,公共,");
        assertThat(bind(new AssetExcelRow(), noDate.get(1), colsOf(noDate)))
                .isEqualTo(AssetConstants.ERR_FIRST_ON_REQUIRED);
        List<List<String>> inStock = CsvUtils.parseCsv(header + "\nA1,空调,BJBDN,总公司,X1,SN1,,,,,,,,,,在库,");
        AssetExcelRow s = new AssetExcelRow();
        assertThat(bind(s, inStock.get(1), colsOf(inStock))).isEmpty();
        assertThat(s.getHolder()).isNull();
        List<List<String>> variant = CsvUtils.parseCsv(header + "\nA1,空调,BJBDN,总公司,X1,SN1,,,,,,,,,,共用,2026-01-01");
        AssetExcelRow v = new AssetExcelRow();
        assertThat(bind(v, variant.get(1), colsOf(variant))).isEmpty();
        assertThat(v.getHolder()).isEqualTo("共用");
    }

    @Test
    void applyWritesOnlyPatchKeys() {
        AssetItemEntity row = new AssetItemEntity();
        row.setPrice(new BigDecimal("5.00"));
        // 回写: patch 之外字段不动 (空 = 不改); lease 布尔原形回写
        AssetExcelRow e = new AssetExcelRow();
        e.setName("x");
        e.setLease(true);
        AssetImportBindUtils.apply(row, AssetImportBindUtils.patchOf(e));
        assertThat(row.getName()).isEqualTo("x");
        assertThat(row.getPrice()).isEqualByComparingTo("5.00");
        assertThat(row.getLease()).isTrue();
    }
}
