package com.jc.oa;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * D-auth 系统管理域**角色写端点**验收 (契约 §2: role-create / role-update / role-points /
 * role-toggle / role-delete), 逐错误码 + 点集权威载体语义 + 占用与预置护栏。
 *
 * <p>点集 (points) 以 {@code sys_field_data} 载体为权威, sys_role_menu 只做粗粒度授权索引
 * (只增不删), 故此处断言"取消勾选"必须能真回落 —— 见契约 §2 末与 §5-C。</p>
 */
public class SysadminRoleWriteTest extends SysadminTestSupport {

    @Test
    void roleCreateGuardsCodeFormatUniquenessAndParentLevel() throws Exception {
        assertThat(postJson("/api/sysadmin/role-create",
                Map.of("code", "Bad Code", "name", "坏码", "base", "employee")).path("code").asText())
                .isEqualTo("SYS-0104");
        JsonNode created = postJson("/api/sysadmin/role-create", Map.of("code", "qa_role", "name", "QA 角色",
                "base", "employee", "parent", "employee", "desc", "试验"));
        assertThat(created.path("code").asText()).isEqualTo("qa_role");
        assertThat(created.path("preset").asBoolean()).isFalse();
        assertThat(created.path("users").asInt()).isZero();
        assertThat(created.path("parent").asText()).isEqualTo("employee");
        assertThat(postJson("/api/sysadmin/role-create", Map.of("code", "qa_role", "name", "重码",
                "base", "employee")).path("code").asText()).isEqualTo("SYS-0053");
        // 一期只做单层继承: 父角色必须是预置且无父 (SYS-0017)
        assertThat(postJson("/api/sysadmin/role-create", Map.of("code", "qa_child", "name", "二级",
                "base", "employee", "parent", "qa_role")).path("code").asText()).isEqualTo("SYS-0017");
    }

    @Test
    void roleCreateAutoGeneratesMinimalUnusedKey() throws Exception {
        // R2 翻案 (oa-src 8d80a5a): 缺 code 服务端现算 role_+类内最小未占用号 —— 扫全表键,
        // 预置/自定义一视同仁占号 (预置 key 非 role_N 形态, 天然让位); 不跟名称/日期
        assertThat(postJson("/api/sysadmin/role-create",
                Map.of("name", "自动一号", "base", "employee")).path("code").asText()).isEqualTo("role_1");
        assertThat(postJson("/api/sysadmin/role-create",
                Map.of("name", "自动二号", "base", "employee")).path("code").asText()).isEqualTo("role_2");
        // 显式 role_N 同样占号; 逻辑删行 @TableLogic 不占位 → 下一发号补最小空位
        postJson("/api/sysadmin/role-create", Map.of("code", "role_3", "name", "手工三号", "base", "employee"));
        postJson("/api/sysadmin/role-delete", Map.of("code", "role_1"));
        assertThat(postJson("/api/sysadmin/role-create",
                Map.of("name", "自动补位", "base", "employee")).path("code").asText()).isEqualTo("role_1");
        // 显式传码旧轨不废: 格式/查重照旧 (并发同取撞 uk 由 DupKeyGuard 折 SYS-0053, FX4 已钉)
        assertThat(postJson("/api/sysadmin/role-create", Map.of("code", "role_2", "name", "撞号",
                "base", "employee")).path("code").asText()).isEqualTo("SYS-0053");
    }

    @Test
    void roleUpdateEditsPresetAndClearsRemark() throws Exception {
        // 预置角色可改名/描述 (契约: 仅 code 与点集受护栏, 描述非受控字段)
        JsonNode renamed = postJson("/api/sysadmin/role-update", Map.of("code", "admin", "name", "改名",
                "base", "admin", "desc", "预置可改"));
        assertThat(renamed.path("desc").asText()).isEqualTo("预置可改");
        // 改回并清空描述: sys_role.remark 真清 (NOT_NULL 陷阱回归), 终态回到 seed 原值
        assertThat(postJson("/api/sysadmin/role-update", Map.of("code", "admin", "name", "管理员",
                "base", "admin", "desc", "")).path("desc").asText()).isEmpty();
        assertThat(roleRow("admin").path("desc").asText()).isEmpty();
        assertThat(roleRow("admin").path("name").asText()).isEqualTo("管理员");
    }

    /** E2 ①: 改名与 create 对称兜名称唯一 (SYS-0011); 名称未变不受查重影响, 改成新名放行 */
    @Test
    void roleUpdateGuardsDuplicateName() throws Exception {
        postJson("/api/sysadmin/role-create", Map.of("code", "qa_dup", "name", "重名甲",
                "base", "employee", "parent", "employee"));
        assertThat(postJson("/api/sysadmin/role-update", Map.of("code", "employee", "name", "重名甲",
                "base", "employee")).path("code").asText()).isEqualTo("SYS-0011");
        // 同名重放 (只改描述) 不算撞自己
        assertThat(postJson("/api/sysadmin/role-update", Map.of("code", "qa_dup", "name", "重名甲",
                "base", "employee", "parent", "employee", "desc", "只改描述")).path("desc").asText())
                .isEqualTo("只改描述");
        assertThat(postJson("/api/sysadmin/role-update", Map.of("code", "qa_dup", "name", "重名乙",
                "base", "employee", "parent", "employee")).path("name").asText()).isEqualTo("重名乙");
    }

