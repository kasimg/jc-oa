package com.jc.oa;

import com.fasterxml.jackson.databind.JsonNode;
import java.sql.Connection;
import java.sql.Statement;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * D-auth 系统管理域**读端点**验收 (契约 §1-B/§1-C/§1-D~F)。
 *
 * <p>逐键比对 mock 抓包 {@code frpc_nsftocapture_*} 的字段名与顺序: 前端双轨 hydrate 要把后端行
 * 原地塞进同一份响应式数组, 键名一错即整列渲染失灵, 故这里按抓包硬断言而非"有值即可"。</p>
 *
 * <p>写端点验收见 {@code SysadminUserWriteTest} / {@code SysadminRoleWriteTest}。</p>
 */
public class SysadminDomainTest extends SysadminTestSupport {

    @Test
    void usersEndpointMatchesCaptureShape() throws Exception {
        ensureSupplierProfile();
        JsonNode data = getJson("/api/sysadmin/users");
        JsonNode users = data.path("users");
        JsonNode first = users.get(0);
        assertThat(first.path("id").asInt()).isGreaterThan(users.get(users.size() - 1).path("id").asInt());
        for (String key : List.of("id", "username", "displayName", "role", "type", "supplierId",
                "supplierName", "phone", "email", "enabled", "locked", "lastLoginAt", "createdAt",
                "createdBy", "logs")) {
            assertThat(first.has(key)).as("users 行缺键 " + key).isTrue();
        }
        assertThat(first.path("id").isNumber()).as("id 必须是 JSON number (§5-B2)").isTrue();
        JsonNode linchuan = findBy(users, "linchuan");
        assertThat(linchuan.path("displayName").asText()).isEqualTo("林川");
        assertThat(linchuan.path("role").asText()).isEqualTo("business");
        assertThat(linchuan.path("lastLoginAt").asText()).endsWith("Z");
        assertThat(linchuan.path("logs")).isEmpty();
        assertThat(linchuan.path("type").asText()).isEqualTo("internal");
        assertThat(linchuan.path("supplierId").isNull()).as("内部账号无所属供应商").isTrue();
        assertThat(linchuan.path("supplierName").isNull()).isTrue();
        // 抓包 s0030 行 (本仓编号按档案 id 归一为 s0012, 见 auth.sql §6 E2 ②): 留痕两条 (重置密码 + 邀请建号)
        JsonNode s0012 = findBy(users, "s0012");
        assertThat(s0012.path("logs").toString()).contains("邀请建号").contains("重置密码");
        assertThat(s0012.path("createdBy").asText()).isEqualTo("管理员");
        // E2 ②: 演示供应商账号编号按本仓 supplier.sql 档案 id 归一 (SupplierMapping.account 口径)
        JsonNode guizhou = findBy(users, "s0003");
        assertThat(guizhou.path("displayName").asText()).isEqualTo("贵州言构");
        assertThat(guizhou.path("type").asText()).isEqualTo("supplier");
        assertThat(guizhou.path("supplierId").asText()).isEqualTo("S-0003");
        assertThat(guizhou.path("supplierName").asText()).isEqualTo("贵州言构");
        // 抓包旧编号 s0025~s0030 不再出现 (本仓 seed 只 12 档, 那些编号指向不存在的档案)
        for (JsonNode u : users) {
            assertThat(u.path("username").asText()).doesNotMatch("s002[5-9]|s0030");
        }
        assertSeedAprUsers(users, data);
    }

    /** hros 增钉: V106 随登录修正播种的审批域演示账号 (V107 挂 approval_staff), 钉真实落库的归属轨 */
    private void assertSeedAprUsers(JsonNode users, JsonNode data) {
        assertThat(findBy(users, "seed_apr01").path("role").asText()).isEqualTo("approval_staff");
        assertThat(data.path("roles").size()).isGreaterThanOrEqualTo(11);
        assertThat(data.path("roles").get(0).path("code").asText()).isNotEmpty();
        assertThat(data.path("roles").get(0).has("enabled")).isTrue();
    }

