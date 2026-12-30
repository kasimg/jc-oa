package com.jc.oa;

import com.jc.oa.asset.AssetConstants;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 资产导入写链集成测试 (契约 asset.md §2 import 行) —— CSV 批量导入三口径:
 * 只建不覆盖 (命中跳行不中止整份)、编号人工化编号闸 (缺号/库内重含软删占号/批内重 → issues
 * 跳行其余照导)、判重只用编号 (2026-10-22 编码化, 同 SN/同款异编号照建)、易耗品三支路、
 * 持有人+起提日期可导 (同事务补记领用, 缺日期硬拦)。
 * save/remove/flow/warn 腿在 {@link AssetWriteChainTest}。
 */
public class AssetImportChainTest extends AssetTestSupport {

    private static final String SAVE = "/api/asset/save";
    private static final String IMPORT = "/api/asset/import";

    @Test
    void consumableSaveRoundTripAndImportThreeWays() {
        loadV35();
        // AB4 save 往返: consumable=true 落库出键; 不带键 (null) 归一 FALSE (存量按否同一口径)
        String json = postJson(SAVE, """
                {"id":"","code":"IC-SAVE-1","name":"易耗品测试墨盒","org":"总经办","cat":"BJBDN","sn":"SN-CON-1",
                 "buyOn":"2026-10-17","price":80,"lease":false,"consumable":true,
                 "place":"","dept":"","project":"","note":""}""");
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        Map<String, Object> row = firstItem(read(json, "$.data", Map.class));
        assertThat(row).containsEntry("consumable", true);
        String plain = postJson(SAVE, """
                {"id":"","code":"IC-SAVE-2","name":"普通资产档","org":"总经办","cat":"TSJ","buyOn":"2026-10-17","price":1}""");
        assertThat(read(plain, "$.code", String.class)).isEqualTo("OK");
        Map<String, Object> plainRow = firstItem(read(plain, "$.data", Map.class));
        assertThat(plainRow).containsEntry("consumable", false);
        assertThat(jdbc.queryForObject(
                "select consumable from asset_item where code = ?", Boolean.class, row.get("id"))).isTrue();
        assertThat(jdbc.queryForObject(
                "select consumable from asset_item where code = ?", Boolean.class, plainRow.get("id"))).isFalse();
        // 导入三支路: 「是」→TRUE / 空→FALSE / 值域外整行拦 (指名报错进 issues, 其余行照常)
        String csv = """
                资产编号,使用部门,名称,类别,型号,序列号SN,购入日期,价格,是否租赁,是否易耗品,到期时间,存放地,使用区域,使用项目,备注
                IC-IMP-1,总经办,导入易耗品,笔记本电脑,M1,SN-IC1,,,,是,,,,
                IC-IMP-2,总经办,导入普通件,台式机,M2,SN-IC2,,,,,,,,
                IC-IMP-3,总经办,值域外档,显示器,M3,SN-IC3,,,,胡写,,,,
                """;
        String imported = postCsv(csv);
        assertThat(read(imported, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(imported, "$.data.created", Integer.class)).isEqualTo(2);
        assertThat(read(imported, "$.data.skipped", Integer.class)).isEqualTo(1);
        assertThat(read(imported, "$.data.issues[0].why", String.class))
                .isEqualTo(String.format(AssetConstants.FMT_CONSUMABLE_BAD, "胡写"));
        assertThat(jdbc.queryForObject(
                "select consumable from asset_item where sn = 'SN-IC1'", Boolean.class)).isTrue();
        assertThat(jdbc.queryForObject(
                "select consumable from asset_item where sn = 'SN-IC2'", Boolean.class)).isFalse();
        assertThat(jdbc.queryForObject(
                "select count(*) from asset_item where sn = 'SN-IC3'", Long.class)).isZero();
    }

    @Test
    void importCreatesByCodeOnlyAndNeverOverwrites() {
        loadV35();
        // AS6 只建不覆盖: 编号人工化后编号原样落库; 判重只用编号 (2026-10-22 编码化,
        // SN/组合判重退役) —— 同 SN / 同款异编号照建; 坏行整行不导 (含持有人缺起提日期硬拦)
        String csv = """
                资产编号,使用部门,名称,类别,型号,序列号SN,购入日期,价格,是否租赁,是否易耗品,到期时间,存放地,使用区域,使用项目,备注,当前持有人,起提日期,状态
                IMP-01,总经办,导入新建档,笔记本电脑,M1,SN-9,2026/3/5,"1,234.5",租赁,否,2027/3-5,3楼,,,导入备注,张三,2026-02-20,在用
                IMP-02,总经办,同SN第二台,台式机,M2,SN-9,,,,,,,,,,
                IMP-03,总经办,坏类别档,飞行器,,,,,,,,,,
                IMP-04,总经办,荣耀笔记本电脑,显示器,35435435435,,2026-09-22,5888,,,,,,,
                IMP-05,总经办,,,,,,,,,,,
                IMP-06,总经办,持有人缺日期档,台式机,M6,SN-6,,,,,,,,,,王二,,
                """;
        String json = postCsv(csv);
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(json, "$.data.created", Integer.class)).isEqualTo(3);
        assertThat(read(json, "$.data.skipped", Integer.class)).isEqualTo(3);
        assertThat(read(json, "$.data.issues", List.class)).hasSize(3);
        assertHolderGate(json);
        // 编号闸外全落库: 同 SN 异编号 (IMP-02) 与同款异编号 (IMP-04, 撞种子组合) 都建档;
        // 坏行整行不导 (坏类别 / 缺名称 / 持有人缺起提日期)
        assertThat(jdbc.queryForObject("select count(*) from asset_item where name in "
                + "('坏类别档', '持有人缺日期档', '导入新建档')", Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject(
                "select count(*) from asset_item where name = '同SN第二台'", Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject(
                "select count(*) from asset_item where name = '荣耀笔记本电脑'", Long.class)).isEqualTo(2L);
        // 新建行: 编号人工化后表里的编号作数 —— IMP-01 逐键对拍 (同批多行, 不再依赖首行序)
        Map<String, Object> created = rowById("assetItems", "IMP-01");
        assertThat(created).containsEntry("name", "导入新建档").containsEntry("price", 1234.5)
                .containsEntry("buyOn", "2026-03-05").containsEntry("by", SMOKE_NAME);
        // 是否租赁空按购买收; 到期时间按是否租赁落键 (租赁行落 leaseTo, useTo 空)
        assertThat(created).containsEntry("lease", true).containsEntry("leaseTo", "2027-03-05")
                .containsEntry("useTo", "");
        // 不覆盖: 种子行原值一字不动 (旧口径「按编号更新」路径已删)
        assertThat(rowById("assetItems", "ZC-2026-001")).containsEntry("name", "联想ThinkPad X1 笔记本");
        // 模板本身找不到「名称」列 → 整单 AST-0012
        assertThat(read(postJson(IMPORT, "{\"csv\":\"编号,公司\\n1,总公司\"}"),
                "$.code", String.class)).isEqualTo("AST-0012");
    }

    /** 持有人两支路钉死: IMP-01 有起提日期 → 同事务补记一条领用 (who = 文件原文 / at = 起提日 /
     *  note = 导入补记, 持有人⇒非闲置唯一落点); IMP-06 缺日期 → 硬拦进 issues 指名报错 */
    private void assertHolderGate(String json) {
        List<Map> logs = read(json, "$.data.assetLogs", List.class);
        assertThat(logs).anyMatch(l -> "IMP-01".equals(l.get("assetId")) && "领用".equals(l.get("kind"))
                && "张三".equals(l.get("who")) && "2026-02-20".equals(l.get("at"))
                && AssetConstants.IMPORT_LOG_NOTE.equals(l.get("note")));
        assertThat(jdbc.queryForObject(
                "select count(*) from asset_log where asset_code = 'IMP-01'", Long.class)).isEqualTo(1L);
        assertThat(read(json, "$.data.issues[2].why", String.class))
                .isEqualTo(AssetConstants.ERR_FIRST_ON_REQUIRED);
    }

    @Test
    void importCodeGateSkipsRowsAndRestsImport() {
        loadV35();
        // 编号人工化: 编号列必读必判重 —— 缺号 / 批内重 / 库内重 / 软删占号都进 issues 跳行, 其余照导
        String csv = """
                资产编号,使用部门,名称,类别,型号,序列号SN,购入日期,价格,是否租赁,是否易耗品,到期时间,存放地,使用区域,使用项目,备注
                IMP-90,总经办,编号闸对照档,台式机,M0,SN-OK,,,,,,,,
                ,总经办,缺号档,台式机,M9,SN-NOCODE,,,,,,,,
                IMP-90,总经办,批内重号档,台式机,M8,SN-DUPCODE,,,,,,,,
                ZC-2026-001,总经办,库内重号档,台式机,M7,SN-LIVECODE,,,,,,,,
                ZC-2026-002,总经办,软删占号档,台式机,M6,SN-DELCODE,,,,,,,,
                """;
        // 软删占号: 先软删 ZC-2026-002 (种子档直改 deleted), 台账读面查不到但 uk 照样占号
        jdbc.update("update asset_item set deleted = true where code = 'ZC-2026-002'");
        String json = postCsv(csv);
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(json, "$.data.created", Integer.class)).isEqualTo(1);
        assertThat(read(json, "$.data.issues", List.class)).hasSize(4);
        assertThat(read(json, "$.data.issues[0].why", String.class))
                .isEqualTo(AssetConstants.ERR_NEW_CODE_REQUIRED);
        assertThat(read(json, "$.data.issues[1].why", String.class))
                .isEqualTo(String.format(AssetConstants.FMT_CODE_TAKEN, "IMP-90"));
        assertThat(read(json, "$.data.issues[2].why", String.class))
                .isEqualTo(String.format(AssetConstants.FMT_CODE_TAKEN, "ZC-2026-001"));
        assertThat(read(json, "$.data.issues[3].why", String.class))
                .isEqualTo(String.format(AssetConstants.FMT_CODE_TAKEN, "ZC-2026-002"));
        // 编号命中的行整行不落库 (对照行照常进); 种子行原值不动 (不覆盖)
        assertThat(jdbc.queryForObject(
                "select count(*) from asset_item where sn in "
                        + "('SN-NOCODE','SN-DUPCODE','SN-LIVECODE','SN-DELCODE')", Long.class)).isZero();
        assertThat(jdbc.queryForObject(
                "select count(*) from asset_item where sn = 'SN-OK'", Long.class)).isEqualTo(1L);
        assertThat(rowById("assetItems", "ZC-2026-002")).as("软删档不出读键").isNull();
    }

    /** CSV 文本 → 导入端点 (JSON 串转义; 引号与换行手工转) */
    private String postCsv(String csv) {
        return postJson(IMPORT, "{\"csv\":\"" + csv.replace("\"", "\\\"")
                .replace("\n", "\\n") + "\"}");
    }

    private Map<String, Object> firstItem(Map<String, Object> key) {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) key.get("assetItems");
        return items.get(0);
    }
}
