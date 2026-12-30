package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 段 B 实体候选窄端点权限钉 (候选窄端点刀): 普通员工档账号 (无任何特权角色) 调
 * /api/approval/{project,coaccount}/candidates 拿到非空候选 —— 表单候选不等于数据权限
 * (coAccounts 主档读键 finance 档、projects 主档 scope=mine, 都不是表单选择器的候选口径)。
 * 行只含 id+name 两键; 项目候选不含已终止档; 公司账户 name 脱敏尾号不含完整账号。
 * 维表桩 FLOW 段自插同 ApprovalCtrlNewTypesFlowTest 口径, AfterEach 清。
 */
class ApprovalEntityCandidatesGateTest extends PersonnelFlowTestSupport {

    private static final String STAFF_USER = "approval_candidates_staff";
    private static final String PRJ_CODE = "FLOW-PRJ-CAND";
    private static final long COA_ID = 9101L;

    @BeforeEach
    void seedRefRows() {
        jdbc.update("delete from prj_project where code in (?, ?)", PRJ_CODE, "FLOW-PRJ-CAND-DEAD");
        jdbc.update("""
                insert into cus_customer (id, name, code, status, biz_owners, biz_owner)
                OVERRIDING SYSTEM VALUE values (9199, 'AR兜底客户', 'AR-C9199', 0, '管理员', '管理员')
                on conflict (id) do nothing
                """);
        jdbc.update("""
                insert into prj_project (code, name, start_on, status, customer_id, pm, pms,
                    biz_owners, biz_owner, created_by, created_at, updated_at)
                values (?, '候选冒烟项目', current_date, 1, 9199, '冒烟', '["冒烟"]'::jsonb,
                    '["冒烟"]'::jsonb, '冒烟', 1, now(), now())
                """, PRJ_CODE);
        jdbc.update("""
                insert into prj_project (code, name, start_on, status, customer_id, pm, pms,
                    biz_owners, biz_owner, created_by, created_at, updated_at)
                values ('FLOW-PRJ-CAND-DEAD', '已终止项目', current_date, 6, 9199, '冒烟',
                    '["冒烟"]'::jsonb, '["冒烟"]'::jsonb, '冒烟', 1, now(), now())
                """);
        jdbc.update("delete from co_account where id between 9100 and 9199");
        jdbc.update("""
                insert into co_account (id, payer, bank, acct_no, kind, created_by, created_at, updated_at)
                OVERRIDING SYSTEM VALUE
                values (9101, '镇江嘉创', '工商银行', '1101 0000 2231', 1, 1, now(), now())
                """);
        // 普通员工档账号: 建号不挂 admin 基线 (对照面 —— SMOKE_USER 是 grantAdminRole 的冒烟档)
        ensureUser(STAFF_USER, "候选冒烟员工", "CandidatesStaff123");
        authSession(STAFF_USER, "CandidatesStaff123");
    }

    @AfterEach
    void cleanCandidates() {
        jdbc.update("delete from prj_project where code in (?, ?)", PRJ_CODE, "FLOW-PRJ-CAND-DEAD");
        jdbc.update("delete from co_account where id between 9100 and 9199");
    }

    @Test
    @DisplayName("项目候选: 普通员工档登录即可读, 行只 id+name, 不含已终止档")
    void projectCandidatesReadableByStaff() {
        String body = get("/api/approval/project/candidates");
        assertThat(code(body)).isEqualTo("OK");
        assertThat(body).contains("候选冒烟项目").doesNotContain("已终止项目");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) JsonPathRead.rowsOf(body);
        assertThat(rows).isNotEmpty();
        assertThat(rows.stream().map(r -> r.keySet())).allSatisfy(
                keys -> assertThat(keys).containsExactlyInAnyOrder("id", "name"));
        assertThat(rows.stream().map(r -> r.get("id"))).contains(PRJ_CODE);
    }

    @Test
    @DisplayName("公司账户候选: 普通员工档登录即可读, name 脱敏尾号不含完整账号")
    void coAccountCandidatesMaskedForStaff() {
        String body = get("/api/approval/coaccount/candidates");
        assertThat(code(body)).isEqualTo("OK");
        // 候选非空 + name 是脱敏识别形态 (主体·银行·尾号); 完整账号明文不出现在响应
        assertThat(body).contains("镇江嘉创·工商银行·尾号2231");
        assertThat(body).doesNotContain("1101 0000 2231");
    }

    /** $.data.rows 窄取 (只在本测试用, 不污染基座) */
    private static final class JsonPathRead {
        private static Object rowsOf(String body) {
            return JsonPath.read(body, "$.data.rows");
        }
    }
}