    /**
     * 预置角色载体/解析点数历史登记 (改 seed 授点须同步钉):
     * 前值 59 (KB2 menu:kbfiles +1 V65; 刀B V169 剔 9 个 flow 死键, 更前值 68); 任务中心刀 +2 (menu:task/page:task)
     * 打卡解禁线刀② 2026-11-14: checkin.punch.self 授全体业务角色 +1 (V263 / seed §14), 61 → 62
     * 需求管理刀 2026-11-19: V274 全员载体 +4 (menu:demand/page:demand/demand.use/demand.handle), 62 → 66
     * 数据域页签权限刀 (V309 / seed §15): business 授 7 个 act 点, 66 → 73; V320 逆流转 → 74
     * 公司资料树 S3 (V323 menu:kbfiletree) +1 → 75; V327 主数据删除 3 点 → 78; V328 商务授 settle.reject → 79;
     * 主基线 +5 → 84; V376 workreport 菜单/页两点 → 86; 经营核算各票 +10 → 96; 票 06 V421 退休旧月报两页签 → 94
     * business can: 刀B V169 flow:act 出集 (前值 20) → 需求 +2 → 21 → 数据域 +7 → 28 → V320 +1 → 29
     * → V327 +3 → 32 → V328 +1 → 33 → raw can 归一化 checkin.punch.self → 34 → 主基线 +2 → 36 → 经营核算 +5 → 41 → 票 06 退休两页签 → 39
     * business menus: 前值 24 (任务+1/需求+1) → V323 kbfiletree → 25 → 主基线 +3 → 28 → V376 workreport → 29
     * → 经营核算 inquiry/pricingHistory/operating +3 → 32
     * admin can: M2 剔两死键 (act:workflow/act:field) + 刀B V169 剔 flow 三连点后 109 act + 12 目录外键 = 121
     * (手动分配补键 asset.issue 124→125; CT5 dict.add; V74 摘 act:bill.gen); 需求管理刀 +3 → 125
     * V291 合组刀菜单点不进 can; V292 整组封账刀 act:att.archive 退役 → 124; 数据域页签 V309 +11 → 135
     * V320 逆流转 status.recycle → 136; V327 主数据删除 3 点 → 139; 2026-12-23 raw can 归一化 + 目录补点后实测 146;
     * V375 三枚 work-report 点 → 149; 主基线 +3 act → 152; 经营核算 5 act (inquiry.edit/pricingHistory.export/
     * projectForecast.edit/operating.view/operating.export) → 157; V391 settle.reject → 158;
     * 票 06 V421 退休 settle.permit 与旧月报两页签 → 155
     */
    @Test
    void rolesEndpointCarriesTreeAndResolvedUnion() throws Exception {
        JsonNode data = getJson("/api/sysadmin/roles");
        assertThat(data.path("tree").size()).isEqualTo(10); // hros 并入 (2026-10-26): 母仓 6 组 + menu:approval/my-attendance/my-requests/my-payslip 四顶级 = 10
        assertThat(data.path("tree").get(0).path("k").asText()).isEqualTo("grp:G1");
        assertThat(data.path("tree").get(0).path("group").asBoolean()).isTrue();
        assertThat(data.path("tree").get(0).path("children").get(0).has("group")).as("非目录节点不出 group 键").isFalse();
        // UI10: tree 行带 sys_menu 停用态 (seed 全启用 → 恒 true), 前端页头停用汇总吃这一格
        assertThat(data.path("tree").get(0).path("enabled").asBoolean())
                .as("目录节点 enabled 出键 (seed 全启用)").isTrue();
        assertThat(data.path("tree").get(0).path("children").get(0).path("enabled").asBoolean()).isTrue();
        assertAllTreeNodesEnabled(data);
        // B9b 终批 odirector 入角: 10 → 11 基线 (SysadminConstants.BASES, 与金矩阵 352 格同源)
        assertThat(data.path("bases").size()).isEqualTo(11);
        JsonNode roles = data.path("roles");
        assertThat(roles.size()).isGreaterThanOrEqualTo(11);
        assertThat(roles.get(0).path("code").asText()).as("行序 = 抓包序").isEqualTo("business");
        assertThat(roles.get(0).path("points").size()).isEqualTo(109);
        assertThat(roles.get(0).path("resolved").path("can").size()).isEqualTo(52);
        assertThat(roles.get(0).path("resolved").path("menus").size()).isEqualTo(33);
        JsonNode admin = role(roles, "admin");
        assertThat(admin.path("resolved").path("menus").get(0).asText()).isEqualTo("*");
        assertThat(admin.path("resolved").path("can").size()).isEqualTo(176);
        assertThat(admin.has("parent")).as("预置角色 parent 键缺席").isFalse();
        assertPaRole(roles);
        assertLegacyMenuProjection(roles);
        assertApprovalStaffRole(roles);
    }

