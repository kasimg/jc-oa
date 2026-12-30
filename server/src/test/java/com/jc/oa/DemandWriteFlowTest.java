package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 需求管理写侧状态机 (切片3): 六条合法迁移 × 当事人 × 流水 × 通知 / 编辑锁 / 终态锁 /
 * 代操作 (改派/强制完成/代录) / 留言 / 写闸 403。
 *
 * <p>每次成功迁移 demand_log 恰一行; 非法操作状态与流水零变化 (assertUnchanged);
 * 通知只看 sys_message 落库行 (受众/跳转/正文)。边界穷举与单号并发见 DemandEdgeFlowTest。</p>
 */
class DemandWriteFlowTest extends DemandTestSupport {

    @Test
    @DisplayName("提交: 状态 0 + 单号形状 + submit 流水恰一行 + 通知受理人 (跳详情)")
    void submitCreatesRootWithCodeLogAndNotice() {
        String created = create(subCookie, "首个需求", handlerId);
        assertThat(code(created)).isEqualTo("OK");
        long id = idOf(created);
        String demandCode = dataValue(created, "code");
        assertThat(demandCode).matches("XQ-\\d{8}-\\d{3}");
        assertThat(statusOf(id)).isZero();
        assertThat(dataValue(created, "submitterName")).isEqualTo(SUB_NAME);
        assertThat(dataValue(created, "handlerName")).isEqualTo(HAND_NAME);
        assertThat(logActions(id)).containsExactly("submit");

        Map<String, Object> msg = messageOf(handlerId, "demand_submitted");
        assertThat(String.valueOf(msg.get("content"))).contains("首个需求").contains(demandCode);
        assertThat(msg.get("jump_url")).isEqualTo("/demand/" + id);
    }