    @Test
    void roleUpdateRejectsSelfParentButAllowsPresetParent() throws Exception {
        postJson("/api/sysadmin/role-create", Map.of("code", "qa_up", "name", "QA 更新",
                "base", "employee", "parent", "employee", "desc", "试验"));
        // 自定义角色带同一预置父角色更新不得误报 (自指才拒)
        assertThat(postJson("/api/sysadmin/role-update", Map.of("code", "qa_up", "name", "QA 更新",
                "base", "employee", "parent", "employee", "desc", "试验")).path("name").asText())
                .isEqualTo("QA 更新");
        assertThat(postJson("/api/sysadmin/role-update", Map.of("code", "qa_up", "name", "自指",
                "base", "employee", "parent", "qa_up")).path("code").asText()).isEqualTo("SYS-0017");
    }

    @Test
    void rolePointsStoreSelfSelectedAndResolveInheritedUnion() throws Exception {
        postJson("/api/sysadmin/role-create", Map.of("code", "qa_pt", "name", "QA 点集",
                "base", "employee", "parent", "employee"));
        assertThat(postJson("/api/sysadmin/role-points", Map.of("code", "qa_pt",
                "points", List.of("menu:kb", "nope:x"))).path("code").asText()).isEqualTo("SYS-0105");
        JsonNode points = postJson("/api/sysadmin/role-points", Map.of("code", "qa_pt",
                "points", List.of("menu:kb", "page:kb", "act:kb.edit")));
        assertThat(points.path("points").size()).isEqualTo(3);
        assertThat(points.path("resolved").path("can").toString()).contains("kb.edit");
        assertThat(points.path("resolved").path("menus").toString()).contains("kb");
        // 父点并入 resolved 但 points 只存自选 (集合语义, 重放幂等); KB2 menu:kbfiles 载体 +1 (V65; 前值 34)
        // 任务中心刀 +2 (V189 给非供应商角色追加 menu:task/page:task; 前值 26)
        // 刀B V169 载体剔 flow 死键后 (前值 35); +4 薪酬考勤自助载点 (d6c114a7/V235: my-attendance/
        // confirm.self/my-payslip/slip.self 四件进 employee 载体, main fast 合入漏钉, 本刀 full 复钉, 前值 28)
        // +16 薪酬页签点 (V256, 前值 32)
        // 打卡解禁线刀② 2026-11-14: checkin.punch.self 授 employee 载体, 继承 +1 (V263 A 段 / seed §14), 48 → 49
// 薪酬设置精简刀B 切片3: V272 退役设置签 act:payroll.nav.config.settings (V256 授员工载体),
        // employee 载体 -1 (minwage/settings 两按钮点仅 finance 载体, V235), 继承 49 → 48; 同 SysadminDomainTest pa 基线
        // 需求管理刀 2026-11-19: V274 全员载体 +4 (menu:demand/page:demand/act:demand.use/act:demand.handle), 48 → 52
        // 薪资设置入口搬入刀：groups 点退役、settings 只授 finance，employee 载体 -1 → 51
        // 公司资料树刀 S3 2026-12-16: V323 employee 载体 +1 (menu:kbfiletree), 继承 51 → 52
        // 2026-12-25 V374 工作汇报顶层菜单: employee 载体 +2 (menu:workreport/page:workreport) → 54
        assertThat(points.path("inherited").size()).isEqualTo(60);
        assertThat(postJson("/api/sysadmin/role-points", Map.of("code", "qa_pt",
                "points", List.of("menu:kb", "page:kb", "act:kb.edit"))).path("points").size())
                .isEqualTo(3);
        assertThat(postJson("/api/sysadmin/role-points",
                Map.of("code", "no_such", "points", List.of())).path("code").asText())
                .isEqualTo("SYS-0107");
    }

    /** SYS-0105 逐键列出 (权限目录根治 2026-10-22): 报错附全部未知键名; 失败写库前整体拒绝零写入 */
    @Test
    void rolePointsUnknownKeysListedAllInMessage() throws Exception {
        postJson("/api/sysadmin/role-create", Map.of("code", "qa_unk", "name", "QA 未知键",
                "base", "employee"));
        // ① 单枚目录外键: 消息含该键名
        JsonNode one = postJson("/api/sysadmin/role-points", Map.of("code", "qa_unk",
                "points", List.of("menu:kb", "nope:x")));
        assertThat(one.path("code").asText()).isEqualTo("SYS-0105");
        assertThat(one.path("message").asText()).contains("nope:x");
        // ② 多枚未知键: 全部列出 (提交序, 重复键只报一次)
        JsonNode many = postJson("/api/sysadmin/role-points", Map.of("code", "qa_unk",
                "points", List.of("ghost:y", "nope:x", "menu:kb", "ghost:y")));
        assertThat(many.path("code").asText()).isEqualTo("SYS-0105");
        assertThat(many.path("message").asText()).contains("ghost:y").contains("nope:x");
        // ③ 全已知键照常通过; 前两次失败零写入 (载体未被污染)
        JsonNode ok = postJson("/api/sysadmin/role-points", Map.of("code", "qa_unk",
                "points", List.of("menu:kb", "act:kb.edit")));
        assertThat(ok.path("points").size()).isEqualTo(2);
    }

