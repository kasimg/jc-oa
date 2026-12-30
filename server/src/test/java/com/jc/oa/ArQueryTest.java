package com.jc.oa;

import com.jc.oa.ar.dto.CustMapReadResult;
import com.jc.oa.ar.dto.InvoicesReadResult;
import com.jc.oa.ar.dto.ReceivablesReadResult;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AR 读契约测试 (D-ar 契约 §1) —— bootstrap 三键逐键 (B5 起聚合行 = 详情 View, 端点行包另钉):
 * receivables id=code 直出/customer=客户 id 字符串/customerShort=客户简称 (Q-C 显示格)/
 * proj=code 反查/三态中文/due+gotAt 空归一/dunning 明细计数/logs 时间正序/dunLogs way 中文/
 * settleFiles 走 sys_field_data (§5-C1); invoices tax `6%` 字面量/红冲负数/进项 S-0001/
 * customerShort 销项=简称·进项空串/排序 date DESC,no DESC; custMap {pdf,cust,customerShort}/id ASC。
 * 数据用 jdbc 直插造确定性档 (9100+ 段)。
 */
public class ArQueryTest extends ArTestSupport {


    @Test
    void readShellsDeclareExactlyThreeKeys() {
        // B9b: 键集声明读壳注解 (原 contributor.tables().keySet() 随聚合退役)
        assertThat(PolicyKeyReader.keys(ReceivablesReadResult.class, InvoicesReadResult.class,
                CustMapReadResult.class)).containsExactly("receivables", "invoices", "custMap");
    }

