package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 客户合同写端点集成测试 (E3, 契约 customer.md §5-B) —— 真 PG + 真实 HTTP + Session Cookie, MockMvc=0。
 *
 * <p>覆盖: 新增→bootstrap 读回同形 (含 created_by 走 session)、编辑整单覆盖、
 * <b>清空可选字段</b> (签约/起止日 + 备注/负责人 + 三列 JSONB 归零, 这是 MP NOT_NULL 的坑位),
 * 以及每个错误码 (CUS-0002/0004/0005/0006/0007 + CUS-0009 必填/形状 + CUS-0013 税率越界)。
 * 各用例独立编号, 互不依赖执行顺序。</p>
 */
public class CustomerContractWriteTest extends CustomerTestSupport {

    @Test
    @SuppressWarnings("unchecked")
    void saveCreatesContractAndItReadsBackThroughBootstrap() {
        String cid = insertCustomer("CT-W-001-C", "冒烟客户·写链");
        String json = save(body("", "HT-W-001", cid, "600000", "2026-06-01"));
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        String id = read(json, "$.data.id", String.class);
        assertThat(id).matches("\\d+");
        // 写返回体与 bootstrap 行逐键同形 (前端拿它原地回灌): 金额字符串去尾零、日期 ISO、状态不产出
        assertThat(read(json, "$.data.amount", String.class)).isEqualTo("600000");
        assertThat(read(json, "$.data.taxRate", String.class)).isEqualTo("6");
        assertThat(read(json, "$.data.customer", String.class)).isEqualTo(cid);
        assertThat(read(json, "$.data.signedOn", String.class)).isEqualTo("2026-06-01");

        Map<String, Object> row = contractRowOf("HT-W-001");
        assertThat(row).containsEntry("id", id)
                .containsEntry("name", "冒烟·写链合同").containsEntry("kind", "单项合同")
                .containsEntry("from", "2026-06-01").containsEntry("to", "2026-12-31")
                .containsEntry("owner", "沈枭雄").containsEntry("note", "按节点收款")
                .containsEntry("endedOn", "").containsEntry("endedWhy", "");
        // 操作人从 session 取 (OperatorHolder), 请求体不接受 by
        assertThat(row).containsEntry("by", SMOKE_NAME);
        assertThat((List<Object>) row.get("projectIds")).containsExactly("PRJ-D101");
        // E5: 附件下载 url 随 files JSONB 原文直透 (服务端不解释附件形状)
        assertThat((List<Map<String, Object>>) row.get("files")).singleElement()
                .satisfies(f -> assertThat(f).containsEntry("name", "扫描件.pdf").containsEntry("url", ""));
        assertThat((List<Map<String, Object>>) row.get("terms")).singleElement()
                .satisfies(t -> assertThat(t).containsEntry("node", "预付款").containsEntry("plan", "180000"));
        assertThat(row).doesNotContainKeys("state", "status", "_v");
    }

    @Test
    @SuppressWarnings("unchecked")
    void editingOverwritesWholeRowAndClearsOptionalFields() {
        String cid = insertCustomer("CT-W-002-C", "冒烟客户·编辑");
        String id = read(save(body("", "HT-W-002", cid, "300000", "2025-09-01")),
                "$.data.id", String.class);
        // 编辑: 金额与状态字段改、可选项一律清空 —— 走 updateById 时 null 会被踢出 SET 子句, 本用例即防线
        String json = postJson("/api/contracts/save", """
                {"id":"%s","no":"HT-W-002","name":"冒烟·编辑后改名","customer":"%s","kind":"补充协议",
                 "amount":"120000","taxRate":"0","from":"","to":"","signedOn":"","owner":"",
                 "note":"","terms":[],"files":[],"projectIds":[],"endedOn":"","endedWhy":""}
                """.formatted(id, cid));
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        Map<String, Object> row = contractRowOf("HT-W-002");
        assertThat(row).containsEntry("name", "冒烟·编辑后改名").containsEntry("kind", "补充协议")
                .containsEntry("amount", "120000").containsEntry("taxRate", "0")
                .containsEntry("signedOn", "").containsEntry("from", "").containsEntry("to", "")
                .containsEntry("owner", "").containsEntry("note", "");
        assertThat((List<?>) row.get("terms")).isEmpty();
        assertThat((List<?>) row.get("files")).isEmpty();
        assertThat((List<?>) row.get("projectIds")).isEmpty();
        // 编号唯一: 同 id 重放自己的编号不算撞
        assertThat(read(save(body(id, "HT-W-002", cid, "120000", "")), "$.code", String.class)).isEqualTo("OK");
    }

