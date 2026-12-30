package com.jc.oa;

import com.jc.oa.project.entity.PrjProjectEntity;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.project.entity.DailyReportEntity;
import com.jc.oa.project.entity.PrjChangeLogEntity;
import com.jc.oa.project.entity.PrjStatusLogEntity;
import com.jc.oa.project.mapper.PrjStatusLogMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 项目域写契约测试 · 主档面 (D-proj 契约 §2): create / update(A10 清空回读) / advance
 * (状态机 + 双写留痕) / terminate (PRJ-0003) / member-add / urge / daily-add (PRJ-0012)
 * + 错误码 PRJ-0001/0002。留痕 act 文案与契约逐字一致, 操作人 = 会话 nickname (A4)。
 *
 * <p>必填与展示统一 B1 (2026-10-19) 起 create 必须带客户商务池内的 bizOwners ——
 * 本类 create 载荷全部改挂夹具客户池, 漏键拒判归 {@link ProjectCreatePersonnelRequiredTest} 钉。</p>
 */
public class ProjectWriteTest extends ProjectPersonnelFixture {

    @Autowired
    PrjStatusLogMapper statusLogMapper;

    private String pool;

    @BeforeEach
    void seedBizPool() {
        pool = String.valueOf(personnelCustomerPool("林川"));
    }

    // ---------------------------------------------------------------- create / update

    @Test
    void createGeneratesCodeAndLogsCreation() {
        String json = post("/api/project/create", Map.ofEntries(
                Map.entry("name", "冒烟新建项目"), Map.entry("customer", pool),
                Map.entry("pm", "沈枭雄"),
                Map.entry("pms", List.of("沈枭雄")), Map.entry("bizOwners", List.of("林川")),
                Map.entry("started", "2026-09-01"), Map.entry("deadline", "2026-12-31"),
                Map.entry("accuracy", 98), Map.entry("insiders", 4),
                Map.entry("stages", List.of("标注", "质检")), Map.entry("tags", List.of("短视频")),
                Map.entry("pricing", List.of(Map.of("type", "语音转写", "unit", "条", "stage", "标注",
                        "est", "", "ap", 2.5, "ar", 4, "people", 6)))));
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        String code = read(json, "$.data.id", String.class);
        // code = project-yyyyMMdd-N 系统生成 (BR-PRO-15); 初始态试标中
        assertThat(code).matches("project-\\d{8}-\\d+");
        assertThat(read(json, "$.data.state", String.class)).isEqualTo("试标中");
        assertThat(read(json, "$.data.pricing", List.class)).hasSize(1);
        assertThat(read(json, "$.data.logs[0].act", String.class)).isEqualTo("创建项目");
        assertThat(read(json, "$.data.logs[0].detail", String.class)).isEqualTo("创建并配置计价");
        assertThat(read(json, "$.data.logs[0].who", String.class)).isEqualTo(SMOKE_NAME);
        // 无计价创建 → detail「创建」
        String bare = post("/api/project/create", Map.of(
                "name", "冒烟新建项目裸档", "customer", pool,
                "pms", List.of("沈枭雄"), "bizOwners", List.of("林川"),
                "started", "2026-09-01"));
        assertThat(read(bare, "$.data.logs[0].detail", String.class)).isEqualTo("创建");
        assertThat(read(bare, "$.data.id", String.class)).isNotEqualTo(code);
        // 不带 members → 空表
        assertThat(read(bare, "$.data.members", List.class)).isEmpty();
    }

