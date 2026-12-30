package com.jc.oa;

import com.jc.oa.project.entity.PrjProjectEntity;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.project.entity.PrjPricingEntity;
import com.jc.oa.project.mapper.PrjPricingMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import java.util.HashMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 项目域写契约测试 · 供应商计价面 (D-proj 契约 §2): party-add (起始区间 + 双留痕) /
 * pricing-save (flat 抹平区间, done 保留) / range-save (重叠拒绝 PRJ-0011, 首尾相接合法) /
 * range-del (删空 ap=null) / PRJ-0014 供应商条目重复。区间口径照 AGENTS.md pricing-ranges 定稿。
 */
public class ProjectPricingWriteTest extends ProjectTestSupport {

    @Autowired
    PrjPricingMapper pricingMapper;

    // ---------------------------------------------------------------- party-add

    @Test
    void partyAddBuildsStartRangesAndDoubleTrail() {
        String code = insertProject("PR-ADD-1", "新增供应商冒烟项目", 1, null);
        insertSupplier(1, "数点科技有限公司");
        long pid = pidOf(code);
        insertSelfItem(pid, "语音转写", "条", "标注");
        insertSelfItem(pid, "文本情感", "张", "");
        String json = post("/api/project/party-add", Map.of("id", code, "sup", "S-0001",
                "items", List.of(
                        Map.of("type", "语音转写", "unit", "条", "stage", "标注", "ap", 10),
                        nullApItem("文本情感", "张"))));
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        // ap 非 null → 起始区间 [今天, 2099-12-31]; ap null → 无区间 (价未定不写 0)
        Map<?, ?> item0 = partyItem(json, 0, 0);
        assertThat(item0.get("ap")).isEqualTo("10");
        assertThat((List<?>) item0.get("ranges")).hasSize(1);
        Map<?, ?> startRange = (Map<?, ?>) ((List<?>) item0.get("ranges")).get(0);
        assertThat(startRange.get("ap")).isEqualTo("10");
        assertThat(startRange.get("ar")).isNull();
        assertThat(startRange.get("note")).isEqualTo("新增供应商时建立的起始区间");
        assertThat(startRange.get("to")).isEqualTo("2099-12-31");
        Map<?, ?> item1 = partyItem(json, 0, 1);
        assertThat(item1.get("ap")).isNull();
        assertThat((List<?>) item1.get("ranges")).isEmpty();
        // 双留痕: logs「新增供应商」(名字反查档案) + pricingLogs「新增供应商价格条目」(target=名字)
        assertThat(read(json, "$.data.logs", List.class)).hasSize(2);
        assertThat(read(json, "$.data.logs[0].act", String.class)).isEqualTo("新增供应商");
        assertThat(read(json, "$.data.logs[0].detail", String.class))
                .isEqualTo("数点科技有限公司：语音转写 · 条 · 标注 @10");
        assertThat(read(json, "$.data.pricingLogs", List.class)).hasSize(2);
        assertThat(read(json, "$.data.pricingLogs[0].act", String.class)).isEqualTo("新增供应商价格条目");
        assertThat(read(json, "$.data.pricingLogs[0].target", String.class)).isEqualTo("数点科技有限公司");
    }

    @Test
    void partyAddDuplicateSupplierOrComboRejectedAsPrj0005() {
        String code = insertProject("PR-DUP-1", "重复供应商冒烟项目", 1, null);
        insertSupplier(1, "数点科技有限公司");
        insertSupplier(2, "组合重复闸供应商");
        insertSelfItem(pidOf(code), "语音转写", "条", "标注");
        Map<String, Object> req = Map.of("id", code, "sup", "S-0001", "items",
                List.of(Map.of("type", "语音转写", "unit", "条", "stage", "标注", "ap", 5)));
        assertThat(read(post("/api/project/party-add", req), "$.code", String.class)).isEqualTo("OK");
        // 同供应商再入本项目 → PRJ-0014
        assertThat(read(post("/api/project/party-add", req), "$.code", String.class)).isEqualTo("PRJ-0014");
        // 单次请求内组合重复 → PRJ-0015
        Map<String, Object> dup = Map.of("id", code, "sup", "S-0002", "items",
                List.of(Map.of("type", "语音转写", "unit", "条", "stage", "标注", "ap", 1),
                        Map.of("type", "语音转写", "unit", "条", "stage", "标注", "ap", 2)));
        assertThat(read(post("/api/project/party-add", dup), "$.code", String.class)).isEqualTo("PRJ-0015");
    }