    @Test
    void saveGuardsDuplicateNoAndMissingReferences() {
        String cid = insertCustomer("CT-W-003-C", "冒烟客户·护栏");
        assertThat(read(save(body("", "HT-W-003", cid, "1000", "2026-01-01")),
                "$.code", String.class)).isEqualTo("OK");
        // 编号全局唯一 (uk_cus_contract_no), 换名不换号照样拒; 文案逐字照 SRC ContractForm 带编号
        String dupBody = body("", "HT-W-003", cid, "2000", "");
        assertThat(read(save(dupBody), "$.code", String.class))
                .isEqualTo("CUS-0005");
        assertThat(read(save(dupBody), "$.message", String.class))
                .isEqualTo("合同编号 HT-W-003 已经存在");
        // 客户必须是真实未删档: 不存在与「前端 mock 轨的 C101 形态」都折 CUS-0002
        assertThat(read(save(body("", "HT-W-005", "999999999", "2000", "")), "$.code", String.class))
                .isEqualTo("CUS-0002");
        assertThat(read(save(body("", "HT-W-006", "C101", "2000", "")), "$.code", String.class))
                .isEqualTo("CUS-0002");
        // id 非数字 / 缺行 → CUS-0004
        assertThat(read(save(body("abc", "HT-W-007", cid, "2000", "")), "$.code", String.class))
                .isEqualTo("CUS-0004");
        assertThat(read(save(body("999999999", "HT-W-008", cid, "2000", "")), "$.code", String.class))
                .isEqualTo("CUS-0004");
    }

    @Test
    void saveRejectsBadAmountDateAndShape() {
        String cid = insertCustomer("CT-W-009-C", "冒烟客户·形状");
        // V21 ck_cus_contract_amount: 金额留空被前端 toAmt 折成 "0", 服务端挡在落库前 (否则是裸 CHECK 违例 500)
        assertThat(read(save(body("", "HT-W-010", cid, "0", "")), "$.code", String.class))
                .isEqualTo("CUS-0006");
        assertThat(read(save(body("", "HT-W-011", cid, "-5", "")), "$.code", String.class))
                .isEqualTo("CUS-0006");
        assertThat(read(save(body("", "HT-W-012", cid, "六十万", "")), "$.code", String.class))
                .isEqualTo("CUS-0009");
        assertThat(read(save(body("", "HT-W-013", cid, "1000", "2026-13-45")), "$.code", String.class))
                .isEqualTo("CUS-0007");
        // 税率越界 (V224 ck_cus_contract_tax_rate 同闸落库前拦): 0~100 百分数存法, 越界折 CUS-0013
        assertThat(read(postJson("/api/contracts/save", """
                {"no":"HT-W-017","name":"冒烟·税率越界","customer":"%s","amount":"1000","taxRate":"150"}
                """.formatted(cid)), "$.code", String.class)).isEqualTo("CUS-0013");
        assertThat(read(postJson("/api/contracts/save", """
                {"no":"HT-W-018","name":"冒烟·税率负数","customer":"%s","amount":"1000","taxRate":"-1"}
                """.formatted(cid)), "$.code", String.class)).isEqualTo("CUS-0013");
        // terms 非数组 (读侧会退化空数组, 写侧直接拒, 免得脏形状进库)
        assertThat(read(postJson("/api/contracts/save", """
                {"no":"HT-W-014","name":"冒烟·形状","customer":"%s","amount":"1000","terms":{"node":"首付"}}
                """.formatted(cid)), "$.code", String.class)).isEqualTo("CUS-0010");
        // 必填三件 (编号/名称/客户) 由 bean validation 兜
        assertThat(read(postJson("/api/contracts/save",
                "{\"no\":\"HT-W-015\",\"customer\":\"" + cid + "\",\"amount\":\"1000\"}"),
                "$.code", String.class)).isEqualTo("COMMON-0001");
    }

    /** 合同报文: id 空串 = 新增, 有值 = 编辑 (no 每次换一个, 免得用例间撞唯一约束) */
    private String save(String body) {
        return postJson("/api/contracts/save", body);
    }

    private static String body(String id, String no, String customer, String amount, String signedOn) {
        return """
                {"id":"%s","no":"%s","name":"冒烟·写链合同","customer":"%s","kind":"单项合同",
                 "amount":"%s","taxRate":"6","from":"2026-06-01","to":"2026-12-31","signedOn":"%s",
                 "owner":"沈枭雄","note":"按节点收款",
                 "terms":[{"node":"预付款","due":"2026-06-10","plan":"180000","got":"0"}],
                 "files":[{"name":"扫描件.pdf","size":412,"url":""}],
                 "projectIds":["PRJ-D101"],"endedOn":"","endedWhy":""}
                """.formatted(id, no, customer, amount, signedOn);
    }
}
