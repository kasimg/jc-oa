package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import java.time.YearMonth;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 基地域写链全程 (V219; V233 任务粒度重构): 档案一对一/闸 → 任务创建闸/同组合唯一 →
 * 成员绑定/日报覆盖 → 身份闸 (pm/leader/成员三轨)。钉契约形状与域错误码,
 * 不碰权限矩阵 (归 golden-face)。
 */
class BaseTaskFlowTest extends BaseTestSupport {

    @Test
    void baseArchiveChain_boundaryGate_pairUnique_codeUnique() {
        // 非边界类型节点拒 (挂接仍走边界闸: category ∈ 5/6/7 才可挂; V221 起 deptId 可空)
        String bad = postAs(adminCookie, BASE_SAVE, Map.of("name", "闸验证基地", "deptId", 1,
                "code", "BASE-X1", "status", 1));
        assertThat(code(bad)).isEqualTo("BASE-1003");
        // 成功建 (走邻区节点, 不与夹具桩撞一对一)
        String ok = postAs(adminCookie, BASE_SAVE, Map.of("name", "邻区基地", "deptId", DEPT_OTHER_ID,
                "code", "BASE-T2", "status", 1));
        assertThat(code(ok)).isEqualTo("OK");
        // 同节点重复 = 一对一被闸 (BASE-1004) + 编码重复 (BASE-1006)
        assertThat(code(postAs(adminCookie, BASE_SAVE, Map.of("name", "占节点基地", "deptId", DEPT_ID,
                "code", "BASE-T9", "status", 1)))).isEqualTo("BASE-1004");
        assertThat(code(postAs(adminCookie, BASE_SAVE, Map.of("name", "占码基地", "deptId", 910004L,
                "code", BASE_CODE, "status", 1)))).isEqualTo("BASE-1006");
        // 列表行在 (行带基地名与进行中任务数); 启停翻状态
        List<Map<String, Object>> bases = rows(fetchAs("/api/bases", adminCookie));
        assertThat(bases.stream().anyMatch(r -> BASE_CODE.equals(r.get("code")))).isTrue();
        postAs(adminCookie, BASE_STATUS, Map.of("id", baseId, "status", 2));
        List<Map<String, Object>> after = rows(fetchAs("/api/bases", adminCookie));
        assertThat(after.stream().filter(r -> BASE_CODE.equals(r.get("code")))
                .findFirst().orElseThrow().get("status")).isEqualTo(2);
    }

    @Test
    void baseSave_requiresDept_autoCode_editKeepsCode() {
        // 基地优化 A: 挂接组织必填 (不传 deptId = BASE-1041)
        assertThat(code(postAs(adminCookie, BASE_SAVE, Map.of("name", "未挂接验证基地", "status", 1))))
                .isEqualTo("BASE-1041");
        // 挂边界节点 + 编码留空 = 成功, 编码服务端生成 BASE-NNN (三位零填充)
        String created = postAs(adminCookie, BASE_SAVE, Map.of("name", "自动化验证基地",
                "deptId", DEPT_OTHER_ID, "status", 1));
        assertThat(code(created)).isEqualTo("OK");
        // data.id 经全局 Jackson Long→String (防 JS 精度); 类型化读 data 块再取键 (JsonPath.parse 先例)
        Map<String, Object> createdData = JsonPath.parse(created).read("$.data", Map.class);
        long newId = Long.parseLong(String.valueOf(createdData.get("id")));
        Map<String, Object> row = basesRow(newId);
        String autoCode = String.valueOf(row.get("code"));
        assertThat(autoCode).matches("BASE-\\d{3,}");
        assertThat(String.valueOf(row.get("deptId"))).isEqualTo(String.valueOf(DEPT_OTHER_ID));
        // 名称在行上 (列表页展示链)
        assertThat(row.get("baseName")).isEqualTo("自动化验证基地");
        // 编辑: 改名/启停生效, 编码不随编辑变更; 省略 deptId = 沿用现挂接
        assertThat(code(postAs(adminCookie, BASE_SAVE, Map.of("id", newId,
                "name", "自动化验证基地·改", "status", 2)))).isEqualTo("OK");
        Map<String, Object> edited = basesRow(newId);
        assertThat(edited.get("code")).isEqualTo(autoCode);
        assertThat(edited.get("baseName")).isEqualTo("自动化验证基地·改");
        assertThat(edited.get("status")).isEqualTo(2);
        assertThat(String.valueOf(edited.get("deptId"))).isEqualTo(String.valueOf(DEPT_OTHER_ID));
        // 显式带 deptId = 换挂接 (原位保留自己, 一对一闸排除自身)
        assertThat(code(postAs(adminCookie, BASE_SAVE, Map.of("id", newId,
                "name", "自动化验证基地·改", "status", 1, "deptId", 910004L)))).isEqualTo("OK");
        assertThat(String.valueOf(basesRow(newId).get("deptId"))).isEqualTo("910004");
    }