    /** 工作汇报部门范围: reportDeptIds 存在/启用校验 + 保序去重 + 缺省保留 + 取消勾选点保留配置 */
    @Test
    void rolePointsReportDeptIdsValidatePersistAndRetain() throws Exception {
        long deptId = jdbc.queryForObject(
                "select id from hros_department where serial_no = 'SEED-TECH' "
                        + "and deleted = false and status = 2", Long.class);
        postJson("/api/sysadmin/role-create", Map.of("code", "qa_dept", "name", "QA 部门角色",
                "base", "employee"));
        List<String> pts = List.of("menu:workreport", "page:workreport", "act:report.dept");
        JsonNode bad = postJson("/api/sysadmin/role-points", Map.of("code", "qa_dept", "points", pts,
                "reportDeptIds", List.of("abc", "99999999")));
        assertThat(bad.path("code").asText()).isEqualTo("SYS-0122");
        assertThat(bad.path("message").asText()).contains("abc").contains("99999999");
        JsonNode ok = postJson("/api/sysadmin/role-points", Map.of("code", "qa_dept", "points", pts,
                "reportDeptIds", List.of(String.valueOf(deptId), String.valueOf(deptId))));
        assertThat(ok.path("reportDeptIds").size()).isEqualTo(1);
        assertThat(ok.path("reportDeptIds").get(0).asText()).isEqualTo(String.valueOf(deptId));
        // 缺省 reportDeptIds = 保留既有配置
        JsonNode kept = postJson("/api/sysadmin/role-points", Map.of("code", "qa_dept", "points", pts));
        assertThat(kept.path("reportDeptIds").size()).isEqualTo(1);
        // 取消勾选权限点: 配置保留但 effective 不生效 (resolved 不含 report.dept)
        JsonNode off = postJson("/api/sysadmin/role-points", Map.of("code", "qa_dept",
                "points", List.of("menu:workreport", "page:workreport")));
        assertThat(off.path("reportDeptIds").size()).isEqualTo(1);
        assertThat(off.path("resolved").path("can").toString()).doesNotContain("report.dept");
        JsonNode on = postJson("/api/sysadmin/role-points", Map.of("code", "qa_dept", "points", pts));
        assertThat(on.path("reportDeptIds").get(0).asText()).isEqualTo(String.valueOf(deptId));
    }

    @Test
    void roleToggleAndDeleteGuardPresetAndOccupancy() throws Exception {
        postJson("/api/sysadmin/role-create", Map.of("code", "qa_del", "name", "QA 删除", "base", "employee"));
        assertThat(postJson("/api/sysadmin/role-toggle", Map.of("code", "qa_del")).path("enabled").asBoolean())
                .isFalse();
        assertThat(postJson("/api/sysadmin/role-toggle", Map.of("code", "qa_del", "enabled", true))
                .path("enabled").asBoolean()).isTrue();
        assertThat(postJson("/api/sysadmin/role-delete", Map.of("code", "admin")).path("code").asText())
                .isEqualTo("SYS-0012");

        // 挂账号占用的角色不可删 (SYS-0013); 换绑走 (一期单选, 先清后插) 后可删
        int victim = createUser("qa.victim", "占位账号", "qa_del").path("id").asInt();
        assertThat(postJson("/api/sysadmin/role-delete", Map.of("code", "qa_del")).path("code").asText())
                .isEqualTo("SYS-0013");
        postJson("/api/sysadmin/user-update", Map.of("id", victim, "name", "占位账号",
                "role", "employee", "enabled", true));
        assertThat(userRow("qa.victim").path("role").asText()).isEqualTo("employee");
        postJson("/api/sysadmin/role-delete", Map.of("code", "qa_del"));
        // 逻辑删后重读不可见, 二次删 → SYS-0107 (契约 §2 幂等语义)
        assertThat(getJson("/api/sysadmin/roles").path("roles").toString()).doesNotContain("qa_del");
        assertThat(postJson("/api/sysadmin/role-delete", Map.of("code", "qa_del")).path("code").asText())
                .isEqualTo("SYS-0107");
        // 同码重建 (uk_sys_role_key 是部分索引 WHERE NOT deleted, 逻辑删不挡)
        assertThat(postJson("/api/sysadmin/role-create", Map.of("code", "qa_del", "name", "QA 重建",
                "base", "employee")).path("name").asText()).isEqualTo("QA 重建");
    }
}