    /** pa 继承链 (parent=employee 载体) 与投影点数 —— 本刀 checkin.punch.self 授面后 +1 */
    private void assertPaRole(JsonNode roles) {
        JsonNode pa = role(roles, "pa");
        assertThat(pa.path("parent").asText()).isEqualTo("employee");
        // 前值 inherited 32 / can 7; V256 16 个 payroll.nav act 点随 employee 载体继承进 can (V169 flow 死点出集照旧)
        // 打卡解禁线刀② 2026-11-14: checkin.punch.self 授 employee 载体, pa 继承 +1 (V263 A 段 / seed §14), 48 → 49
// 薪酬设置精简刀B 切片3: V272 退役设置签 act:payroll.nav.config.settings, employee 载体 -1, 49 → 48
        // 需求管理刀 2026-11-19: 同载体 +4 (V274), 48 → 52; can 薪酬刀 23 → 22 后再 +2 act 点 → 24 / menus +1 (menu:demand)
        // 薪资设置入口搬入刀：groups 点退役、settings 只授 finance，employee 载体 -1 → 51; can -1 → 23
        // 数据域页签权限刀 (V309 / seed §15): pa 自选载体 +act:project.tab.assistant, inherited 仍 51, can 23 → 24
        // 公司资料树刀 S3 让号 (V323 menu:kbfiletree): employee 载体 +1 → pa 继承 51 → 52
        // 2026-12-23 raw can 归一化: employee 载体 attendance.confirm.self / payroll.slip.self / checkin.punch.self 进 can, 24 → 27
        // 2026-12-25 V376: employee 载体 +2 (menu:workreport/page:workreport) → 54; 主基线 +4 → 58
        assertThat(pa.path("inherited").size()).isEqualTo(68);
        assertThat(pa.path("resolved").path("can").size()).isEqualTo(34);
        // pa 两效叠加: 任务中心刀 menu:task +1 (V189, 继承 employee 载体) + P1 投影补发 attendance (前值 12)
        // 公司资料树刀 S3: menu:kbfiletree 继承 +1 (V323), 17 → 18; V376 workreport → 19; 主基线 +3 → 22
        assertThat(pa.path("resolved").path("menus").size()).isEqualTo(24); // +2 薪酬考勤自助 menu 双键 (d6c114a7/V235, 前值 14) + 经营总览
        assertThat(pa.path("_v").asInt()).isEqualTo(1);
    }