    /** /api/bases 行集里按 id 取行 (行集断言共用; id 经全局 Jackson Long→String, 字符串化比对) */
    private Map<String, Object> basesRow(long id) {
        return rows(fetchAs("/api/bases", adminCookie)).stream()
                .filter(r -> String.valueOf(r.get("id")).equals(String.valueOf(id)))
                .findFirst().orElseThrow();
    }

    /** 存量未挂部门基地 (deptId null, 写口已拦故直插造数) 下发任务成功, 标题回落「项目名×基地名」取自有列 */
    @Test
    void taskCreate_unattachedBase_titleFallsBackToBaseName() {
        jdbc.update("insert into base_info (dept_id, code, name, status) values (null, ?, ?, 1)",
                "BASE-T-N", "无挂接基地");
        long newBaseId = jdbc.queryForObject("select id from base_info where code = 'BASE-T-N'", Long.class);
        String ok = postAs(pmCookie, TASK_SAVE, Map.of("projectCode", PROJECT_CODE,
                "baseId", newBaseId, "dataType", "语音转写", "unit", "条", "stage", "标注"));
        assertThat(code(ok)).isEqualTo("OK");
        long taskId = Long.parseLong(String.valueOf(JsonPath.parse(ok).read("$.data.id", Number.class)));
        assertThat(String.valueOf(((Map<?, ?>) detailOf(taskId).get("task")).get("title")))
                .contains("基地测试项目").contains("无挂接基地");
    }

    /** V233 一任务一计价配置: 同项目×基地同组合唯一 (BASE-1008), 不同组合可并存 */
    @Test
    void taskCreateGates_projectOwner_comboInSelf_comboUnique() {
        // 非项目负责人: leader 只持 act:basetask.member, 写闸 HTTP 403 (点闸在前, 域闸拒持点者)
        assertThat(statusOf(leaderCookie, TASK_SAVE, Map.of("projectCode", PROJECT_CODE,
                "baseId", baseId, "dataType", "语音转写", "unit", "条", "stage", "标注")))
                .isEqualTo(403);
        // 组合不在项目 self 行 (BASE-1013): 未声明的「文本情感/条」
        assertThat(code(postAs(pmCookie, TASK_SAVE, Map.of("projectCode", PROJECT_CODE,
                "baseId", baseId, "dataType", "文本情感", "unit", "条", "stage", "标注"))))
                .isEqualTo("BASE-1013");
        // 成功建: 标题回落「项目名×基地名」, 行带组合 + 预估量 (V238 定案 20①: 保底不随下发,
        // 新建后 floorQty=0 = 无保底全量计件, 由负责人经 floor-qty 端点后设)
        String ok = postAs(pmCookie, TASK_SAVE, Map.of("projectCode", PROJECT_CODE, "baseId", baseId,
                "dataType", "语音转写", "unit", "条", "stage", "标注",
                "estQty", 8, "leaderEmpId", leaderEmpId));
        long taskId = Long.parseLong(String.valueOf(JsonPath.parse(ok).read("$.data.id", Number.class)));
        Map<String, Object> taskRow = (Map<String, Object>) detailOf(taskId).get("task");
        assertThat(taskRow.get("comboText")).isEqualTo("语音转写/条/标注");
        assertThat(new BigDecimal(String.valueOf(taskRow.get("floorQty"))))
                .isEqualByComparingTo("0");
        assertThat(new BigDecimal(String.valueOf(taskRow.get("estQty"))))
                .isEqualByComparingTo("8");
        // 同项目×基地×同组合唯一 (BASE-1008)
        assertThat(code(postAs(pmCookie, TASK_SAVE, Map.of("projectCode", PROJECT_CODE,
                "baseId", baseId, "dataType", "语音转写", "unit", "条", "stage", "标注"))))
                .isEqualTo("BASE-1008");
        // 同项目×基地×不同组合 = 合法并存 (V233 一任务一单位, 拆分任务形态)
        assertThat(code(postAs(pmCookie, TASK_SAVE, Map.of("projectCode", PROJECT_CODE,
                "baseId", baseId, "dataType", "短视频分类", "unit", "条", "stage", "标注"))))
                .isEqualTo("OK");
        // 详情壳: 成员空 / 留痕空 / 量结空
        Map<String, Object> view = detailOf(taskId);
        assertThat(((List<?>) view.get("members"))).isEmpty();
        assertThat(((List<?>) view.get("settleLogs"))).isEmpty();
        assertThat(((List<?>) view.get("settles"))).isEmpty();
        // 标题回落「项目名×基地名」: 基地名 = base_info.name 自有列 (2026-11-09 修 NPE 起与列表
        // baseName 同源, 原挂靠节点名口径随 V221 未挂接形态一并退役)
        assertThat(String.valueOf(taskRow.get("title")))
                .contains("基地测试项目").contains("主测试基地");
    }