    // ---------------------------------------------------------------- pricing-save

    @Test
    void pricingSaveFlattensRangesButKeepsDone() {
        String code = insertProject("PR-FLAT-1", "改价抹平冒烟项目", 1, null);
        insertSupplier(1, "数点科技有限公司");
        long pid = pidOf(code);
        insertSelfItem(pid, "内容审核", "条", "标注");
        insertPartyItem(pid, 1, "内容审核", "条", "标注", "0.8", "100",
                "[{\"ap\":0.8,\"ar\":null,\"from\":\"2026-01-01\",\"to\":\"2026-08-31\",\"note\":\"启动价\"}]");
        String json = post("/api/project/pricing-save", Map.of("id", code, "sup", "S-0001",
                "reason", "供应商调价",
                "items", List.of(Map.of("type", "内容审核", "unit", "条", "stage", "标注", "ap", 0.9))));
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        // flat 改价抹平区间历史 (ranges=[]), done/baseDone 保留
        Map<?, ?> item = partyItem(json, 0, 0);
        assertThat(item.get("ap")).isEqualTo("0.9");
        assertThat((List<?>) item.get("ranges")).isEmpty();
        assertThat(item.get("done")).isEqualTo(100);
        assertThat(item.get("baseDone")).isEqualTo(100);
        assertThat(read(json, "$.data.logs[0].act", String.class)).isEqualTo("维护计价明细");
        assertThat(read(json, "$.data.logs[0].detail", String.class)).isEqualTo("数点科技有限公司：1 条价格条目");
        // 库里旧行已逻辑删、新行替换 (整单重写; 自身行不参与重写不计入)
        assertThat(pricingMapper.selectCount(Wrappers.<PrjPricingEntity>lambdaQuery()
                .eq(PrjPricingEntity::getProjectId, pid)
                .eq(PrjPricingEntity::getSupplierId, 1L))).isEqualTo(1);
    }

    @Test
    void pricingSavePreservesRangesWhenFlaggedWhileMountingSiblingItem() {
        String code = insertProject("PR-KEEP-1", "保留区间挂载冒烟项目", 1, null);
        insertSupplier(1, "数点科技有限公司");
        long pid = pidOf(code);
        insertSelfItem(pid, "内容审核", "条", "标注");
        insertSelfItem(pid, "语音转写", "条", "质检");
        insertPartyItem(pid, 1, "内容审核", "条", "标注", "0.8", "50",
                "[{\"ap\":0.8,\"ar\":null,\"from\":\"2026-01-01\",\"to\":\"2026-06-30\",\"note\":\"区间一\"},"
                        + "{\"ap\":0.9,\"ar\":null,\"from\":\"2026-07-01\",\"to\":\"2026-12-31\",\"note\":\"区间二\"}]");
        String json = post("/api/project/pricing-save", Map.of("id", code, "sup", "S-0001",
                "items", List.of(
                        Map.of("type", "内容审核", "unit", "条", "stage", "标注", "ap", 0.8, "preserveRanges", true),
                        Map.of("type", "语音转写", "unit", "条", "stage", "质检", "ap", 1.5))));
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        Map<?, ?> kept = partyItem(json, 0, 0);
        assertThat((List<?>) kept.get("ranges")).hasSize(2);
        assertThat(kept.get("done")).isEqualTo(50);
        Map<?, ?> added = partyItem(json, 0, 1);
        assertThat(added.get("type")).isEqualTo("语音转写");
        assertThat(added.get("ap")).isEqualTo("1.5");
    }

    // ---------------------------------------------------------------- range-save / range-del

