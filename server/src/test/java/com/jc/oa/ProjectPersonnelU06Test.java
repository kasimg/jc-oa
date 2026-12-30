package com.jc.oa;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * U06 · 三组多人的必填强校验 (甲方 0924-01#10「项目负责人多选必填至少一个」· #11「商务负责人
 * 逻辑同项目负责人，且只能从项目对应客户的商务负责人里选」· 0925-01 第 2 条「项目助理候选只筛选
 * 项目助理角色」，登记行第 ④⑤ 条点名「后端 save 侧同校验，不能只前端拦」)。
 *
 * <p>前端两个表单 (F68/F69/F70) 早就按这些口径出候选，但候选过滤不是闸 —— 本类钉的是
 * {@link com.jc.oa.project.service.ProjectPersonnelGuard} 那一半：同一份判据在 create/update
 * 两个入口都跑，拒的是专属信封码 PRJ-0016~0020 + 人话文案 (HTTP 恒 200，前端表单的 err 行直接回显)。</p>
 *
 * <p>判定的触发面是<b>这一组名单这次真的在写</b> (数组键或单值键带了) —— 与 U04 定下的
 * 「键缺省 = 该组保持库里现值」同方向。所以本类既有「发了就拒」的用例，也有一条
 * {@link #absentKeysLeaveLegacyRowsAlone} 钉住「没发就不判」：否则一组人都没有的老行会被新规则
 * 锁成「连改个名称都保存不了」，那是甲方没要过的形状。同一条戒律的下一层是
 * {@link #staleStoredNamesStayEditable}：<b>库里现值也算候选</b> (前端 PeoplePicker 的 withKeep
 * 早就是这个口径)，掉出客户名单的存量名字不许把整行判成不可保存，但这次新指的人必须在名单里。</p>
 *
 * <p>判定依据是两处跨模块只读投影 (客户的 biz_owners 逗号串 + role_key 'pa' 的启用账号名单)，
 * 夹具见 {@link ProjectPersonnelFixture#personnelCustomerPool} 与
 * {@link ProjectPersonnelFixture#personnelAssistantPool}；无名账号与停用账号各补一枚对照桩 ——
 * 「说不出名字的人」和「已经停用的人」都不算候选。</p>
 */
public class ProjectPersonnelU06Test extends ProjectPersonnelFixture {

    private String poolCustomer;

    @BeforeEach
    void seedJudgementSources() {
        poolCustomer = String.valueOf(personnelCustomerPool("林川", "周颖"));
        personnelAssistantPool("孙晓");
        paUser("u06_pa_noname", "", 0);
        paUser("u06_pa_off", "停用的助理", 1);
    }

    // ---------------------------------------------------------------- ① 项目负责人必填

    @Test
    @DisplayName("负责人空数组与单值发 \"\" 都拒, 且文案是甲方那句人话不是「参数校验失败」")
    void requiredPmRejectsEmptyListAndBlankSingle() {
        String empty = postJson("/api/project/create", payload(null, "U06 空负责人", poolCustomer, arr("pms")));
        assertThat(code(empty)).isEqualTo("PRJ-0016");
        assertThat(message(empty)).isEqualTo("项目负责人必填，至少选一位");
        // 老调用方的「抹掉负责人」形态 (U04 之前允许的 pm: "") 现在同样判必填
        String legacy = insertProject("U06-PM-1", "U06 单值清空项目", 1, null);
        jdbc.update("update prj_project set pm = '沈枭雄', pms = '[\"沈枭雄\"]'::jsonb where code = ?", legacy);
        String blank = postJson("/api/project/update",
                payload(legacy, "U06 单值清空项目", "", "\"pm\":\"\","));
        assertThat(code(blank)).isEqualTo("PRJ-0016");
        assertThat(message(blank)).isEqualTo("项目负责人必填，至少选一位");
        assertThat(pmCell(legacy)).as("拒判方向不许半写: 负责人不能被抹成空").isEqualTo("沈枭雄");
    }

    @Test
    @DisplayName("0921 老行只有单值 pm (数组是空的) → 必填判定认单值兼容格, 编辑照样放行")
    void legacySingleValuePmStillPasses() {
        String code = insertProject("U06-PM-2", "U06 老行单值项目", 1, null);
        jdbc.update("update prj_project set pm = '沈枭雄' where code = ?", code);
        String json = postJson("/api/project/update",
                payload(code, "U06 老行单值项目改名", "", "\"pm\":\"沈枭雄\","));
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        assertThat(projectRow(code)).containsEntry("pm", "沈枭雄").containsEntry("name", "U06 老行单值项目改名");
    }

    // ---------------------------------------------------------------- ② 商务负责人: 必填 + 客户子集

    @Test
    @DisplayName("商务负责人空数组拒; 不在所属客户名单里的人拒且点名; 池内的两人放行且顺序照请求")
    void bizOwnersMustBeChosenFromCustomerPool() {
        String empty = postJson("/api/project/create",
                payload(null, "U06 空商务", poolCustomer, arr("pms", "沈枭雄") + arr("bizOwners")));
        assertThat(code(empty)).isEqualTo("PRJ-0017");
        assertThat(message(empty)).isEqualTo("商务负责人必填，至少选一位");

        String outside = postJson("/api/project/create", payload(null, "U06 冒名商务", poolCustomer,
                arr("pms", "沈枭雄") + arr("bizOwners", "林川", "随手指的人")));
        assertThat(code(outside)).isEqualTo("PRJ-0019");
        assertThat(message(outside))
                .as("文案要说清是哪个人不在名单里")
                .isEqualTo("商务负责人只能从所属客户的商务负责人里选（随手指的人 不在候选名单里）");

        String ok = postJson("/api/project/create", payload(null, "U06 池内商务", poolCustomer,
                arr("pms", "沈枭雄") + arr("bizOwners", "周颖", "林川")));
        assertThat(code(ok)).isEqualTo("OK");
        // 池子只管「能不能选」，不管「按什么顺序选」；兼容格仍由首位派生
        assertThat(read(ok, "$.data.bizOwners", List.class)).containsExactly("周颖", "林川");
        assertThat(read(ok, "$.data.bizOwner", String.class)).isEqualTo("周颖");
    }

    @Test
    @DisplayName("不给绕行留口: 空名单客户被客户域闸掐死 (V178+CUS-0011, 「客户没商务」不可达), 没选客户 → 指路先选客户")
    void unresolvablePoolIsNotACircumventRoute() {
        // V178 闸 + 客户域 CUS-0011 双侧必填后, 「客户没配商务」的客户建不出来 —— 空池入口被掐死
        String emptyOwners = postJson("/api/customer/save",
                "{\"code\":\"U06-NOOWNER\",\"name\":\"U06 空名单客户\",\"owners\":[]}");
        assertThat(code(emptyOwners)).as("客户域必填闸: 空名单保存拒 (Bean Validation 档)").isEqualTo("COMMON-0001");

        String noCustomer = postJson("/api/project/create", payload(null, "U06 没选客户", "",
                arr("pms", "沈枭雄") + arr("bizOwners", "林川")));
        assertThat(code(noCustomer)).isEqualTo("PRJ-0018");
        assertThat(message(noCustomer)).isEqualTo("商务负责人只能从所属客户的商务负责人里选 —— 请先选择所属客户");
    }

    @Test
    @DisplayName("存量现值也是候选 (与前端 withKeep 同口径): 客户名单后来换了人 (V178 后名单只会换不会空), 原样保存放行、新指的人照样拒")
    void staleStoredNamesStayEditable() {
        String created = postJson("/api/project/create", payload(null, "U06 存量商务", poolCustomer,
                arr("pms", "沈枭雄") + arr("bizOwners", "林川")));
        String code = read(created, "$.data.id", String.class);
        // 客户侧的商务名单后来换了人 (V178+CUS-0011 后名单不会空, 「掉出候选」由换人触发)
        personnelCustomerPool("王五");
        assertThat(code(postJson("/api/project/update",
                payload(code, "U06 存量商务改名", poolCustomer, arr("bizOwners", "林川")))))
                .as("只改原值的保存不许被新规则锁死 (否则这行连名称都改不动)").isEqualTo("OK");
        String added = postJson("/api/project/update",
                payload(code, "U06 存量商务改名", poolCustomer, arr("bizOwners", "林川", "新指的人")));
        assertThat(code(added)).as("存量放行不等于闸门开: 新加的人必须落在客户名单里 (换人后走不在名单分支)").isEqualTo("PRJ-0019");
        assertThat(message(added)).contains("商务负责人");
        assertThat(projectRow(code)).as("被拒的那次不许把新面孔留在行上")
                .containsEntry("bizOwners", List.of("林川"));
    }

    // ---------------------------------------------------------------- ③ 项目助理: 只认 pa 角色的启用有名账号
    @Test
    @DisplayName("助理候选 = role_key 'pa' 的启用有名账号; 非 pa / 停用 / 无名三种都拒, 空数组放行 (非必填)")
    void assistantsMustBeEnabledNamedPaAccounts() {
        String notPa = postJson("/api/project/create", payload(null, "U06 假助理", poolCustomer,
                arr("pms", "沈枭雄") + arr("bizOwners", "林川") + arr("assistants", "孙晓", "普通员工")));
        assertThat(code(notPa)).isEqualTo("PRJ-0020");
        assertThat(message(notPa))
                .isEqualTo("项目助理只能从「项目助理」角色的启用账号里选（普通员工 不在候选名单里）");
        assertThat(code(postJson("/api/project/create", payload(null, "U06 停用助理", poolCustomer,
                arr("pms", "沈枭雄") + arr("bizOwners", "林川") + arr("assistants", "停用的助理")))))
                .as("停用账号不算候选 (给离职的人挂助理名不该一直过校验)").isEqualTo("PRJ-0020");
        assertThat(code(postJson("/api/project/create", payload(null, "U06 无名助理", poolCustomer,
                arr("pms", "沈枭雄") + arr("bizOwners", "林川") + arr("assistants", "u06_pa_noname")))))
                .as("无显示名的账号发 username 也只算「不是候选」").isEqualTo("PRJ-0020");

        String ok = postJson("/api/project/create", payload(null, "U06 真助理", poolCustomer,
                arr("pms", "沈枭雄") + arr("bizOwners", "林川") + arr("assistants", "孙晓")));
        assertThat(code(ok)).isEqualTo("OK");
        assertThat(read(ok, "$.data.assistants", List.class)).containsExactly("孙晓");
        String optional = postJson("/api/project/create", payload(null, "U06 不带助理", poolCustomer,
                arr("pms", "沈枭雄") + arr("bizOwners", "林川") + arr("assistants")));
        assertThat(code(optional)).as("助理不是必填组, 空数组就是「这次不选助理」").isEqualTo("OK");
    }

    // ---------------------------------------------------------------- ④ 键缺省不判 + 拒绝不落半个写

    @Test
    @DisplayName("三组键都不发 = 这次不写名单 → 老行照样改得动名称 (新规则不锁死老报文; V178 后行恒带闸兜底名单)")
    void absentKeysLeaveLegacyRowsAlone() {
        String code = insertProject("U06-LEG-1", "U06 无名单老行", 1, null);
        assertThat(projectRow(code)).containsEntry("pms", List.of("管理员"))
                .containsEntry("bizOwners", List.of("管理员"));
        String json = postJson("/api/project/update", payload(code, "U06 无名单老行改名", "", ""));
        assertThat(read(json, "$.code", String.class)).as("必填判定只管「这次真的在写的那一组」").isEqualTo("OK");
        assertThat(projectRow(code)).containsEntry("name", "U06 无名单老行改名").containsEntry("pms", List.of("管理员"));
    }

    @Test
    @DisplayName("校验挂在 create/update 两个入口: 被拒的那次一行都不落 (创建不留档、维护不动名单也不补留痕)")
    void rejectedWritesLeaveNothingBehind() {
        int before = count("prj_project");
        assertThat(code(postJson("/api/project/create", payload(null, "U06 拒创建", poolCustomer,
                arr("pms", "沈枭雄") + arr("bizOwners", "不在池里的人"))))).isEqualTo("PRJ-0019");
        assertThat(count("prj_project")).as("拒判发生在 insert 之前, 库里不许多出半条项目").isEqualTo(before);

        String created = postJson("/api/project/create", payload(null, "U06 拒维护", poolCustomer,
                arr("pms", "沈枭雄") + arr("bizOwners", "林川")));
        String code = read(created, "$.data.id", String.class);
        int logsBefore = logCount(code);
        assertThat(code(postJson("/api/project/update",
                payload(code, "U06 拒维护", poolCustomer, arr("bizOwners", "不在池里的人")))))
                .isEqualTo("PRJ-0019");
        assertThat(logCount(code)).as("被拒的这次不许补一条「维护项目信息」留痕").isEqualTo(logsBefore);
        assertThat(projectRow(code)).containsEntry("bizOwners", List.of("林川"));
    }

    // ---------------------------------------------------------------- 夹具

    /** 前端 ProjNewModal/ProjEditDrawer 的载荷形状; lists 段 = 「这次真的在写的那几组」的键原文 */
    private static String payload(String id, String name, String customer, String lists) {
        return "{\"name\":\"" + name + "\"," + (id == null ? "" : "\"id\":\"" + id + "\",")
                + "\"customer\":\"" + customer + "\"," + lists
                + "\"started\":\"2026-09-01\",\"deadline\":\"\",\"accuracy\":\"\",\"insiders\":0,"
                + "\"stages\":[],\"tags\":[],\"pricing\":[]}";
    }

    /** "key":[...], 片段; 不传 names 就是空数组 —— 要判「这次一位都不选」那条路用的正是这个形状 */
    private static String arr(String key, String... names) {
        StringBuilder sb = new StringBuilder("\"").append(key).append("\":[");
        for (int i = 0; i < names.length; i++) {
            sb.append(i == 0 ? "\"" : ",\"").append(names[i]).append('"');
        }
        return sb.append("],").toString();
    }

    /** pa 角色的对照桩 (无名 / 停用各一枚): 判据在 SQL 谓词里, 桩就按那两条建 */
    private void paUser(String username, String nickname, int status) {
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = 'pa'", Long.class);
        jdbc.update("delete from sys_user_role where user_id in"
                + " (select id from sys_user where username = ?)", username);
        jdbc.update("delete from sys_user where username = ?", username);
        jdbc.update("insert into sys_user (username, nickname, password, user_type, status)"
                + " values (?, ?, 'u06-pa-placeholder', 0, ?)", username, nickname, status);
        jdbc.update("insert into sys_user_role (user_id, role_id) select id, ? from sys_user where username = ?",
                roleId, username);
    }

    private String pmCell(String code) {
        return jdbc.queryForObject("select pm from prj_project where code = ?", String.class, code);
    }

    private int count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }


    private static String message(String json) {
        return read(json, "$.message", String.class);
    }

    private int logCount(String code) {
        return jdbc.queryForObject("select count(*) from prj_change_log c"
                + " join prj_project p on p.id = c.project_id where p.code = ?", Integer.class, code);
    }
}
