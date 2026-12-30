package com.jc.oa;

import com.jc.oa.asset.dto.AssetItemsReadResult;
import com.jc.oa.asset.dto.AssetLogsReadResult;
import com.jc.oa.asset.dto.AssetRepairsReadResult;
import com.jc.oa.asset.dto.AssetWarnReadResult;
import com.jc.oa.asset.service.AssetQueryService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 资产读契约测试 (上线线 L20, 契约 asset.md §1) —— bootstrap 两键逐键:
 * assetItems 照前端 AssetItem 形状 (id=编号本体 / org 恒出键 / price 出 number /
 * at 出建档时刻 / by 出建档人; 状态/持有人两键不发 —— 前端从 assetLogs 现算, 原站抓包同);
 * assetLogs 照前端 AssetLog 形状 (id=AL+主键 / kind 中文 / at 出日期段); 两键均 id ASC;
 * seed 重放 5/6 (V35 批3·2 种子)。编号人工化: 发号判据已删 (AS3 链退役),
 * cat 归一三认 / org 部门双认 (V325) 照钉。
 * 数据用 jdbc 直插造确定性档 (9600+ 段 id / 显式 code)。
 */
public class AssetDomainTest extends AssetTestSupport {


    @Autowired
    AssetQueryService queryService;

    @Test
    void readShellsDeclareFourKeys() {
        // 键名照原站 WRITABLE_ADMIN (抓包 assets-bootstrap.json); L20 两键 + AS6 assetWarn 第三键
        // + AB2 assetRepairs 第四键 (维修记录只读面), 独立域不并进 fin 九键
        // (B9b: 键集声明读壳注解, 原 contributor.tables().keySet() 随聚合退役)
        assertThat(PolicyKeyReader.keys(AssetItemsReadResult.class, AssetLogsReadResult.class,
                AssetWarnReadResult.class, AssetRepairsReadResult.class))
                .containsExactly("assetItems", "assetLogs", "assetWarn", "assetRepairs");
        assertThat(rows("assetWarn")).as("预警配置空表 = 空数组 (空 = 不预警)").isEqualTo(List.of());
        assertThat(rows("assetRepairs")).as("维修记录空表 = 空数组 (AB2 只读面)").isEqualTo(List.of());
    }

    @Test
    @SuppressWarnings("unchecked")
    void seedRowsKeepFrontendShapeAndSortNewestFirst() {
        loadV35();

        List<Map<String, Object>> items = (List<Map<String, Object>>) rows("assetItems");
        // 批次6.5 裁决: 业务单据表统一创建时间倒序 (种子同刻 → id 倒序稳定)
        assertThat(items).extracting(r -> r.get("id")).containsExactly(
                "01-01-2026-00001", "01-04-2026-00001", "AS0001", "ZC-2026-002", "ZC-2026-001");
        // ZC-2026-001 行逐键 (照前端 ASSET_ITEMS 行 / 抓包同形): cat 编码混形态原样; AS2 折旧四键 / AS5 审核三键已下线不出键
        Map<String, Object> first = items.stream().filter(r -> "ZC-2026-001".equals(r.get("id"))).findFirst()
                .orElseThrow();
        assertThat(first).containsEntry("name", "联想ThinkPad X1 笔记本")
                .containsEntry("org", "").containsEntry("cat", "01")
                .containsEntry("sn", "ThinkPad X1 Carbon").containsEntry("model", "")
                .containsEntry("dept", "").containsEntry("project", "").containsEntry("place", "PF-3XK7T2")
                .containsEntry("buyOn", "2026-08-15").containsEntry("price", 1000)
                .containsEntry("note", "").containsEntry("at", "2026-09-16 21:40:23")
                .containsEntry("by", "孙黎");
        // AS6: lease 原值出键 (种子存量无 lease = null, 前端按「购买」理解), leaseTo/useTo 恒出键 (缺→'')
        assertThat(first).containsEntry("lease", null)
                .containsEntry("leaseTo", "").containsEntry("useTo", "");
        assertThat(first).doesNotContainKeys("status", "holder", "_v",
                "depreciate", "useMonths", "residualRate", "depFrom",
                "audited", "auditAt", "auditBy", "warrantyTo");

        List<Map<String, Object>> logs = (List<Map<String, Object>>) rows("assetLogs");
        assertThat(logs).hasSize(6);
        // id = AL+主键 (V35 种子无显式 id, 序列复位语义下不恒 AL1 —— 只钉形态不钉具体值);
        // 创建时间倒序后最早一条 (ZC-2026-001 领用) 在末位
        Map<String, Object> earliest = logs.get(logs.size() - 1);
        assertThat(earliest.get("id")).asString().matches("AL\\d+");
        assertThat(earliest).containsEntry("assetId", "ZC-2026-001")
                .containsEntry("kind", "领用").containsEntry("who", "陈珊")
                .containsEntry("at", "2026-09-16").containsEntry("note", "").containsEntry("by", "孙黎");
        // AS0001 组 4 条倒序 (修复→送修→归还→领用); kind 中文出键
        assertThat(logs.stream().filter(l -> "AS0001".equals(l.get("assetId"))).map(l -> l.get("kind")))
                .containsExactly("修复", "送修", "归还", "领用");
    }