    /** 保底量上限闸 (BASE-1014): V238 起挂 floor-qty 后设端点 (保底不随下发) */
    @Test
    void taskSave_floorQtyBeyondCap_rejected() {
        long taskId = createTaskWithLeader(leaderEmpId);
        assertThat(code(setFloorQty(taskId, 2000000))).isEqualTo("BASE-1014");
    }

    /** 编辑任务只改标题/备注/预估量, 计价组合与保底量不随编辑变更 (V233; V238 保底转后设口) */
    @Test
    void taskEdit_titleRemarkEstQty_comboStable() {
        long taskId = createTask("语音转写", "条");
        assertThat(code(setFloorQty(taskId, 10))).isEqualTo("OK");
        assertThat(code(postAs(pmCookie, TASK_SAVE, Map.of("id", taskId,
                "projectCode", PROJECT_CODE, "baseId", baseId,
                "title", "编辑后的标题", "remark", "备注一", "estQty", 20)))).isEqualTo("OK");
        Map<String, Object> taskRow = (Map<String, Object>) detailOf(taskId).get("task");
        assertThat(taskRow.get("title")).isEqualTo("编辑后的标题");
        assertThat(taskRow.get("remark")).isEqualTo("备注一");
        assertThat(new BigDecimal(String.valueOf(taskRow.get("estQty"))))
                .isEqualByComparingTo("20");
        assertThat(new BigDecimal(String.valueOf(taskRow.get("floorQty"))))
                .isEqualByComparingTo("10");
        assertThat(taskRow.get("comboText")).isEqualTo("语音转写/条/标注");
    }

    /** 接口口径 = 项目编号: 按项目筛 + 行回编号; byBase 只按基地筛 (基地序号曾错传给项目条件) */
    @Test
    void taskList_byProjectCode_and_byBase_rowCarriesProjectCode() {
        postAs(pmCookie, TASK_SAVE, Map.of("projectCode", PROJECT_CODE, "baseId", baseId,
                "dataType", "语音转写", "unit", "条", "stage", "标注"));
        postAs(pmCookie, TASK_SAVE, Map.of("projectCode", PROJECT_CODE, "baseId", baseId2,
                "dataType", "语音转写", "unit", "条", "stage", "标注"));

        List<Map<String, Object>> byProject = rows(fetchAs(
                TASKS + "?tab=byProject&projectCode=" + PROJECT_CODE, adminCookie));
        assertThat(byProject).hasSize(2)
                .allSatisfy(row -> assertThat(row.get("projectCode")).isEqualTo(PROJECT_CODE));

        List<Map<String, Object>> byBase = rows(fetchAs(TASKS + "?tab=byBase&baseId=" + baseId, adminCookie));
        assertThat(byBase).hasSize(1);
        assertThat(String.valueOf(byBase.get(0).get("baseId"))).isEqualTo(String.valueOf(baseId));
    }

    /** 查无此项目编号: 写与读同回 BASE-1007 (读不静默落空表) */
    @Test
    void unknownProjectCode_saveAndList_projectNotFound() {
        assertThat(code(postAs(pmCookie, TASK_SAVE, Map.of("projectCode", "NO-SUCH-PROJECT",
                "baseId", baseId, "dataType", "语音转写", "unit", "条", "stage", "标注"))))
                .isEqualTo("BASE-1007");
        assertThat(code(fetchAs(TASKS + "?tab=byProject&projectCode=NO-SUCH-PROJECT", adminCookie)))
                .isEqualTo("BASE-1007");
    }