    /** P1 修刀 (2026-10-30): 两代菜单键投影 —— gen-1 载体键补发现现 web IA 键, 增量式 (旧键仍在集内)。
     *  不投的键面逐钉: payslip/econtract/adminasset 无 gen-1 来源; personnelrel 同样无 gen-1 来源
     *  (员工关系容器 2026-11-05 并组员工管理, 该键只作运行期旧授权的投影源, 不进任何预置角色)。 */
    private void assertLegacyMenuProjection(JsonNode roles) {
        assertThat(role(roles, "hr").path("resolved").path("menus")).extracting(JsonNode::asText)
                .contains("org", "personnel", "attendance", "recruitment", "stats", "social", "payroll",
                        "approval", "hrorg", "hr", "attend", "hrtodo", "hrstat", "hrsi")
                .doesNotContain("payslip", "econtract", "adminasset", "personnelrel");
        assertThat(role(roles, "bdirector").path("resolved").path("menus")).extracting(JsonNode::asText)
                .contains("approval", "hrtodo", "org", "attendance", "recruitment", "stats", "social");
        assertThat(role(roles, "employee").path("resolved").path("menus")).extracting(JsonNode::asText)
                .contains("attendance", "payroll")
                .doesNotContain("org", "personnel", "payslip", "approval");
        // raw can 形点 (无前缀) 归一进 can: 后端写闸放行 + 前端 hasPoint 同口径, 不再出现「后端通、按钮藏」
        assertThat(role(roles, "hr").path("resolved").path("can")).extracting(JsonNode::asText)
                .contains("report.settle.view", "attendance.monthly.seal", "payrollConf.archive.edit");
        assertThat(role(roles, "employee").path("resolved").path("can")).extracting(JsonNode::asText)
                .contains("checkin.punch.self", "attendance.confirm.self", "payroll.slip.self");
        assertThat(role(roles, "supplier").path("resolved").path("can")).as("V343 供应商授结算驳回点")
                .extracting(JsonNode::asText).contains("settle.reject");
    }

    /** 全节点停用态逐钉 (覆盖 V106/V107 播种的 hros menu 叶) */
    private void assertAllTreeNodesEnabled(JsonNode data) {
        for (JsonNode node : data.path("tree")) {
            assertThat(node.path("enabled").asBoolean()).as("节点 " + node.path("k").asText()).isTrue();
        }
    }

    /** hros 增钉: V106/V107 播种的 approval_staff —— 载体点直插 (绕 SYS-0105 校验轨),
     *  menu: 点剥前缀进 menus, 无父角色 inherited 空; 基地任务点结授点刀 (auth.sql §15)
     *  授 act:basetask.member → 无父也带 1 个 can 点 */
    private void assertApprovalStaffRole(JsonNode roles) {
        JsonNode staff = role(roles, "approval_staff");
        // 前值 10 (载体行 V112/V117/V121/V157 逐刀累进 + V173 打卡点); 任务中心刀 +2 (V189); 工作汇报 +2 (V203); 基地菜单 +2 (V219 menu:base/page:base 全员载体)

        assertThat(staff.path("inherited").size()).as("无父角色 → inherited 空数组").isZero();
// 基地任务点结授点刀 (auth.sql §15) 授 act:basetask.member, 原 0 → 1; 需求管理 V274 直插载体 +2 act 点 (demand.use/handle) → 3
        // 2026-12-23 raw can 归一化: approval.form.apply/review + checkin.punch.self + attendance.confirm.self
        // + payroll.slip.self 五点进 can, 3 → 8
        assertThat(staff.path("resolved").path("can").size()).isEqualTo(15);
        assertThat(staff.path("resolved").path("can")).extracting(JsonNode::asText)
                .contains("basetask.member");
        // 任务中心 menu:task +1 (V189) / 工作汇报 menu:workreport +1 (V203) / 基地 menu:base +1 (V219); 前值 4
        // 需求管理 menu:demand +1 (V274, page:demand 同键不重计) → 8
        // 公司资料树刀 S3 2026-12-16: menu:kbfiletree +1 (V323 base<>supplier 守卫覆盖派生角色) → 9
        assertThat(staff.path("resolved").path("menus").size()).isEqualTo(14);
        assertThat(staff.path("resolved").path("menus").toString()).contains("approval");
        assertThat(staff.path("_v").asInt()).isEqualTo(1);
    }

