package com.jc.oa;

import com.jc.oa.reim.dto.ReimbursementsReadResult;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 报销读契约测试 (D-reim 契约 §1) —— bootstrap reimbursements 键逐键:
 * id=code 直出、account 昵称反查、month 由 created_at 派生、五态中文、feeType 未知回退、
 * proj/node 跨表 code 反查、payAt 直出日期、rdCat/rdProj 恒空、logs 时间正序 (A8)、
 * invFiles JSONB 直出、排序 created_at DESC。数据用 jdbc 直插造确定性档。
 */
public class ReimQueryTest extends ReimTestSupport {


    @Test
    void readShellsDeclareExactlyOneReimbursementsKey() {
        // B9b: 键集声明读壳注解 (原 contributor.tables().keySet() 随聚合退役)
        assertThat(PolicyKeyReader.keys(ReimbursementsReadResult.class)).containsExactly("reimbursements");
        assertThat(rows("reimbursements")).isInstanceOf(List.class);
    }

    @Test
    void rowKeepsCaptureShapePerKey() {
        insertProject(801, "PMU446KKY", "全链演示项目");
        // 同 code 可能已被他用例先插 (on conflict do nothing), 按 code 反查真实 id 保证外键一致
        Long pid = jdbc.queryForObject(
                "select id from prj_project where code = 'PMU446KKY' limit 1", Long.class);
        long nodeId = jdbc.queryForObject("select id from exp_node where code = 'E2-2'", Long.class);
        insertReim(701, "BXMU2K8FDR", 3, 1, "报销域冒烟账号", "标注平台测试服务器续费",
                pid, nodeId, "技术服务费", 1);
        jdbc.update("""
                update reim_reimbursement set created_at = ?::timestamptz, paid_on = DATE '2026-09-15',
                    inv_files = '[{"id":"mu2k8fd2","name":"invoice.jpg","size":204800,"type":"image/jpeg"}]'::jsonb
                where id = 701
                """, "2026-09-10 11:02:17");
        insertReimLog(701, "APPLY", "发起报销申请", "报销域冒烟账号", "2026-09-10 11:02:17");
        insertReimLog(701, "PAY", "支付成功，打款完成 · 计入项目支出", "周敏", "2026-09-15 16:32:08");

        Map<String, Object> row = reimRow("BXMU2K8FDR");
        assertThat(row).containsEntry("id", "BXMU2K8FDR").containsEntry("ver", 1)
                .containsEntry("person", "报销域冒烟账号")
                .containsEntry("dept", "财务部").containsEntry("reason", "标注平台测试服务器续费")
                .containsEntry("payNote", "技术服务费").containsEntry("feeType", "项目费用")
                .containsEntry("proj", "PMU446KKY").containsEntry("state", "已付款")
                .containsEntry("month", "2026-09").containsEntry("node", "E2-2")
                // B8b Q-C 项目显示格: 聚合行/写回读/读端点行包三处同格 (悬空回空串)
                .containsEntry("projName", "全链演示项目")
                .containsEntry("payAt", "2026-09-15");
        // B8b 行包砍 rdCat/rdProj (B9b 端点轨): 两栏随裁剪死, 不出线
        assertThat(row).doesNotContainKeys("rdCat", "rdProj");
        assertThat(row.get("amount")).isEqualTo(100);
        assertThat((List<Object>) row.get("invFiles")).containsExactly(
                invoice("mu2k8fd2", "invoice.jpg", 204800, "image/jpeg"));
        List<?> logs = (List<?>) row.get("logs");
        assertThat(logs).hasSize(2);
        assertThat((Map<String, Object>) logs.get(0)).containsEntry("who", "报销域冒烟账号")
                .containsEntry("what", "发起报销申请").containsEntry("at", "2026-09-10 11:02:17");
        assertThat((Map<String, Object>) logs.get(1)).containsEntry("who", "周敏")
                .containsEntry("what", "支付成功，打款完成 · 计入项目支出");
    }

