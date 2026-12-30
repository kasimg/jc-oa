package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 需求管理读侧全程 (V273/V274 切片2): 三视图裁行矩阵 / 详情当事人闸 / 逾期未验收现算
 * / 分类·状态·关键字筛选与分页 / 「全部」管理点拒。
 *
 * <p>读侧造数一律 jdbc 直插 demand_main (把读行为钉死, 不依赖写链); 写链路用例见
 * DemandWriteFlowTest / DemandEdgeFlowTest (夹具在 DemandTestSupport)。</p>
 */
class DemandFlowTest extends DemandTestSupport {

    @Test
    @DisplayName("裁行矩阵: mine 只提交人 / assigned 只受理人 / all 管理员全见 / 无关人零行")
    void listRows_scopedByViewAndRole() {
        insertDemand("DM-A", "甲需求", "甲的说明", "默认", subId, SUB_NAME, handlerId, HAND_NAME, 0, null);
        insertDemand("DM-B", "乙需求", "乙的说明", "默认", outId, OUT_NAME, handlerId, HAND_NAME, 0, null);
        insertDemand("DM-C", "丙需求", "丙的说明", "故障修复", subId, SUB_NAME, outId, OUT_NAME, 0, null);

        assertThat(codesOf(demandList(subCookie, "mine", null, null, null, 1, 20)))
                .containsExactlyInAnyOrder("DM-A", "DM-C");
        assertThat(codesOf(demandList(handlerCookie, "assigned", null, null, null, 1, 20)))
                .containsExactlyInAnyOrder("DM-A", "DM-B");
        assertThat(codesOf(demandList(outCookie, "assigned", null, null, null, 1, 20)))
                .containsExactly("DM-C");
        assertThat(codesOf(demandList(noneCookie, "mine", null, null, null, 1, 20))).isEmpty();
        assertThat(codesOf(demandList(noneCookie, "assigned", null, null, null, 1, 20))).isEmpty();
        assertThat(codesOf(demandList(mgrCookie, "all", null, null, null, 1, 20)))
                .containsExactlyInAnyOrder("DM-A", "DM-B", "DM-C");

        Map<String, Object> row = firstRow(demandList(subCookie, "mine", null, null, null, 1, 20));
        assertThat(row.get("statusText")).isEqualTo("待受理");
        assertThat(row.get("priorityText")).isEqualTo("中");
        assertThat(row.get("overdueVerify")).isEqualTo(false);
        assertThat(row.get("submitterName")).isEqualTo(SUB_NAME);
    }

    @Test
    @DisplayName("详情闸: 提交人/受理人/管理员可读, 无关人统一 COMMON-0002 (不可见 = 不存在)")
    void detailVisibleToParticipantsAndAdminOnly() {
        long id = insertDemand("DM-D", "详情需求", "详情说明", "默认",
                subId, SUB_NAME, handlerId, HAND_NAME, 0, null);
        assertThat(code(detail(subCookie, id))).isEqualTo("OK");
        assertThat(code(detail(handlerCookie, id))).isEqualTo("OK");
        assertThat(code(detail(mgrCookie, id))).isEqualTo("OK");
        assertThat(code(detail(outCookie, id))).isEqualTo("COMMON-0002");
        assertThat(code(detail(noneCookie, id))).isEqualTo("COMMON-0002");
        assertThat(code(detail(subCookie, 999999L))).isEqualTo("COMMON-0002");

        Map<String, Object> row = detailRow(detail(handlerCookie, id));
        assertThat(row.get("code")).isEqualTo("DM-D");
        assertThat(row.get("title")).isEqualTo("详情需求");
        assertThat(row.get("statusText")).isEqualTo("待受理");
        assertThat(row.get("logs")).isInstanceOf(List.class);
        assertThat((List<?>) row.get("logs")).isEmpty();
        assertThat((List<?>) row.get("comments")).isEmpty();
    }

    @Test
    @DisplayName("逾期未验收: 待验收超 7 天现算为真 (第 7 天不标), 非待验收恒 false, 不落库")
    void overdueVerifyBoundaryIsComputedAtReadTime() {
        long day7 = insertDemand("DM-T7", "第七天", null, "默认",
                subId, SUB_NAME, handlerId, HAND_NAME, 2, "6 days 23 hours");
        long day8 = insertDemand("DM-T8", "第八天", null, "默认",
                subId, SUB_NAME, handlerId, HAND_NAME, 2, "7 days 1 hour");
        insertDemand("DM-DONE", "已完成", null, "默认",
                subId, SUB_NAME, handlerId, HAND_NAME, 3, "8 days");
        insertDemand("DM-PROC", "处理中", null, "默认",
                subId, SUB_NAME, handlerId, HAND_NAME, 1, "8 days");

        Map<String, Boolean> flags = flagsOf(demandList(subCookie, "mine", null, null, null, 1, 20));
        assertThat(flags).containsEntry("DM-T7", false).containsEntry("DM-T8", true)
                .containsEntry("DM-DONE", false).containsEntry("DM-PROC", false);
        assertThat(detailRow(detail(subCookie, day8)).get("overdueVerify")).isEqualTo(true);
        assertThat(detailRow(detail(subCookie, day7)).get("overdueVerify")).isEqualTo(false);
        // 读侧现算: 库里没有任何逾期列/行
        assertThat(jdbc.queryForObject(
                "select count(*) from demand_main where status = 2", Integer.class)).isEqualTo(2);
    }

