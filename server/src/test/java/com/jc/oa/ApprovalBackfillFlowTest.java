package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

/**
 * 历史补录集成钉 (企微审批导入试点 v1 · D4 / V277): admin 补录按原申请人 + 原发起时间落库,
 * 批次标记入库; 缺三件套拒 APR-1145。权限闸 (非 admin 403) 的冒烟登记在
 * server/tests/smoke.mjs「审批历史补录闸」段。
 */
class ApprovalBackfillFlowTest extends PersonnelApprovalTestSupport {

    @Test
    @DisplayName("BF01 补录: 原申请人/原发起时间/批次标记落库")
    void backfillKeepsApplicantTimeAndBatch() {
        long applicant = idOf("select id from sys_user where username = 'seed_apr02'");
        long formId = Long.parseLong(dataValue(post("/api/approval/form/backfill",
                backfillBody(applicant, "2024-03-05T09:30", "wecom-pilot-v1")), "form.id"));
        assertThat(jdbc.queryForObject(
                "select applicant_user_id from hros_approval_form where id = ?",
                Long.class, formId)).isEqualTo(applicant);
        assertThat(jdbc.queryForObject(
                "select to_char(created_at at time zone 'Asia/Shanghai', 'YYYY-MM-DD HH24:MI') "
                        + "from hros_approval_form where id = ?", String.class, formId))
                .isEqualTo("2024-03-05 09:30");
        assertThat(jdbc.queryForObject(
                "select import_batch from hros_approval_form where id = ?", String.class, formId))
                .isEqualTo("wecom-pilot-v1");
    }

    @Test
    @DisplayName("BF02 补录闸: 缺原发起时间拒 APR-1145")
    void backfillWithoutTimeRejected() {
        long applicant = idOf("select id from sys_user where username = 'seed_apr02'");
        assertThat(code(post("/api/approval/form/backfill",
                backfillBody(applicant, null, "wecom-pilot-v1")))).isEqualTo("APR-1145");
    }

    @Test
    @DisplayName("BF03 全局列表: admin all=true 含补录单; 无角色账号拒 APR-1147")
    void adminAllListAndNonAdminRejected() {
        long applicant = idOf("select id from sys_user where username = 'seed_apr02'");
        long formId = Long.parseLong(dataValue(post("/api/approval/form/backfill",
                backfillBody(applicant, "2024-03-06T10:00", "wecom-pilot-v1")), "form.id"));
        List<Map<String, Object>> rows = rows(get("/api/approval/mine?all=true&size=100"));
        assertThat(rows).anySatisfy(row -> assertThat(String.valueOf(row.get("id")))
                .isEqualTo(String.valueOf(formId)));
        ensureUser("pilot_no_role", "试点无角色", "NoRole123");
        String session = loginSession("pilot_no_role", "NoRole123");
        ResponseEntity<String> resp = rest.exchange("/api/approval/mine?all=true&size=1",
                HttpMethod.GET, new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(code(resp.getBody())).isEqualTo("APR-1147");
    }

    private Map<String, Object> backfillBody(long applicant, String applyTime, String batch) {
        Map<String, Object> body = new HashMap<>();
        body.put("formType", 1);
        body.put("reason", "企微历史补录集成测试");
        body.put("startDate", "2024-03-05");
        body.put("approverUserIds", List.of(String.valueOf(seedApproverId())));
        body.put("applicantUserId", String.valueOf(applicant));
        if (applyTime != null) {
            body.put("applyTime", applyTime);
        }
        body.put("importBatch", batch);
        return body;
    }
}