    @Test
    void meAndBootstrapCarryPermissionContext() throws Exception {
        JsonNode data = getJson("/api/sysadmin/me");
        assertThat(data.path("user").path("mustChangePwd").asBoolean()).isFalse();
        assertThat(data.path("user").path("username").asText()).isEqualTo(TESTER);
        assertThat(data.path("user").has("mustChangePassword"))
                .as("sysadmin/me 用抓包键名 mustChangePwd (§5-B1)").isFalse();
        assertThat(data.path("role").path("code").asText()).isEqualTo("admin");
        // 同上 121 (109 act + 12 ADMIN_EXTRA_CAN; 刀B V169 剔 flow 三连点+载体 flow 死键后); 回归钉: V65/V71/CT5/V80 补键
        // 必须落在前端 can 轨, 漏补 = 公司资料上传钮 / 台账「登记修复」钮 / 字典快捷入口 / 台账「分配」钮不渲染
        // 需求管理刀 2026-11-19: admin 载体追加 demand 三 act 点, can 122 → 125; V291 合组刀菜单点退役不进 can 轨, 数字不动
        // V292 整组封账刀: act:att.archive 退役 (进 can 轨), 125 → 124
        // 数据域页签权限刀 (V309): admin 载体 +11 act 点, 124 → 135
        // V320 项目逆流转: status.recycle 授 admin → 136; V327 主数据删除 3 点 → 139
        // 2026-12-23 raw can 归一化 + 目录补点后实测 146; V375 工作汇报三枚 act 点授 admin → 149; 主基线 +3 → 152
        // V391 结算申请删除权限点授 admin → 158; 票 06 V421 退休 settle.permit 与旧月报两页签 → 155
        // V451 基地经营 ticket 01 新增 6 组粗粒度功能权限授 admin → 161
        assertThat(data.path("role").path("can").size()).isEqualTo(176);
        assertThat(data.path("role").path("can")).extracting(JsonNode::asText)
                .contains("kbfile.upload", "kbfile.deleteAny", "asset.repairClose", "dict.add", "asset.issue");
        assertThat(data.path("role").path("menus").get(0).asText()).isEqualTo("*");
        assertThat(data.path("writable").size()).isEqualTo(105); // 票 06: 摘 settlePermits
        assertThat(data.path("custVisible").asBoolean()).isTrue();
        assertThat(data.path("roleNames").size()).isGreaterThanOrEqualTo(11);
        assertThat(data.path("menuMatrix").size()).isGreaterThanOrEqualTo(11);
        JsonNode entry = getJson("/api/sysadmin/entry");
        assertThat(entry.path("portal").asBoolean()).isFalse();
        assertThat(entry.path("mainPort").isNumber() && entry.path("port").isNumber()).isTrue();
    }

    /** 集成库只跑 migration + auth.sql, 不装 supplier.sql; 补 s0003 对应档案行, 使归属解析可验 */
    private void ensureSupplierProfile() throws Exception {
        try (Connection conn = dataSource.getConnection(); Statement st = conn.createStatement()) {
            st.execute("""
                    insert into sup_supplier (id, name, team_type, overseas, category, legal_name,
                        register_country, register_address, registered_capital, founded_on,
                        revenue_share_pct, vat_rate, special_invoice, coop_agreement,
                        person_id_type, person_id_no, person_id_expiry, status, headcount)
                    OVERRIDING SYSTEM VALUE
                    values (3, '贵州言构', 1, false, '数据标注', '贵州言构', '成都市', '高新区天府三街',
                        100, DATE '2020-01-01', 30, 6, true, true, '居民身份证', 'IDNO3',
                        DATE '2030-12-31', 0, 5)
                    on conflict (id) do nothing
                    """);
        }
    }
}