    @Test
    @SuppressWarnings("unchecked")
    void receivableRowKeepsContractShapePerKey() {
        insertCust(9101, "AR读测客户");
        jdbc.update("update cus_customer set short_name = '读测' where id = 9101");
        insertProject(9101, "PRJ-Q1", "AR 读测项目", 1, 9101L);
        insertReceivable(9301, "AR-2607-01", 9101, "AR读测客户", 9101L, "412000", 2,
                "2026-08-08", "2026-08-05", "25********01");
        insertArLog(9301, "INVOICE", "开票并生成待收款", "管理员", "2026-07-08 10:12:00");
        insertArLog(9301, "RECEIVE", "确认收款到账", "沈枭雄", "2026-08-05 14:20:00");
        insertDunning(9301, 1, "财务走款中", "白慧娟", "2026-08-20 11:05:00");
        insertDunning(9301, 3, "群内催办", "白慧娟", "2026-09-05 15:40:00");
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                values ('fin_receivable', 9301,
                        '[{"id":"AF1","name":"结算单.pdf","size":204800,"at":"2026-09-10 10:00:00"}]'::jsonb)
                """);

        Map<String, Object> row = arRow("AR-2607-01");
        assertThat(row).containsEntry("id", "AR-2607-01").containsEntry("customer", "9101")
                .containsEntry("customerShort", "读测")
                .containsEntry("proj", "PRJ-Q1").containsEntry("state", "已回款")
                .containsEntry("due", "2026-08-08").containsEntry("gotAt", "2026-08-05")
                .containsEntry("invoice", "25********01").containsEntry("dunning", 2);
        assertThat(row.get("amount")).isEqualTo("412000.00");
        // B5 行包砍 remark/logs/dunLogs/settleFiles (B9b 端点轨): 留痕时间正序语义由写端点回读
        // (ArFlowTest 留痕链) 承载, 行包钉四键不出线
        assertThat(row).doesNotContainKeys("remark", "logs", "dunLogs", "settleFiles");
        // (原详情包留痕三段验格 —— logs 正序/dunLogs 四法/settleFiles 附件 —— 随聚合轨退役删除,
        //  留痕语义由写端点留痕链 (ArFlowTest) 与写回读承载; B9b 登记)
    }

    @Test
    @SuppressWarnings("unchecked")
    void nullableColsNormalizeEmptyAndRowsSortNewestFirst() {
        insertCust(9101, "AR读测客户");
        insertReceivable(9302, "AR-2608-01", 9101, "AR读测客户", null, "100", 0, null, null, null);
        insertReceivable(9303, "AR-2609-01", 9101, "AR读测客户", 9101L, "286000", 1,
                "2026-10-20", null, "");

        List<Map<String, Object>> rows = (List<Map<String, Object>>) rows("receivables");
        // 批次6.5 裁决: 业务单据表统一创建时间倒序 → 后插的 2609 在前
        assertThat(rows).extracting(r -> r.get("id")).containsExactly("AR-2609-01", "AR-2608-01");
        Map<String, Object> first = rows.stream().filter(r -> "AR-2608-01".equals(r.get("id"))).findFirst()
                .orElseThrow();
        // A10: 可空文本/日期读侧归一 "" (非 null / 缺键); dunning 无明细计 0; 无简称档 customerShort 空串同律
        assertThat(first).containsEntry("due", "").containsEntry("gotAt", "")
                .containsEntry("invoice", "").containsEntry("customerShort", "")
                .containsEntry("state", "整理中").containsEntry("dunning", 0).containsEntry("proj", "");
        // B5 行包砍四留痕键 (B9b 端点轨): A10 归一语义在活键承载, 砍键不出线
        assertThat(first).doesNotContainKeys("remark", "logs", "dunLogs", "settleFiles");
    }

    @Test
    @SuppressWarnings("unchecked")
    void invoiceRowKeepsContractShapeAndSortsDateDescNoDesc() {
        insertCust(9101, "AR读测客户");
        jdbc.update("update cus_customer set short_name = '读测' where id = 9101");
        insertProject(9101, "PRJ-Q1", "AR 读测项目", 1, 9101L);
        // 红冲负数行照 mock (25********03, -32000); 进项 2 张 (S001/S002); 幽灵票照进台账口径
        insertInvoice(9401, "25********01", 1, "2026-07-08", "412000", "0.06", 1, 1, 9101L, 9101L, null);
        insertInvoice(9402, "25********03", 1, "2026-07-20", "-32000", "0.06", 1, 2, 9101L, 9101L, null);
        insertInvoice(9403, "JX*******21", 2, "2026-07-16", "231000", "0.06", 1, 1, null, 9101L, 1L);
        insertInvoice(9404, "25********04", 1, "2026-07-22", "186000", "0.06", 2, 0, 9101L, null, null);

        Map<String, Object> out = invRow("25********01");
        assertThat(out).containsEntry("no", "25********01").containsEntry("dir", "销项")
                .containsEntry("pay", "已收款").containsEntry("tax", "6%").containsEntry("date", "2026-07-08")
                .containsEntry("proj", "PRJ-Q1").containsEntry("type", "专票")
                .containsEntry("deduct", "全额抵扣").containsEntry("customer", "9101")
                .containsEntry("customerShort", "读测");
        assertThat(out.get("amount")).isEqualTo("412000.00");
        // 红冲: pay=红冲, amount 负数照抄
        Map<String, Object> red = invRow("25********03");
        assertThat(red).containsEntry("pay", "红冲").containsEntry("deduct", "全额抵扣");
        assertThat(red.get("amount")).isEqualTo("-32000.00");
        // 进项: customer = 供应商编号 S- + 4 位零填充; customerShort 恒空串 (显示名走结算单合成行)
        Map<String, Object> in = invRow("JX*******21");
        assertThat(in).containsEntry("dir", "进项").containsEntry("customer", "S-0001")
                .containsEntry("customerShort", "").containsEntry("proj", "PRJ-Q1");
        Map<String, Object> normal = invRow("25********04");
        assertThat(normal).containsEntry("pay", "未收款").containsEntry("deduct", "不抵扣")
                .containsEntry("proj", "").containsEntry("customer", "9101");
        // 排序 (契约 §1): date DESC, no DESC → 07-22, 07-20, 07-16, 07-08
        List<Map<String, Object>> rows = (List<Map<String, Object>>) rows("invoices");
        assertThat(rows).extracting(r -> r.get("no"))
                .containsExactly("25********04", "25********03", "JX*******21", "25********01");
    }

    @Test
    @SuppressWarnings("unchecked")
    void custMapRowsKeepPdfCustShapeAndSortByIdAsc() {
        insertCust(9101, "AR读测客户");
        jdbc.update("update cus_customer set short_name = '读测' where id = 9101");
        insertCustMap(9502, "北京达佳互联信息技术有限公司", 9101, "达佳互联");
        insertCustMap(9501, "北京快手科技有限公司", 9101, "快手");

        List<Map<String, Object>> rows = (List<Map<String, Object>>) rows("custMap");
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0)).containsEntry("pdf", "北京快手科技有限公司").containsEntry("cust", "9101")
                .containsEntry("customerShort", "读测");
        assertThat(rows.get(1)).containsEntry("pdf", "北京达佳互联信息技术有限公司").containsEntry("cust", "9101")
                .containsEntry("customerShort", "读测");
    }
}