    @Test
    @DisplayName("筛选与分页: 分类/状态/关键字 (标题+说明) 逐项生效, 非法分类 DEMAND-1008")
    void filtersByCategoryStatusKeywordAndPaging() {
        insertDemand("DM-F1", "Alpha 报表", "需要导出对账数据", "默认",
                subId, SUB_NAME, handlerId, HAND_NAME, 0, null);
        insertDemand("DM-F2", "Beta 修复", "线上故障", "故障修复",
                subId, SUB_NAME, handlerId, HAND_NAME, 1, null);
        insertDemand("DM-F3", "Gamma 导出", "月度导出", "数据导出",
                subId, SUB_NAME, handlerId, HAND_NAME, 2, null);

        assertThat(codesOf(demandList(subCookie, "mine", null, "故障修复", null, 1, 20)))
                .containsExactly("DM-F2");
        assertThat(codesOf(demandList(subCookie, "mine", 0, null, null, 1, 20)))
                .containsExactly("DM-F1");
        assertThat(codesOf(demandList(subCookie, "mine", null, null, "Gamma", 1, 20)))
                .containsExactly("DM-F3");
        assertThat(codesOf(demandList(subCookie, "mine", null, null, "导出", 1, 20)))
                .containsExactlyInAnyOrder("DM-F1", "DM-F3");
        assertThat(code(demandList(subCookie, "mine", null, "不存在的分类", null, 1, 20)))
                .isEqualTo("DEMAND-1008");

        String pageOne = demandList(subCookie, "mine", null, null, null, 1, 2);
        assertThat(totalOf(pageOne)).isEqualTo(3);
        assertThat(rowsOf(pageOne)).hasSize(2);
        assertThat(rowsOf(demandList(subCookie, "mine", null, null, null, 2, 2))).hasSize(1);
    }

    @Test
    @DisplayName("全部列表: 非 admin 一律 DEMAND-1011, admin 可读; 未知 tab 参数拒")
    void allTabRequiresManagePoint() {
        insertDemand("DM-X", "全员可见需求", null, "默认",
                outId, OUT_NAME, handlerId, HAND_NAME, 0, null);
        assertThat(code(demandList(subCookie, "all", null, null, null, 1, 20)))
                .isEqualTo("DEMAND-1011");
        assertThat(code(demandList(noneCookie, "all", null, null, null, 1, 20)))
                .isEqualTo("DEMAND-1011");
        assertThat(code(demandList(mgrCookie, "all", null, null, null, 1, 20))).isEqualTo("OK");
        assertThat(codesOf(demandList(mgrCookie, "all", null, null, null, 1, 20)))
                .containsExactly("DM-X");
        assertThat(code(demandList(subCookie, "nope", null, null, null, 1, 20)))
                .isEqualTo("COMMON-0001");
    }

    @Test
    @DisplayName("详情随行: 流水时间线按 id 正序带动作文案, 留言正序, 附件 JSONB 拆包")
    void detailCarriesLogsCommentsAndAttachments() {
        long id = insertDemand("DM-TL", "时间线需求", null, "默认",
                subId, SUB_NAME, handlerId, HAND_NAME, 2, null);
        jdbc.update("""
                insert into demand_log (demand_id, action, from_status, to_status, operator_user_id,
                    operator_name, admin_override, note, created_at)
                values (?, 'submit', null, 0, ?, ?, false, null, now() - interval '3 days'),
                       (?, 'accept', 0, 1, ?, ?, false, null, now() - interval '2 days'),
                       (?, 'finish', 1, 2, ?, ?, false, '已处理完毕', now() - interval '1 day')
                """, id, subId, SUB_NAME, id, handlerId, HAND_NAME, id, handlerId, HAND_NAME);
        jdbc.update("""
                insert into demand_comment (demand_id, user_id, user_name, content, created_at)
                values (?, ?, ?, '请补充截图', now() - interval '12 hours')
                """, id, subId, SUB_NAME);
        jdbc.update("update demand_main set attachments = ?::jsonb where id = ?",
                "[{\"id\":\"7\",\"name\":\"清单.pdf\",\"size\":1024,\"type\":\"pdf\",\"path\":\"/p/a.pdf\"}]", id);

        Map<String, Object> row = detailRow(detail(subCookie, id));
        List<Map<String, Object>> logs = listOf(row, "logs");
        assertThat(logs).hasSize(3);
        assertThat(logs.get(0).get("actionText")).isEqualTo("提交");
        assertThat(logs.get(2).get("actionText")).isEqualTo("完成");
        assertThat(logs.get(2).get("note")).isEqualTo("已处理完毕");
        List<Map<String, Object>> comments = listOf(row, "comments");
        assertThat(comments).hasSize(1);
        assertThat(comments.get(0).get("userName")).isEqualTo(SUB_NAME);
        assertThat(comments.get(0).get("content")).isEqualTo("请补充截图");
        List<Map<String, Object>> attachments = listOf(row, "attachments");
        assertThat(attachments).hasSize(1);
        assertThat(attachments.get(0).get("name")).isEqualTo("清单.pdf");
        assertThat(attachments.get(0).get("size")).isEqualTo("1024");
        assertThat(attachments.get(0).get("path")).isEqualTo("/p/a.pdf");
    }
}