    @Test
    void catDictLookupThreeWayAndOrgDeptLookupTwoWay() {
        // cat S3 归一三认 (定案 §一9): 行 id (主) / dict_code 当前值 / 中文名 都认, 一律归一为行 id;
        // 数字旧码 dict_value 退役不认 (D4/F8; V56/V58 已刷 dict_code)
        String catId = dictRowId("assetCat", "BJBDN");
        assertThat(queryService.catIdOf(catId)).isEqualTo(catId); // 行 id 主认
        assertThat(queryService.catIdOf("BJBDN")).isEqualTo(catId); // dict_code 兼容认 (落库存 id)
        assertThat(queryService.catIdOf("笔记本电脑")).isEqualTo(catId); // 中文名兼容认
        assertThat(queryService.catIdOf("01")).isEmpty();
        assertThat(queryService.catIdOf("飞行器")).isEmpty();
        assertThat(queryService.catIdOf("999999")).isEmpty(); // 数字串但不在行 id 值域内
        // org V325 改认组织树: 部门 id 文本 (主)/精确中文名双认; 字典 assetOrg 旧码退役不认
        String orgId = deptId("SEED-GM");
        assertThat(queryService.orgIdOf(orgId)).isEqualTo(orgId);
        assertThat(queryService.orgIdOf("总经办")).isEqualTo(orgId);
        assertThat(queryService.orgIdOf("ZGS")).isEmpty(); // 字典英文标识退役
        assertThat(queryService.orgIdOf("总公司")).isEmpty(); // 字典旧 label 退役 (回填特例只在迁移)
        assertThat(queryService.orgIdOf("01")).isEmpty(); // 数字旧码退役
        assertThat(queryService.orgIdOf("分公司")).isEmpty();
        // 校验句可选段: cat 照字典行动态拼; org 照组织树全量未删部门动态拼 (sort,id 序)
        assertThat(queryService.catNames()).isEqualTo("笔记本电脑 / 台式机 / 显示器 / 标注工位设备"
                + " / 服务器 / 存储 / 手机 / 平板 / 办公家具 / 门禁 / 工牌 / 其他");
        assertThat(queryService.orgNames()).isEqualTo(deptNames());
    }

    @Test
    void unhitLegacyCatReadsFineAndEditSaveNormalizesToRowId() {
        // V62 未命中存量留原值不洗 (T0①: cat 中文名×2 / org 空串×3) —— 读原样出键不炸
        jdbc.update("""
                insert into asset_item (code, name, cat, buy_on, price, record_by, created_at)
                values ('LEGACY-CAT-01', '中文名类别存量档', '标注工位设备', DATE '2026-01-01', 100, '管理员', now())
                """);
        assertThat(rowById("assetItems", "LEGACY-CAT-01")).containsEntry("cat", "标注工位设备");
        // 编辑保存走归一: cat 中文名三认 → 行 id 落库; org 部门名双认 → 部门 id 落库 (V325)
        String catId = dictRowId("assetCat", "BZGWSB");
        String orgId = deptId("SEED-GM");
        String json = postJson("/api/asset/save", """
                {"id":"LEGACY-CAT-01","name":"中文名类别存量档","org":"总经办","cat":"标注工位设备",
                 "buyOn":"2026-01-01","price":100}""");
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        assertThat(jdbc.queryForMap("select org, cat from asset_item where code = 'LEGACY-CAT-01'"))
                .containsEntry("org", orgId).containsEntry("cat", catId);
    }

    @Test
    void vAssetItemViewInlinesLabelsAndColumnCommentsExist() {
        // 定案 §一7 可读性腿 (V62, V325 org 段换组织树): 视图内联 label/code + 三列注释 ——
        // 应用不消费, 存在性钉防误删; org_code 列随字典 assetOrg 退役
        String catId = dictRowId("assetCat", "BZGWSB");
        jdbc.update("""
                insert into asset_item (code, name, cat, org, buy_on, price, record_by, created_at)
                values ('VVIEW-01', '视图内联档', ?, ?, DATE '2026-01-01', 1, '管理员', now())
                """, catId, deptId("SEED-ZJK"));
        assertThat(jdbc.queryForMap(
                "select org_label, cat_label, cat_code from v_asset_item where code = 'VVIEW-01'"))
                .containsEntry("cat_label", "标注工位设备").containsEntry("cat_code", "BZGWSB")
                .containsEntry("org_label", "镇江保密区");
        jdbc.update("""
                insert into asset_item (code, name, cat, buy_on, price, record_by, created_at)
                values ('VVIEW-02', '视图无归属档', ?, DATE '2026-01-01', 1, '管理员', now())
                """, catId);
        assertThat(jdbc.queryForMap(
                "select org_label from v_asset_item where code = 'VVIEW-02'"))
                .containsEntry("org_label", null);
        assertThat(jdbc.queryForObject(
                "select count(*) from information_schema.views where table_name = 'v_asset_item'", Long.class))
                .isEqualTo(1L);
        assertThat(jdbc.queryForObject("""
                select count(*) from pg_attribute a
                where a.attrelid in ('asset_item'::regclass, 'asset_warn_cfg'::regclass)
                  and a.attname in ('org', 'cat', 'asset_cat')
                  and col_description(a.attrelid, a.attnum) is not null
                """, Long.class)).isEqualTo(3L);
    }

    @Test
    void seedReplayIsIdempotent() {
        loadV35();
        loadV35(); // 幂等: IF NOT EXISTS + ON CONFLICT + NOT EXISTS, 重放不翻倍 (契约 §4)
        assertThat(rows("assetItems")).hasSize(5);
        assertThat(rows("assetLogs")).hasSize(6);
    }
}
