package com.jc.oa;

import com.jc.oa.project.dto.ProjectsReadResult;
import com.jc.oa.project.entity.PrjProjectEntity;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 项目域读契约测试 (D-proj 契约 §1) —— bootstrap projects 键逐键对抓包:
 * parties 分组 / done 现算 / urges·pricingLogs 留痕现算 (K3 起走单行轨, 列表行史嵌套恒空) /
 * 数值是 JSON number 不是字符串 / ap null 不写 0 / customer 悬空 "" / state 数值→中文。
 * 数据用 mapper 直插造确定性档。
 */
public class ProjectReadTest extends ProjectTestSupport {


    @Test
    void readShellsDeclareExactlyOneProjectsKey() {
        // B9b: 键集声明读壳注解 (原 contributor.tables().keySet() 随聚合退役)
        assertThat(PolicyKeyReader.keys(ProjectsReadResult.class)).containsExactly("projects");
        assertThat(rows("projects")).isInstanceOf(List.class);
    }

    @Test
    void rowKeepsCaptureShapeWithJsonNumbersAndNullAp() {
        String code = insertProject("RD-SHAPE-1", "形状冒烟项目", 1, null);
        insertPartyItem(projectIdOf(code), 1, "语音转写", "条", "标注", null, "0", "[]");
        insertLog(projectIdOf(code), "创建项目", null, null, null, "创建", "2026-09-01 09:00:00");

        Map<String, Object> row = projectRow(code);
        assertThat(row).containsEntry("id", code).containsEntry("name", "形状冒烟项目")
                .containsEntry("pm", "管理员").containsEntry("state", "执行中")
                .containsEntry("customer", "999999999").containsEntry("deadline", "")
                .containsEntry("started", "2026-09-01")
                // UI2 创建人列: mapper 直插无会话 → created_by null → "" (不假名)
                .containsEntry("createdBy", "");
        // accuracy 未定 → "" (抓包混型); insiders 是 number
        assertThat(row).containsEntry("accuracy", "").containsEntry("insiders", 2);
        assertThat((String) row.get("createdAt")).matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}");
        assertThat(row.get("stages")).isEqualTo(List.of("标注"));
        assertThat((List<?>) row.get("tags")).isEmpty();
        assertThat((List<?>) row.get("members")).isEmpty();
        // 线上证据: accuracy 缺省不出 "98" 字符串形状; ap:null 原样 (不写 0)
        String raw = endpointRaw("projects"); // B9b 端点轨原始报文 (JSON 证据轨同语义)
        assertThat(raw).contains("\"ap\":null");
        assertThat(raw).doesNotContain("\"accuracy\":\"98\"");
    }

    @Test
    void accuracyAndDoneAreJsonNumbersNotStrings() {
        String code = insertProject("RD-NUM-1", "数值冒烟项目", 1, 101L);
        PrjProjectEntity p = projectMapper.selectOne(
                Wrappers.<PrjProjectEntity>lambdaQuery()
                        .eq(PrjProjectEntity::getCode, code));
        p.setAccuracy(new BigDecimal("98.50"));
        projectMapper.updateById(p);
        long pid = projectIdOf(code);
        insertSelfItem(pid, "短视频分类", "条", "标注");
        insertPartyItem(pid, 2, "短视频分类", "条", "标注", "0.9", "100", "[]");
        insertDaily(pid, 2L, "2026-09-05",
                "{\"quality\":98,\"items\":[{\"type\":\"短视频分类\",\"unit\":\"条\",\"qty\":40}]}",
                "{\"标注\":5}");

        Map<String, Object> item = firstItem(projectRow("RD-NUM-1"));
        // V297 日报解耦: done = base_done 100 + done_manual 0 = 100 (日报 40 不再喂计价);
        // ap 0.9 单价 → 十进制字符串; 数量/完成量仍为数值
        assertThat(item.get("done")).isInstanceOf(Integer.class).isEqualTo(100);
        assertThat(item.get("baseDone")).isInstanceOf(Integer.class).isEqualTo(100);
        assertThat(item.get("ap")).isInstanceOf(String.class).isEqualTo("0.9");
        assertThat(item.get("people")).isEqualTo(3);
        // accuracy 98.50 → number 98.5 (去尾零)
        assertThat(projectRow("RD-NUM-1").get("accuracy")).isEqualTo(98.5);
    }

    @Test
    void partiesGroupedBySupplierWithDoneFromCombo() {
        String code = insertProject("RD-PARTY-1", "分组冒烟项目", 1, null);
        long pid = projectIdOf(code);
        insertSelfItem(pid, "内容审核", "条", "标注");
        insertSelfItem(pid, "违规归类", "条", "质检");
        insertSelfItem(pid, "语音转写", "条", "标注");
        insertPartyItem(pid, 1, "内容审核", "条", "标注", "0.8", "100", "[]");
        insertPartyItem(pid, 1, "违规归类", "条", "质检", "1.2", "0", "[]");
        insertPartyItem(pid, 2, "语音转写", "条", "标注", "10", "7", "[]");
        insertDaily(pid, 1L, "2026-09-06",
                "{\"quality\":97,\"items\":[{\"type\":\"内容审核\",\"unit\":\"条\",\"qty\":30}]}",
                "{\"标注\":9}");

        List<?> parties = (List<?>) projectRow(code).get("parties");
        assertThat(parties).hasSize(2);
        Map<?, ?> party1 = (Map<?, ?>) parties.get(0);
        assertThat(party1.get("sup")).isEqualTo("S-0001");
        List<?> items1 = (List<?>) party1.get("items");
        assertThat(items1).hasSize(2);
        // V297 两侧同套结构: done 读项目组合行 (base_done + done_manual), 日报不参与
        assertThat(((Map<?, ?>) items1.get(0)).get("done")).isEqualTo(100);
        assertThat(((Map<?, ?>) items1.get(0)).get("qtyLogs")).isEqualTo(List.of());
        assertThat(((Map<?, ?>) items1.get(1)).get("done")).isEqualTo(0);
        Map<?, ?> party2 = (Map<?, ?>) parties.get(1);
        assertThat(party2.get("sup")).isEqualTo("S-0002");
        assertThat(((Map<?, ?>) ((List<?>) party2.get("items")).get(0)).get("done")).isEqualTo(7);
    }

    @Test
    void dailyRowsAndDailyLogsAreNestedInRow() {
        String code = insertProject("RD-DAILY-1", "日报冒烟项目", 1, null);
        long pid = projectIdOf(code);
        insertDaily(pid, 1L, "2026-09-06",
                "{\"quality\":97,\"items\":[{\"type\":\"内容审核\",\"unit\":\"条\",\"qty\":30}]}",
                "{\"标注\":9}");
        insertDaily(pid, 1L, "2026-09-05",
                "{\"quality\":98,\"items\":[{\"type\":\"内容审核\",\"unit\":\"条\",\"qty\":12}]}",
                "{}");

        Map<String, Object> row = projectRow(code);
        List<?> daily = (List<?>) row.get("daily");
        // 排序 (A8): report_date DESC → 09-06 在前; daily 不在 K3 剥除清单, 列表行照带
        Map<?, ?> first = (Map<?, ?>) daily.get(0);
        assertThat(daily).hasSize(2);
        assertThat(first.get("date")).isEqualTo("2026-09-06");
        assertThat(first.get("sup")).isEqualTo("S-0001");
        assertThat(first.get("by")).isEqualTo("王磊");
        assertThat(first.get("quality")).isEqualTo(97);
        assertThat((List<?>) first.get("items")).hasSize(1);
        assertThat(first.get("heads")).isEqualTo(Map.of("标注", 9));
        // dailyLogs 断言走单行轨 (K3 列表瘦身: 列表行史嵌套恒空, 装配语义只在 rowOf 全量轨)
        List<?> dailyLogs = (List<?>) projectRowOf(code).get("dailyLogs");
        assertThat(dailyLogs).hasSize(2);
        assertThat(((Map<?, ?>) dailyLogs.get(0)).get("action")).isEqualTo("填写日报");
        assertThat(((Map<?, ?>) dailyLogs.get(0)).get("operator")).isEqualTo("沈枭雄");
        assertThat(((Map<?, ?>) dailyLogs.get(0)).get("detail")).isEqualTo("代填留痕");
    }

    @Test
    void listRowsShipHistoryNestingAsEmptyArrays() {
        // K3 钉 (案 A 同 record 置空): 列表行史嵌套四键恒 [] (键在值空), 防将来有人把史喂回列表;
        // 消费方全在详情单行/写后轨, 喂回即口径破口
        String code = insertProject("RD-LIST-1", "列表瘦身钉项目", 1, null);
        long pid = projectIdOf(code);
        insertLog(pid, "状态推进", null, null, null, "试标中 → 执行中", "2026-09-01 09:00:00");
        insertLog(pid, "催办", "S-0001", null, null, "向 数点科技有限公司 催办待办事项", "2026-09-02 09:30:00");
        insertDaily(pid, 1L, "2026-09-06",
                "{\"quality\":97,\"items\":[{\"type\":\"内容审核\",\"unit\":\"条\",\"qty\":30}]}",
                "{\"标注\":9}");

        Map<String, Object> row = projectRow(code);
        assertThat(row).containsKeys("logs", "pricingLogs", "dailyLogs", "urges");
        assertThat((List<?>) row.get("logs")).isEmpty();
        assertThat((List<?>) row.get("pricingLogs")).isEmpty();
        assertThat((List<?>) row.get("dailyLogs")).isEmpty();
        assertThat((List<?>) row.get("urges")).isEmpty();
        // 库里有史 (change_log 2 条 + daily_log 1 条) 仍置空 = 组装路径真的分叉, 非无数据巧合;
        // 同数据单行轨照旧全量 (对照)
        assertThat((List<?>) projectRowOf(code).get("logs")).isNotEmpty();
        assertThat((List<?>) projectRowOf(code).get("urges")).isEqualTo(List.of("S-0001"));
    }

    @Test
    void urgesAndPricingLogsDerivedFromChangeLogProjections() {
        String code = insertProject("RD-LOGS-1", "留痕冒烟项目", 1, null);
        long pid = projectIdOf(code);
        insertLog(pid, "状态推进", null, null, null, "试标中 → 执行中（试标通过）", "2026-09-01 09:00:00");
        insertLog(pid, "新增价格区间", "数点科技有限公司", null,
                "内容审核 · 条 · 标注 · 2026-09-01 ~ 2099-12-31 @0.9", null, "2026-09-02 10:00:00");
        insertLog(pid, "维护项目信息", null, null, null, "基础信息更新", "2026-09-03 10:00:00");
        insertLog(pid, "催办", "S-0001", null, null, "向 数点科技有限公司 催办待办事项", "2026-09-04 09:30:00");
        insertLog(pid, "催办", "S-0002", null, null, "向 成都云标数据服务有限公司 催办待办事项", "2026-09-05 09:30:00");

        // K3 列表瘦身: 史嵌套装配断言走单行轨 (rowOf 全量, 与列表行无关)
        Map<String, Object> row = projectRowOf(code);
        // urges 从 action='催办' 现算 (target=供应商编号, id ASC)
        assertThat(row.get("urges")).isEqualTo(List.of("S-0001", "S-0002"));
        // pricingLogs 只分流价格类 action
        List<?> pricingLogs = (List<?>) row.get("pricingLogs");
        assertThat(pricingLogs).hasSize(1);
        Map<?, ?> plog = (Map<?, ?>) pricingLogs.get(0);
        assertThat(plog.get("act")).isEqualTo("新增价格区间");
        assertThat(plog.get("target")).isEqualTo("数点科技有限公司");
        assertThat(plog.get("from")).isNull();
        assertThat((String) plog.get("to")).contains("2026-09-01 ~ 2099-12-31").contains("@0.9");
        // logs 正序 (A8), 价格类 action 分流进 pricingLogs (§5-B 同表异影各归一组);
        // mapper 直插无会话 → who "" (不假名)
        List<?> logs = (List<?>) row.get("logs");
        assertThat(logs).hasSize(4);
        assertThat(((Map<?, ?>) logs.get(0)).get("act")).isEqualTo("状态推进");
        assertThat(((Map<?, ?>) logs.get(0)).get("who")).isEqualTo("");
        assertThat(((Map<?, ?>) logs.get(0)).get("detail")).isEqualTo("试标中 → 执行中（试标通过）");
        assertThat(((Map<?, ?>) logs.get(3)).get("act")).isEqualTo("催办");
    }

    @Test
    void writeEndpointsReturnTheRereadAggregatedRow() {
        String code = insertProject("RD-REREAD-1", "回读冒烟项目", 0, null);
        String json = post("/api/project/member-add",
                Map.of("id", code, "name", "孙晓"));
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        // 写端点返回体 = 重读聚合行 (前端「重注该行」), 而非裸实体
        assertThat(read(json, "$.data.id", String.class)).isEqualTo(code);
        assertThat(read(json, "$.data.state", String.class)).isEqualTo("试标中");
        assertThat(read(json, "$.data.members", List.class)).containsExactly("孙晓");
        assertThat(projectRow(code).get("members")).isEqualTo(List.of("孙晓"));
    }

    private long projectIdOf(String code) {
        PrjProjectEntity p = projectMapper.selectOne(
                Wrappers.<PrjProjectEntity>lambdaQuery()
                        .eq(PrjProjectEntity::getCode, code));
        assertThat(p).as("桩项目 %s 应已插入", code).isNotNull();
        return p.getId();
    }

    @Test
    void createdByRestoredToNickname() {
        String code = insertProject("RD-CBY-1", "创建人还原项目", 1, null);
        // 挑 seed 里 nickname 非空的真用户 (不钉 id 序), 与留痕 who 同一条 sys_user 反查链
        var user = sysUserMapper.selectList(null).stream()
                .filter(u -> u.getNickname() != null && !u.getNickname().isEmpty()).findFirst().orElseThrow();
        PrjProjectEntity p = projectMapper.selectById(projectIdOf(code));
        p.setCreatedBy(user.getId());
        projectMapper.updateById(p);
        assertThat(projectRow(code)).containsEntry("createdBy", user.getNickname());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> firstItem(Map<String, Object> row) {
        List<Map<String, Object>> parties = (List<Map<String, Object>>) row.get("parties");
        return parties.get(0) == null ? Map.of()
                : ((List<Map<String, Object>>) parties.get(0).get("items")).get(0);
    }
}
