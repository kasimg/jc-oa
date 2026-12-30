package com.jc.oa.permission;

import com.jc.oa.common.permission.PermissionPolicy;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 上线线 L15 · 五角色 × 本线新接写端点 的登记表结构守卫 (门槛②「自动化断言补齐」)。
 *
 * <p>金矩阵 {@link PermissionGoldenMatrixTest} 钉的是「端点挂哪些点」(结构层), 本类钉
 * 「上线线登记表的端点集与 policy 结构层不脱节」。</p>
 *
 * <p>沙箱口径 (2026-10-22 存量债刀): 原两枚行为矩阵法 (everyRoleEndpointCellMatchesTheRegister /
 * deniedCellReturnsForbiddenEnvelope) 随 jc-oa 域 seed 摘除 —— 它们逐格跑真写闸前要先从
 * {@code db/seed/auth.sql} 解析 admin/pm/business/finance/supplier 五角色的真实授权点集
 * (设计纪律「权限事实只有一个载体」), 而该 seed 未随骨架拷入沙箱 (server/README「冒烟与复位」,
 * git ls-files db/seed 零命中), 沙箱 Flyway-only 库里这五个基线也没有 sysadmin.role 载体行
 * (V107 只播 approval_staff), 登记表失去可比对的权威供给侧。写闸真行为 (403 信封/点判据/
 * 金额防篡改) 在沙箱由 {@code WriteGateIntegrationTest} 自带载体夹具覆盖, 不在此重复。</p>
 */
@Tag("data-safety")
class WriteGateLaunchMatrixTest {

    /** 登记表: 端点 → 五角色中应放行的基线; 未列者即应被 403 (admin 恒在, 除 msg/read 全员自助外多数只 admin) */
    private static final Map<String, List<String>> ALLOWED = allowedRegister();

    private static Map<String, List<String>> allowedRegister() {
        Map<String, List<String> > m = new LinkedHashMap<>();
        // L04 系统配置三处写链: 挂 dict 点, 五角色里仅 admin 持
        for (String a : List.of("tagSave", "payerSave", "payTimingSave")) {
            m.put("/api/system/" + a, List.of("admin"));
        }
        // L05 支出分类六端点: 挂 exp.tree/exp.map, 财务与 admin
        for (String a : List.of("tree-add", "tree-rename", "tree-remove", "hook-save")) {
            m.put("/api/exp/" + a, List.of("admin", "finance"));
        }
        for (String a : List.of("map-save", "map-remove")) {
            m.put("/api/exp/" + a, List.of("admin", "finance"));
        }
        // L06/L13 银行流水: flow-add/flow-exclude 挂 bank.import、writeoff 挂 flow.match, 均财务+admin
        for (String a : List.of("flow-add", "flow-exclude", "writeoff")) {
            m.put("/api/bank/" + a, List.of("admin", "finance"));
        }
        // L07 公司账户: coacct.edit, 财务+admin
        for (String a : List.of("save", "remove")) {
            m.put("/api/coacct/" + a, List.of("admin", "finance"));
        }
        // L08 消息单条已读: NO_GATE (bases=["*"]), 闸在「只动自己的行」, 五角色全放行
        m.put("/api/msg/read", List.of("admin", "pm", "business", "finance", "supplier"));
        // L09 结算单付款备注: bill.note, 财务+admin (PM 发起结算但不写付款备注)
        m.put("/api/settle/bill-paynote", List.of("admin", "finance"));
        // L12 补单链六端点: 撤回凭 settle.apply(PM 发起链), 成单 bill.gen 单源供应商
        // (2026-10-20 拍板 V74: bases 收 ["supplier"]+内部基线摘点, 五内部角色全 403;
        //  admin 在列 = PointGate 超管恒通的全仓戒律, 非结算特例, 修数/造数走此通路),
        // 审批/财务确认/标记结果/重付凭 finance 的 settle.finApprove/bill.confirm/settle.pay
        m.put("/api/settle/withdraw", List.of("admin", "pm"));
        m.put("/api/settle/bill-generate", List.of("admin", "supplier"));
        m.put("/api/settle/bill-approve", List.of("admin", "finance"));
        m.put("/api/settle/bill-finance-confirm", List.of("admin", "finance"));
        m.put("/api/settle/bill-mark-result", List.of("admin", "finance"));
        m.put("/api/settle/bill-repay", List.of("admin", "finance"));
        m.put("/api/settle/bill-pay-register", List.of("admin", "finance")); m.put("/api/settle/bill-export", List.of("admin", "finance")); // 登记+导出
        // L14 落盘通道: 六点任一命中即可往六个业务目录落件, 五角色各自至少凭一域业务点过闸
        m.put("/api/file/upload", List.of("admin", "pm", "business", "finance", "supplier"));
        return Map.copyOf(m);
    }

    private final PermissionPolicy policy = new PermissionPolicy();

    @Test
    @DisplayName("登记表覆盖 25 枚 L04–L13 新接/新设闸写端点, 且每枚都在 policy 有格")
    void registerCoversAllLaunchEndpoints() {
        assertThatCell(ALLOWED.size() == 25, "登记表应有 25 枚端点, 实际 " + ALLOWED.size());
        for (String path : ALLOWED.keySet()) {
            assertThatPath(path);
        }
    }

    // ---- 极简断言帮手 (无 Spring/无 assertj 上下文依赖, 保持纯单测) ----
    private void assertThatPath(String path) {
        if (policy.writeAcl().get(path) == null) {
            throw new AssertionError("端点 " + path + " 不在 policy.writeAcl, 登记表与结构层脱节");
        }
    }

    private static void assertThatCell(boolean ok, String message) {
        if (!ok) {
            throw new AssertionError(message);
        }
    }
}