    @Test
    void rangeSaveValidatesOverlapAdjacencyAndEdit() {
        String code = insertProject("PR-RANGE-1", "区间冒烟项目", 1, null);
        insertPartyItem(pidOf(code), 1, "内容审核", "条", "标注", "0.8", "0",
                "[{\"ap\":0.8,\"ar\":null,\"from\":\"2026-01-01\",\"to\":\"2026-06-30\",\"note\":\"启动价\"}]");
        Map<String, Object> combo = Map.of("type", "内容审核", "unit", "条", "stage", "标注");
        // 首尾相接合法 (07-01 紧跟 06-30); 区间留痕只进 pricingLogs (§5-B 分流)
        String adjacent = rangeSave(code, combo, "0.9", "2026-07-01", "2026-12-31", null);
        assertThat(read(adjacent, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(adjacent, "$.data.pricingLogs[0].act", String.class)).isEqualTo("新增价格区间");
        assertThat((String) read(adjacent, "$.data.pricingLogs[0].to", String.class))
                .contains("内容审核 · 条 · 标注 · 2026-07-01 ~ 2026-12-31 @0.9");
        // 与既有区间相交 → PRJ-0011
        assertThat(read(rangeSave(code, combo, "1.0", "2026-06-01", "2026-08-31", null),
                "$.code", String.class)).isEqualTo("PRJ-0011");
        // from > to → PRJ-0010
        assertThat(read(rangeSave(code, combo, "1.0", "2026-12-31", "2026-07-01", null),
                "$.code", String.class)).isEqualTo("PRJ-0010");
        // idx 编辑第二条 (不碰首条) → OK; 判交时排除自身
        String edited = rangeSave(code, combo, "0.95", "2026-07-01", "2026-12-31", 1);
        assertThat(read(edited, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(edited, "$.data.pricingLogs[1].act", String.class)).isEqualTo("编辑价格区间");
        Map<?, ?> item = partyItem(edited, 0, 0);
        assertThat((List<?>) item.get("ranges")).hasSize(2);
        assertThat(((Map<?, ?>) ((List<?>) item.get("ranges")).get(1)).get("ap")).isEqualTo("0.95");
    }

    @Test
    void rangeDelEmptiesApToNullWhenLastRangeRemoved() {
        String code = insertProject("PR-DEL-1", "删区间冒烟项目", 1, null);
        insertPartyItem(pidOf(code), 1, "语音转写", "条", "标注", "0.8", "0",
                "[{\"ap\":0.8,\"ar\":null,\"from\":\"2026-01-01\",\"to\":\"2026-06-30\",\"note\":\"启动价\"},"
                        + "{\"ap\":0.9,\"ar\":null,\"from\":\"2026-07-01\",\"to\":\"2026-12-31\",\"note\":\"调价\"}]");
        Map<String, Object> combo = Map.of("type", "语音转写", "unit", "条", "stage", "标注");
        Map<String, Object> req = Map.of("id", code, "sup", "S-0001", "combo", combo, "idx", 1,
                "reason", "取消区间");
        assertThat(read(post("/api/project/range-del", req), "$.code", String.class)).isEqualTo("OK");
        // 还剩一条 → 区间时间线剩 1 (区间才是价格源, 条目 ap 列不再当真价)
        assertThat(rowRanges(code)).hasSize(1);
        // 删空 → ap = null (价未定, 不写 0)
        assertThat(read(post("/api/project/range-del", Map.of("id", code, "sup", "S-0001",
                "combo", combo, "idx", 0, "reason", "取消区间")), "$.code", String.class)).isEqualTo("OK");
        PrjPricingEntity row = pricingMapper.selectOne(Wrappers.<PrjPricingEntity>lambdaQuery()
                .eq(PrjPricingEntity::getProjectId, pidOf(code)));
        assertThat(row.getApPrice()).isNull();
        assertThat(row.getRanges()).isEqualTo("[]");
        Map<String, Object> reread = projectRow(code);
        assertThat(rowRanges(reread)).isEmpty();
        assertThat(((Map<?, ?>) ((List<?>) ((Map<?, ?>) ((List<?>) reread.get("parties")).get(0))
                .get("items")).get(0)).get("ap")).isNull();
        assertThat(read(post("/api/project/urge", Map.of("id", code, "sup", "S-0001")),
                "$.data.pricingLogs[0].act", String.class)).isEqualTo("删除价格区间");
    }

    @Test
    void rangeDelLegacyPseudoRangeClearsAp() {
        String code = insertProject("PR-DEL-2", "删 legacy 伪区间冒烟项目", 1, null);
        // ranges=[] + ap 非 null = 前端展示的 1970~2099「迁移前的单一价」伪区间
        insertPartyItem(pidOf(code), 1, "语音转写", "条", "质检", "0", "0", "[]");
        Map<String, Object> combo = Map.of("type", "语音转写", "unit", "条", "stage", "质检");
        String json = post("/api/project/range-del", Map.of("id", code, "sup", "S-0001",
                "combo", combo, "idx", 0, "reason", "取消区间"));
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        PrjPricingEntity row = pricingMapper.selectOne(Wrappers.<PrjPricingEntity>lambdaQuery()
                .eq(PrjPricingEntity::getProjectId, pidOf(code))
                .isNotNull(PrjPricingEntity::getSupplierId));
        assertThat(row.getApPrice()).isNull();
        assertThat(row.getRanges()).isEqualTo("[]");
        assertThat(read(json, "$.data.pricingLogs[0].act", String.class)).isEqualTo("删除价格区间");
        assertThat(read(json, "$.data.pricingLogs[0].to", String.class))
                .contains("语音转写 · 条 · 质检 · 1970-01-01 ~ 2099-12-31");
        // 再删 (已无 ap 也无 ranges) → 序号无效 PRJ-0008
        assertThat(read(post("/api/project/range-del", Map.of("id", code, "sup", "S-0001",
                "combo", combo, "idx", 0, "reason", "取消区间")), "$.code", String.class)).isEqualTo("PRJ-0008");
    }

    /** bootstrap 行里该供应商首条目 ranges (读侧归一后) */
    @SuppressWarnings("unchecked")
    private List<?> rowRanges(Object codeOrRow) {
        Map<String, Object> row = codeOrRow instanceof Map<?, ?> r
                ? (Map<String, Object>) r : projectRow((String) codeOrRow);
        Map<?, ?> party = (Map<?, ?>) ((List<?>) row.get("parties")).get(0);
        return (List<?>) ((Map<?, ?>) ((List<?>) party.get("items")).get(0)).get("ranges");
    }

    // ---------------------------------------------------------------- helpers

    /** Map.of 禁 null, ap=null (价未定) 条目用可变 Map 构造 */
    private Map<String, Object> nullApItem(String type, String unit) {
        Map<String, Object> item = new HashMap<>();
        item.put("type", type);
        item.put("unit", unit);
        item.put("stage", "");
        item.put("ap", null);
        return item;
    }

    private String rangeSave(String code, Map<String, Object> combo, String ap, String from, String to,
            Integer idx) {
        Map<String, Object> range = new HashMap<>();
        range.put("ap", ap);
        range.put("ar", null);
        range.put("from", from);
        range.put("to", to);
        range.put("note", "冒烟");
        Map<String, Object> req = new HashMap<>();
        req.put("id", code);
        req.put("sup", "S-0001");
        req.put("combo", combo);
        req.put("range", range);
        req.put("reason", "冒烟调价");
        if (idx != null) {
            req.put("idx", idx);
        }
        return post("/api/project/range-save", req);
    }

    private long pidOf(String code) {
        return projectMapper.selectOne(Wrappers.<PrjProjectEntity>lambdaQuery()
                .eq(PrjProjectEntity::getCode, code)).getId();
    }

    /** 从写端点返回聚合行里取第 p 组第 i 条目 */
    @SuppressWarnings("unchecked")
    private Map<?, ?> partyItem(String json, int party, int item) {
        List<Map<String, Object>> parties = read(json, "$.data.parties", List.class);
        return ((List<Map<String, Object>>) parties.get(party).get("items")).get(item);
    }
}