    @Test
    void nullColsNormalizeToEmptyAndAccountLookupMissFallsBackEmpty() {
        jdbc.update("""
                insert into reim_reimbursement (id, code, user_id, person_name, amount, reason,
                    fee_type, state, invoice_count, ver)
                OVERRIDING SYSTEM VALUE values (702, 'BXMU3YPI9Q', ?, '无名氏甲', 100, '111', 2, 0, 1, 1)
                """, smokeUserId);
        Map<String, Object> row = reimRow("BXMU3YPI9Q");
        // A10: 可空文本 NULL → ""; 昵称查无账号 → ""
        assertThat(row).containsEntry("dept", "").containsEntry("payNote", "")
                .containsEntry("node", "").containsEntry("proj", "")
                .containsEntry("payAt", "")
                .containsEntry("state", "待财务审批").containsEntry("feeType", "非项目费用");
        // B8b 行包砍 account/rdCat/rdProj (B9b 端点轨): 申请人账号空账语义由写回读/logs[].acct 承载
        assertThat(row).doesNotContainKeys("account", "rdCat", "rdProj");
        assertThat((List<?>) row.get("logs")).isEmpty();
        assertThat((List<?>) row.get("invFiles")).isEmpty();
    }

    @Test
    void feeTypeResearchKept() {
        insertReim(703, "BXMUTEST01", 0, 3, SMOKE_NAME, "研发项目档", null, null, null, 1);
        assertThat(reimRow("BXMUTEST01")).containsEntry("feeType", "研发项目");
        // 原 fee_type=9 脏值回退「非项目费用」半段已删 (V179 闸: 脏值行建不出库,
        // 服务端读侧回退分支成防御性死代码, 清理随枚举接轨字典轨刀)
    }

    @Test
    void logsAscendByIdForTimelineDirectRender() {
        insertReim(705, "BXMUTEST03", 4, 2, SMOKE_NAME, "双驳回档", null, null, null, 2);
        // 按业务时序插桩 (append-only: id 序即写入序), 读侧 A8 按时间正序直渲染
        insertReimLog(705, "APPLY", "发起报销申请", SMOKE_NAME, "2026-09-14 15:30:00");
        insertReimLog(705, "REJECT", "驳回 · 第一意见", "周敏", "2026-09-15 09:42:10");
        insertReimLog(705, "REDO", "修改并重新提交（第 2 版）", SMOKE_NAME, "2026-09-15 14:08:33");
        List<?> logs = (List<?>) reimRow("BXMUTEST03").get("logs");
        assertThat(logs).hasSize(3);
        List<Object> whats = new ArrayList<>();
        List<Object> ats = new ArrayList<>();
        for (Object log : logs) {
            whats.add(((Map<?, ?>) log).get("what"));
            ats.add(((Map<?, ?>) log).get("at"));
        }
        assertThat(whats).containsExactly("发起报销申请", "驳回 · 第一意见", "修改并重新提交（第 2 版）");
        assertThat(ats).isSortedAccordingTo((a, b) -> ((String) a).compareTo((String) b));
    }

    @Test
    void rowsSortByCreatedAtDescThenIdDesc() {
        insertReim(706, "BXMUTEST04", 0, 2, SMOKE_NAME, "旧档", null, null, null, 1);
        insertReim(707, "BXMUTEST05", 0, 2, SMOKE_NAME, "新档", null, null, null, 1);
        jdbc.update("update reim_reimbursement set created_at = ?::timestamptz where id = 706",
                "2026-09-01 08:00:00");
        jdbc.update("update reim_reimbursement set created_at = ?::timestamptz where id = 707",
                "2026-09-20 08:00:00");
        List<?> rows = (List<?>) rows("reimbursements");
        List<?> ids = rows.stream().map(r -> ((Map<?, ?>) r).get("id")).toList();
        // A8: created_at DESC (列表页顶部最新), 同刻再按 id DESC
        assertThat(ids.indexOf("BXMUTEST05")).isLessThan(ids.indexOf("BXMUTEST04"));
    }

    @Test
    void amountOutAsJsonNumberIntegerOrDouble() {
        jdbc.update("""
                insert into reim_reimbursement (id, code, user_id, person_name, amount, reason,
                    fee_type, state, invoice_count, ver)
                OVERRIDING SYSTEM VALUE values (708, 'BXMUTEST06', ?, ?, 99.99, '零头档', 2, 0, 1, 1)
                """, smokeUserId, SMOKE_NAME);
        insertReim(709, "BXMUTEST07", 0);
        // outNum: 小数出 Double, 整数 (NUMERIC 100.00 去尾零) 出 Integer —— Map 承载不落 Double 字段
        assertThat(reimRow("BXMUTEST06").get("amount")).isEqualTo(99.99);
        assertThat(reimRow("BXMUTEST07").get("amount")).isEqualTo(100);
    }
}