    @Test
    void memberAndDailyFlow_leaderGate_dupJoin_dailyOverwrite() {
        long taskId = createTask("语音转写", "条");
        // 非任务负责人绑成员拒: 任务 2 负责人 = 成员本人, leader (持点) 对它动作 → 域闸 BASE-1012
        long otherTask = createTaskWithLeader(memberEmpId);
        assertThat(code(postAs(leaderCookie, MEMBER, Map.of("taskId", otherTask,
                "empId", memberEmpId, "action", 1)))).isEqualTo("BASE-1012");
        joinMember(taskId, memberEmpId, null);
        // 重复绑拒 (BASE-1018)
        assertThat(code(postAs(leaderCookie, MEMBER, Map.of("taskId", taskId,
                "empId", memberEmpId, "action", 1)))).isEqualTo("BASE-1018");
        // 成员自填日报 → 同天重填覆盖 (行数恒 1, 量取后者; V233 单量一行)
        // 今天恒非未来日（月初 days 1-2 时「本月 3 号」会撞 BASE-1023, 日历漂移）
        String date = OaTime.today().toString();
        assertThat(code(daily(taskId, date, memberEmpId, 15))).isEqualTo("OK");
        assertThat(code(daily(taskId, date, memberEmpId, 25))).isEqualTo("OK");
        List<Map<String, Object>> dailies = rows(fetchAs(
                "/api/base/task-dailies?taskId=" + taskId, adminCookie));
        assertThat(dailies).hasSize(1);
        assertThat(new BigDecimal(String.valueOf(dailies.get(0).get("qty"))))
                .isEqualByComparingTo("25");
        // 非成员填日报拒 (BASE-1019): leader (负责人身份放行) 填自己 —— 非在册成员 → 1019
        assertThat(code(postAs(leaderCookie, DAILY, Map.of("taskId", taskId,
                "reportDate", date, "empId", leaderEmpId, "qty", 15))))
                .isEqualTo("BASE-1019");
        // 未来日拒 (BASE-1023): 取「下月 1 号」, 不随「本月 28 号是否已过」漂移
        assertThat(code(daily(taskId, YearMonth.now().plusMonths(1).atDay(1).toString(),
                memberEmpId, 15))).isEqualTo("BASE-1023");
        // 成员退出 → 日报再填拒 (BASE-1019)
        postAs(leaderCookie, MEMBER, Map.of("taskId", taskId, "empId", memberEmpId, "action", 2));
        assertThat(code(daily(taskId, monthDay(4), memberEmpId, 15))).isEqualTo("BASE-1019");
    }

    /** 指定负责人的任务 (身份闸用例: 让「持点但非负责人」撞域闸; V238 保底不随下发) */
    private long createTaskWithLeader(long leader) {
        String ok = postAs(pmCookie, TASK_SAVE, Map.of("projectCode", PROJECT_CODE, "baseId", baseId2,
                "dataType", "短视频分类", "unit", "条", "stage", "标注",
                "leaderEmpId", leader));
        return Long.parseLong(String.valueOf(JsonPath.parse(ok).read("$.data.id", Number.class)));
    }

    /** 单组合任务捷径 (指定组合键; V233 一任务一计价配置, 保底需要时走 setFloorQty) */
    private long createTask(String dataType, String unit) {
        String ok = postAs(pmCookie, TASK_SAVE, Map.of("projectCode", PROJECT_CODE, "baseId", baseId,
                "dataType", dataType, "unit", unit, "stage", "标注",
                "leaderEmpId", leaderEmpId));
        return Long.parseLong(String.valueOf(JsonPath.parse(ok).read("$.data.id", Number.class)));
    }

    private Map<String, Object> detailOf(long taskId) {
        String json = fetchAs("/api/base/task-view?id=" + taskId, adminCookie);
        return (Map<String, Object>) rows(json).get(0);
    }

    /** 本月 d 号 (yyyy-MM-dd; 结算与考勤造数共用月口径) */
    protected static String monthDay(int day) {
        return YearMonth.now().atDay(day).toString();
    }
}