    @Test
    @DisplayName("受理: 0→1 accepted_at/流水/通知提交人; 非受理人 1001, 重复受理 1002 且零变化")
    void acceptFlowAndPartyGate() {
        long id = idOf(create(subCookie, "受理流程", handlerId));
        String accepted = postAs(handlerCookie, ACCEPT, Map.of("id", String.valueOf(id)));
        assertThat(code(accepted)).isEqualTo("OK");
        assertThat(statusOf(id)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select accepted_at is not null from demand_main where id = ?", Boolean.class, id)).isTrue();
        assertThat(logActions(id)).containsExactly("submit", "accept");
        assertThat(String.valueOf(messageOf(subId, "demand_accepted").get("content")))
                .contains("受理流程").contains(HAND_NAME);

        long other = idOf(create(subCookie, "他人受理", handlerId));
        assertThat(code(postAs(outCookie, ACCEPT, Map.of("id", String.valueOf(other)))))
                .isEqualTo("DEMAND-1001");
        assertUnchanged(other, 0, 1);

        assertThat(code(postAs(handlerCookie, ACCEPT, Map.of("id", String.valueOf(id)))))
                .isEqualTo("DEMAND-1002");
        assertUnchanged(id, 1, 2);
    }

    @Test
    @DisplayName("完成+验收: 1→2→3 工作量/处理说明/四维评分/综合分落库, 流水恰四行, 双方通知")
    void finishAndVerifyFlow() {
        long id = idOf(create(subCookie, "全流程需求", handlerId));
        postAs(handlerCookie, ACCEPT, Map.of("id", String.valueOf(id)));
        String finished = postAs(handlerCookie, FINISH,
                Map.of("id", String.valueOf(id), "handleNote", "已按要求处理", "workload", 2));
        assertThat(code(finished)).isEqualTo("OK");
        assertThat(statusOf(id)).isEqualTo(2);
        assertThat(dataValue(finished, "workloadText")).isEqualTo("中");
        assertThat(detailRow(detail(subCookie, id)).get("handleNote")).isEqualTo("已按要求处理");
        assertThat(String.valueOf(messageOf(subId, "demand_finished").get("content")))
                .contains("全流程需求");

        String verified = postAs(subCookie, VERIFY, Map.of("id", String.valueOf(id),
                "ratingSpeed", 4, "ratingProfessional", 5, "ratingCommunication", 4,
                "ratingOverall", 5, "acceptNote", "总体满意"));
        assertThat(code(verified)).isEqualTo("OK");
        assertThat(statusOf(id)).isEqualTo(3);
        assertThat(detailRow(detail(subCookie, id)).get("ratingAvg")).isEqualTo("4.5");
        assertThat(jdbc.queryForObject(
                "select verified_at is not null and closed_at is not null from demand_main where id = ?",
                Boolean.class, id)).isTrue();
        assertThat(logActions(id)).containsExactly("submit", "accept", "finish", "verify");
        assertThat(String.valueOf(messageOf(handlerId, "demand_verified").get("content")))
                .contains("已验收通过需求").contains(SUB_NAME);

        assertThat(code(postAs(subCookie, VERIFY, Map.of("id", String.valueOf(id),
                "ratingSpeed", 3, "ratingProfessional", 3, "ratingCommunication", 3,
                "ratingOverall", 3)))).isEqualTo("DEMAND-1010");
        assertUnchanged(id, 3, 4);
    }

    @Test
    @DisplayName("退回: 2→1 理由落库并通知受理人, 重新完成/验收可继续")
    void returnFlow() {
        long id = idOf(create(subCookie, "退回需求", handlerId));
        postAs(handlerCookie, ACCEPT, Map.of("id", String.valueOf(id)));
        postAs(handlerCookie, FINISH,
                Map.of("id", String.valueOf(id), "handleNote", "第一版", "workload", 1));
        String returned = postAs(subCookie, RETURN,
                Map.of("id", String.valueOf(id), "reason", "缺少导出附件"));
        assertThat(code(returned)).isEqualTo("OK");
        assertThat(statusOf(id)).isEqualTo(1);
        assertThat(detailRow(detail(subCookie, id)).get("closeReason")).isEqualTo("缺少导出附件");
        assertThat(String.valueOf(messageOf(handlerId, "demand_returned").get("content")))
                .contains("缺少导出附件");

        postAs(handlerCookie, FINISH,
                Map.of("id", String.valueOf(id), "handleNote", "补附件版", "workload", 2));
        postAs(subCookie, VERIFY, Map.of("id", String.valueOf(id),
                "ratingSpeed", 5, "ratingProfessional", 5, "ratingCommunication", 5, "ratingOverall", 5));
        assertThat(statusOf(id)).isEqualTo(3);
        assertThat(logActions(id)).containsExactly("submit", "accept", "finish", "return", "finish",
                "verify");
    }

    @Test
    @DisplayName("驳回 0→4 / 撤回 0→5 (理由必填) + 终态锁定: 再操作/留言一律 1010")
    void rejectCancelAndTerminalLock() {
        long rejected = idOf(create(subCookie, "驳回需求", handlerId));
        assertThat(code(postAs(handlerCookie, REJECT,
                Map.of("id", String.valueOf(rejected), "reason", "不在受理范围")))).isEqualTo("OK");
        assertThat(statusOf(rejected)).isEqualTo(4);
        assertThat(String.valueOf(messageOf(subId, "demand_rejected").get("content")))
                .contains("不在受理范围");
        int rejectedLogs = logCount(rejected);

        long cancelled = idOf(create(subCookie, "撤回需求", handlerId));
        assertThat(code(postAs(subCookie, CANCEL,
                Map.of("id", String.valueOf(cancelled), "reason", "需求作废")))).isEqualTo("OK");
        assertThat(statusOf(cancelled)).isEqualTo(5);
        int cancelledLogs = logCount(cancelled);

        assertThat(code(postAs(handlerCookie, ACCEPT, Map.of("id", String.valueOf(rejected)))))
                .isEqualTo("DEMAND-1010");
        assertThat(code(postAs(subCookie, COMMENT,
                Map.of("id", String.valueOf(rejected), "content", "还能补吗")))).isEqualTo("DEMAND-1010");
        assertThat(code(postAs(subCookie, EDIT, editBody(rejected, "终态编辑"))))
                .isEqualTo("DEMAND-1010");
        assertUnchanged(rejected, 4, rejectedLogs);
        assertUnchanged(cancelled, 5, cancelledLogs);
    }

    @Test
    @DisplayName("编辑: 待受理期提交人可改 (edit 流水), 非提交人 1002, 受理后 1003")
    void editOnlyPendingBySubmitter() {
        long id = idOf(create(subCookie, "待编辑需求", handlerId));
        String edited = postAs(subCookie, EDIT, editBody(id, "改后的标题"));
        assertThat(code(edited)).isEqualTo("OK");
        assertThat(dataValue(edited, "title")).isEqualTo("改后的标题");
        assertThat(logActions(id)).containsExactly("submit", "edit");

        assertThat(code(postAs(handlerCookie, EDIT, editBody(id, "越权编辑")))).isEqualTo("DEMAND-1002");
        assertThat(logActions(id)).containsExactly("submit", "edit");

        postAs(handlerCookie, ACCEPT, Map.of("id", String.valueOf(id)));
        assertThat(code(postAs(subCookie, EDIT, editBody(id, "受理后编辑")))).isEqualTo("DEMAND-1003");
        assertUnchanged(id, 1, 3);
    }

    @Test
    @DisplayName("强制完成: admin 2→3 理由必填, 评分列全空 (不代填评价), 通知提交人; 非管理点 403")
    void forceFinishKeepsRatingsEmpty() {
        long id = idOf(create(subCookie, "强制完成需求", handlerId));
        postAs(handlerCookie, ACCEPT, Map.of("id", String.valueOf(id)));
        postAs(handlerCookie, FINISH,
                Map.of("id", String.valueOf(id), "handleNote", "做完", "workload", 2));

        assertThat(postStatus(subCookie, FORCE_FINISH,
                Map.of("id", String.valueOf(id), "reason", "越权"))).isEqualTo(403);
        assertThat(code(postAs(mgrCookie, FORCE_FINISH,
                Map.of("id", String.valueOf(id), "reason", "提交人长期不验收")))).isEqualTo("OK");
        assertThat(statusOf(id)).isEqualTo(3);
        Map<String, Object> row = jdbc.queryForMap("""
                select rating_speed, rating_professional, rating_communication, rating_overall,
                       rating_avg, verified_at, closed_at
                  from demand_main where id = ?
                """, id);
        assertThat(row.get("rating_speed")).isNull();
        assertThat(row.get("rating_professional")).isNull();
        assertThat(row.get("rating_communication")).isNull();
        assertThat(row.get("rating_overall")).isNull();
        assertThat(row.get("rating_avg")).isNull();
        assertThat(row.get("verified_at")).isNull();
        assertThat(row.get("closed_at")).isNotNull();
        assertThat(jdbc.queryForObject("""
                select admin_override from demand_log where demand_id = ? and action = 'force_finish'
                """, Boolean.class, id)).isTrue();
        assertThat(String.valueOf(messageOf(subId, "demand_verified").get("content")))
                .contains("需求管理员");
    }

    @Test
    @DisplayName("改派: 待受理期 admin 换人 (admin_override 流水) 通知新受理人; 受理后 1002, 非管理点 403")
    void reassignOnlyPendingByManager() {
        long id = idOf(create(subCookie, "改派需求", handlerId));
        assertThat(postStatus(subCookie, REASSIGN,
                Map.of("id", String.valueOf(id), "handlerId", String.valueOf(outId)))).isEqualTo(403);
        assertThat(code(postAs(mgrCookie, REASSIGN,
                Map.of("id", String.valueOf(id), "handlerId", String.valueOf(outId))))).isEqualTo("OK");
        assertThat(jdbc.queryForObject(
                "select handler_user_id from demand_main where id = ?", Long.class, id)).isEqualTo(outId);
        assertThat(jdbc.queryForObject(
                "select admin_override from demand_log where demand_id = ? and action = 'reassign'",
                Boolean.class, id)).isTrue();
        assertThat(String.valueOf(messageOf(outId, "demand_reassigned").get("content")))
                .contains("改派需求");

        assertThat(code(postAs(mgrCookie, REASSIGN,
                Map.of("id", String.valueOf(id), "handlerId", "999999")))).isEqualTo("DEMAND-1009");
        postAs(outCookie, ACCEPT, Map.of("id", String.valueOf(id)));
        assertThat(code(postAs(mgrCookie, REASSIGN,
                Map.of("id", String.valueOf(id), "handlerId", String.valueOf(handlerId)))))
                .isEqualTo("DEMAND-1002");
    }

    @Test
    @DisplayName("代录: admin 指定提交人+受理人, proxy=true, proxy_create 流水, 通知受理人; 非管理点 403")
    void proxyCreateByManager() {
        Map<String, Object> body = baseBody("代录需求");
        body.put("submitterId", String.valueOf(outId));
        body.put("handlerId", String.valueOf(handlerId));
        assertThat(postStatus(subCookie, PROXY_CREATE, body)).isEqualTo(403);
        String created = postAs(mgrCookie, PROXY_CREATE, body);
        assertThat(code(created)).isEqualTo("OK");
        long id = idOf(created);
        assertThat(dataValue(created, "submitterName")).isEqualTo(OUT_NAME);
        assertThat(jdbc.queryForObject("select proxy from demand_main where id = ?", Boolean.class, id))
                .isTrue();
        assertThat(jdbc.queryForObject(
                "select admin_override from demand_log where demand_id = ? and action = 'proxy_create'",
                Boolean.class, id)).isTrue();
        assertThat(String.valueOf(messageOf(handlerId, "demand_submitted").get("content")))
                .contains("代录需求");

        Map<String, Object> bad = new LinkedHashMap<>(baseBody("坏代录"));
        bad.put("submitterId", "999999");
        bad.put("handlerId", String.valueOf(handlerId));
        assertThat(code(postAs(mgrCookie, PROXY_CREATE, bad))).isEqualTo("COMMON-0001");
    }

    @Test
    @DisplayName("留言: 当事人互留 (comment 流水+通知对方), 无关人 1002")
    void commentBetweenParticipants() {
        long id = idOf(create(subCookie, "留言流程", handlerId));
        assertThat(code(postAs(outCookie, COMMENT,
                Map.of("id", String.valueOf(id), "content", "插话")))).isEqualTo("DEMAND-1002");
        assertThat(code(postAs(subCookie, COMMENT,
                Map.of("id", String.valueOf(id), "content", "请看附件")))).isEqualTo("OK");
        assertThat(jdbc.queryForObject(
                "select content from demand_comment where demand_id = ?", String.class, id))
                .isEqualTo("请看附件");
        assertThat(logActions(id)).containsExactly("submit", "comment");
        assertThat(String.valueOf(messageOf(handlerId, "demand_commented").get("content")))
                .contains("需求提交人");
        assertThat(code(postAs(handlerCookie, COMMENT,
                Map.of("id", String.valueOf(id), "content", "收到")))).isEqualTo("OK");
        assertThat(String.valueOf(messageOf(subId, "demand_commented").get("content")))
                .contains("需求受理人");
    }

    @Test
    @DisplayName("写闸: 无点账号 403 (页面外直调也拦), 有点非当事人走业务码")
    void writeGateBlocksAccountsWithoutPoints() {
        assertThat(postStatus(noneCookie, CREATE, createBody("无点提交", handlerId))).isEqualTo(403);
        assertThat(postStatus(noneCookie, ACCEPT, Map.of("id", "1"))).isEqualTo(403);
        long id = idOf(create(subCookie, "闸门需求", handlerId));
        assertThat(code(postAs(outCookie, ACCEPT, Map.of("id", String.valueOf(id)))))
                .isEqualTo("DEMAND-1001");
    }
}