    /** E2③-A: create 落 members (与 member-add 同形状); 各项 trim, 空白项滤除 */
    @Test
    void createPersistsMembersSameShapeAsMemberAdd() {
        String json = post("/api/project/create", Map.of(
                "name", "冒烟带成员新建项目", "customer", pool,
                "pms", List.of("沈枭雄"), "bizOwners", List.of("林川"),
                "started", "2026-09-01",
                "members", List.of("  孙晓  ", "周敏", "  ", ""),
                "pricing", List.of()));
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(json, "$.data.members", List.class)).containsExactly("孙晓", "周敏");
    }

    @Test
    void updateClearsOptionalFieldsToEmptyOnReread() {
        String code = read(post("/api/project/create", Map.of(
                "name", "冒烟清空项目", "customer", pool, "pm", "张三",
                "pms", List.of("张三"), "bizOwners", List.of("林川"),
                "started", "2026-09-01", "deadline", "2026-12-31", "accuracy", 98, "insiders", 4)),
                "$.data.id", String.class);
        // A10: 可空字段清空 (accuracy/deadline/insiders 传 "" 或 null) → 回读必须空。
        // pm 一格从 U06 起不再是「可清空的可选字段」(甲方 0924-01#10 项目负责人必填), 这里发原值;
        // customer 一格从 V178 (customer_id NOT NULL) 起同样不可清空 —— 传 "" 按缺省处理=保持原值,
        // 「清空客户」的报文语义已被库闸终结 (项目必属客户)。
        String json = postJson("/api/project/update", "{\"id\":\"" + code + "\",\"name\":\"冒烟清空项目\","
                + "\"customer\":\"\",\"pm\":\"张三\",\"started\":\"2026-09-01\",\"deadline\":\"\","
                + "\"accuracy\":\"\",\"insiders\":null,\"stages\":[],\"tags\":[],\"pricing\":[]}");
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        Map<String, Object> row = projectRow(code);
        assertThat(row).containsEntry("accuracy", "").containsEntry("customer", pool)
                .containsEntry("deadline", "").containsEntry("pm", "张三").containsEntry("insiders", 0);
        assertThat(row).containsEntry("name", "冒烟清空项目");
        // pricing 行数与内容都没变 → 只出「基础信息更新」; 名单原样重放不补假留痕 (U04 口径)
        assertThat(read(json, "$.data.logs[1].act", String.class)).isEqualTo("维护项目信息");
        assertThat(read(json, "$.data.logs[1].detail", String.class)).isEqualTo("基础信息更新");
        // 三组名单: update 漏键 = 保持库里现值 (B1 后语义不变, 必填闸只在 create 侧归一)
        assertThat(projectRow(code)).containsEntry("pms", List.of("张三"))
                .containsEntry("bizOwners", List.of("林川")).containsEntry("assistants", List.of());
    }

    // ---------------------------------------------------------------- advance / terminate

    @Test
    void advanceComputesNextStateAndDualWritesTrail() {
        String code = insertProject("WR-ADV-1", "推进冒烟项目", 0, null);
        String json = post("/api/project/advance", Map.of("id", code, "detail", "试标通过"));
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(json, "$.data.state", String.class)).isEqualTo("执行中");
        // 双写: status_log 状态机权威 + change_log 留痕流 (detail=`from → to（detail）`)
        PrjStatusLogEntity status = statusLogMapper.selectOne(
                Wrappers.<PrjStatusLogEntity>lambdaQuery()
                        .eq(PrjStatusLogEntity::getProjectId, pidOf(code)));
        assertThat(status).isNotNull();
        assertThat(status.getOldStatus()).isZero();
        assertThat(status.getNewStatus()).isEqualTo(1);
        PrjChangeLogEntity log = changeLogMapper.selectOne(
                Wrappers.<PrjChangeLogEntity>lambdaQuery()
                        .eq(PrjChangeLogEntity::getProjectId, pidOf(code))
                        .eq(PrjChangeLogEntity::getAction, "状态推进"));
        assertThat(log.getDetail()).isEqualTo("试标中 → 执行中（试标通过）");
        assertThat(log.getCreatedBy()).isEqualTo(smokeUserId);
    }

    @Test
    void advanceAndReteminateOnTerminalStatesRejectedAsPrj0002() {
        assertThat(read(post("/api/project/advance", Map.of("id", "WR-ADV-2", "detail", "x")),
                "$.code", String.class)).isEqualTo("PRJ-0001");
        String recv = insertProject("WR-ADV-2", "已收款冒烟项目", 5, null);
        String dead = insertProject("WR-ADV-3", "已终止冒烟项目", 6, null);
        assertThat(read(post("/api/project/advance", Map.of("id", recv, "detail", "x")),
                "$.code", String.class)).isEqualTo("PRJ-0002");
        assertThat(read(post("/api/project/advance", Map.of("id", dead, "detail", "x")),
                "$.code", String.class)).isEqualTo("PRJ-0002");
    }

    @Test
    void terminateRequiresReasonAndWritesFullTrail() {
        String code = insertProject("WR-TERM-1", "终止冒烟项目", 1, null);
        assertThat(read(post("/api/project/terminate", Map.of("id", code, "reason", "  ")),
                "$.code", String.class)).isEqualTo("PRJ-0003");
        String json = post("/api/project/terminate", Map.of("id", code, "reason", "客户预算削减"));
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(json, "$.data.state", String.class)).isEqualTo("已终止");
        PrjStatusLogEntity status = statusLogMapper.selectOne(
                Wrappers.<PrjStatusLogEntity>lambdaQuery()
                        .eq(PrjStatusLogEntity::getProjectId, pidOf(code)));
        assertThat(status.getNewStatus()).isEqualTo(6);
        assertThat(status.getReason()).isEqualTo("客户预算削减");
        assertThat(changeLogMapper.selectOne(Wrappers.<PrjChangeLogEntity>lambdaQuery()
                .eq(PrjChangeLogEntity::getProjectId, pidOf(code))
                .eq(PrjChangeLogEntity::getAction, "终止项目")).getDetail())
                .isEqualTo("执行中 → 已终止（客户预算削减）");
        // 已终止后再终止 → PRJ-0002 (链外)
        assertThat(read(post("/api/project/terminate", Map.of("id", code, "reason", "再砍一次")),
                "$.code", String.class)).isEqualTo("PRJ-0002");
    }

    // ---------------------------------------------------------------- member / urge / daily

    @Test
    void memberAddAppendsAndUrgeDerivesUrgesFromTrail() {
        String code = insertProject("WR-MEM-1", "成员催办冒烟项目", 1, null);
        insertSupplier(1, "数点科技有限公司");
        assertThat(read(post("/api/project/member-add", Map.of("id", code, "name", "孙晓")),
                "$.data.members", List.class)).containsExactly("孙晓");
        assertThat(read(post("/api/project/member-add", Map.of("id", code, "name", "周敏")),
                "$.data.members", List.class)).containsExactly("孙晓", "周敏");
        assertThat(read(post("/api/project/urge", Map.of("id", code, "sup", "S-0001")),
                "$.code", String.class)).isEqualTo("OK");
        Map<String, Object> row = projectRowOf(code);
        // urges 现算: change_log action='催办' 的 target (幂等可重放, 无专列); K3 起走单行轨 (列表行史置空)
        assertThat(row.get("urges")).isEqualTo(List.of("S-0001"));
        assertThat(read(post("/api/project/urge", Map.of("id", code, "sup", "S-0001")),
                "$.data.urges", List.class)).isEqualTo(List.of("S-0001", "S-0001"));
        PrjChangeLogEntity log = changeLogMapper.selectList(Wrappers.<PrjChangeLogEntity>lambdaQuery()
                .eq(PrjChangeLogEntity::getProjectId, pidOf(code))
                .eq(PrjChangeLogEntity::getAction, "催办")).get(0);
        assertThat(log.getTarget()).isEqualTo("S-0001");
        assertThat(log.getDetail()).isEqualTo("向 数点科技有限公司 催办待办事项");
    }

    @Test
    void dailyAddRejectsFutureDateAndFillsSummaryRow() {
        // 桩名避开读侧 ProjectReadTest 同名桩: uk_prj_project_customer_name (V224) 下同客户同名桩共存即撞
        String code = insertProject("WR-DAILY-1", "日报写链冒烟项目", 1, null);
        long pid = pidOf(code);
        insertSelfItem(pid, "内容审核", "条", "标注");
        insertPartyItem(pid, 1, "内容审核", "条", "标注", "0.8", "100", "[]");
        assertThat(read(post("/api/project/daily-add",
                Map.of("id", code, "date", "2099-01-01", "items", List.of())),
                "$.code", String.class)).isEqualTo("PRJ-0012");
        assertThat(read(post("/api/project/daily-add", Map.of("id", code, "date", "2026-01-01",
                "quality", 98, "remark", "甲乙两组白班", "heads", Map.of("标注", 9),
                "items", List.of(Map.of("type", "内容审核", "unit", "条", "qty", 40)))),
                "$.code", String.class)).isEqualTo("OK");
        // 库行恒 supplier_id IS NULL (汇总单轨); done = base 100 不进供应商 (定案8, dailyDoneMap 恒空)
        List<DailyReportEntity> rows = dailyMapper.selectList(Wrappers.<DailyReportEntity>lambdaQuery()
                .eq(DailyReportEntity::getProjectId, pid));
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).getSupplierId()).isNull();
        assertThat(firstPartyFirstItem(projectRow(code)).get("done")).isEqualTo(100);
        // 回显: sup 哨兵 '__ALL__' 与前端 DAILY_ALL 跨端字面一致, remark/quality/heads 带出
        Map<?, ?> daily = (Map<?, ?>) ((List<?>) projectRow(code).get("daily")).get(0);
        assertThat(daily.get("date")).isEqualTo("2026-01-01");
        assertThat(daily.get("sup")).isEqualTo("__ALL__");
        assertThat(daily.get("by")).isEqualTo(SMOKE_NAME);
        assertThat(daily.get("quality")).isEqualTo(98);
        assertThat(daily.get("remark")).isEqualTo("甲乙两组白班");
        assertThat(daily.get("heads")).isEqualTo(Map.of("标注", 9));
        // 留痕 detail 名位「汇总填写」 (supName(null) 空串坑已收编); K3 起走单行轨 (列表行史置空)
        assertThat(((Map<?, ?>) ((List<?>) projectRowOf(code).get("logs")).get(0)).get("detail"))
                .isEqualTo("汇总填写：2026-01-01 日产量 40");
    }

    @Test
    void dailyAddSameDateOverwritesPreviousRow() {
        String code = insertProject("WR-DAILY-2", "日报覆盖冒烟项目", 1, null);
        long pid = pidOf(code);
        insertSelfItem(pid, "内容审核", "条", "标注");
        insertPartyItem(pid, 1, "内容审核", "条", "标注", "0.8", "100", "[]");
        assertThat(read(post("/api/project/daily-add", Map.of("id", code, "date", "2026-01-01",
                "quality", 98, "remark", "甲乙两组白班", "heads", Map.of("标注", 9),
                "items", List.of(Map.of("type", "内容审核", "unit", "条", "qty", 40)))),
                "$.code", String.class)).isEqualTo("OK");
        // 同天重复填 = 覆盖 (Q1=A): 删旧插新行数不变量取新值, PRJ-0013 已随覆盖语义退役
        assertThat(read(post("/api/project/daily-add", Map.of("id", code, "date", "2026-01-01",
                "quality", 97, "items", List.of(Map.of("type", "内容审核", "unit", "条", "qty", 60)))),
                "$.code", String.class)).isEqualTo("OK");
        List<DailyReportEntity> rows = dailyMapper.selectList(Wrappers.<DailyReportEntity>lambdaQuery()
                .eq(DailyReportEntity::getProjectId, pid));
        assertThat(rows).hasSize(1);
        // 覆盖 = 整行替换: 漏带 quality/remark/heads 复位为空 (照 mock 轨整行 unshift 同语义)
        Map<?, ?> daily = (Map<?, ?>) ((List<?>) projectRow(code).get("daily")).get(0);
        assertThat(daily.get("sup")).isEqualTo("__ALL__");
        assertThat(daily.get("quality")).isEqualTo(97);
        assertThat(daily.get("remark")).isEqualTo("");
        assertThat(daily.get("heads")).isEqualTo(Map.of());
        assertThat(((List<?>) daily.get("items")).get(0))
                .isEqualTo(Map.of("type", "内容审核", "unit", "条", "qty", 60));
        // 留痕 detail 名位区分修改/填写 (枚举 DAILY 不动, 照 mock 轨 act 区分先例); logs 按 id ASC;
        // K3 起走单行轨 (列表行史置空)
        List<?> logs = (List<?>) projectRowOf(code).get("logs");
        assertThat(((Map<?, ?>) logs.get(0)).get("detail")).isEqualTo("汇总填写：2026-01-01 日产量 40");
        assertThat(((Map<?, ?>) logs.get(1)).get("detail")).isEqualTo("修改日报：2026-01-01 日产量 60");
        // 第二天正常填报 → 各一条; dailyLogs 挂 report_id 随 live 行走, 被覆盖旧行留痕出视线 (全程在 change_log)
        String next = post("/api/project/daily-add", Map.of("id", code, "date", "2026-01-02", "items", List.of()));
        assertThat(read(next, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(next, "$.data.logs[0].act", String.class)).isEqualTo("填写日报");
        assertThat((List<?>) projectRow(code).get("daily")).hasSize(2);
        assertThat(read(next, "$.data.dailyLogs", List.class)).hasSize(2);
    }

    /** 合格率范围闸 (PRJ-0035, 2026-10-28 刀): 越界拒, 空串与 0/100 边界放行 */
    @Test
    void dailyAddRejectsQualityOutOfRange() {
        String code = insertProject("WR-DAILY-3", "日报合格率冒烟项目", 1, null);
        insertSelfItem(pidOf(code), "内容审核", "条", "标注");
        assertThat(read(post("/api/project/daily-add", Map.of("id", code, "date", "2026-01-01",
                "quality", 150, "items", List.of())), "$.code", String.class)).isEqualTo("PRJ-0035");
        assertThat(read(post("/api/project/daily-add", Map.of("id", code, "date", "2026-01-01",
                "quality", -1, "items", List.of())), "$.code", String.class)).isEqualTo("PRJ-0035");
        assertThat(read(post("/api/project/daily-add", Map.of("id", code, "date", "2026-01-01",
                "quality", 100, "items", List.of())), "$.code", String.class)).isEqualTo("OK");
        assertThat(read(post("/api/project/daily-add", Map.of("id", code, "date", "2026-01-01",
                "quality", "", "items", List.of())), "$.code", String.class)).isEqualTo("OK");
    }

    private long pidOf(String code) {
        return projectMapper.selectOne(Wrappers.<PrjProjectEntity>lambdaQuery()
                .eq(PrjProjectEntity::getCode, code)).getId();
    }

    @SuppressWarnings("unchecked")
    private Map<?, ?> firstPartyFirstItem(Map<String, Object> row) {
        List<Map<String, Object>> parties = (List<Map<String, Object>>) row.get("parties");
        return ((List<Map<String, Object>>) parties.get(0).get("items")).get(0);
    }
}
