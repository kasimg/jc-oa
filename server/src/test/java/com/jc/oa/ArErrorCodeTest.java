package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import com.jayway.jsonpath.JsonPath;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AR 错误码逐条测试 (D-ar 契约 §2) —— AR-0001~0005 各自触发路径 + A10 可空文本清空回读。
 * 业务失败恒 HTTP 200 + envelope code (照 reim 惯例, 不用 4xx 表达)。
 */
public class ArErrorCodeTest extends ArTestSupport {

    @Test
    void ar0001NotFoundOnEveryLookupByCode() {
        insertCust(9101, "AR错误码客户");
        // 应收五个动作全部按单号定位: 缺/非法一律 AR-0001
        assertThat(code(post("/api/ar/confirm-pay", Map.of("id", "AR-NOPE")))).isEqualTo("AR-0001");
        assertThat(code(post("/api/ar/dunning", Map.of("id", "AR-NOPE", "way", "电话", "note", "x"))))
                .isEqualTo("AR-0001");
        assertThat(code(post("/api/ar/finish-entry", Map.of("id", "AR-NOPE", "invoice", "I", "due", "2026-12-01"))))
                .isEqualTo("AR-0001");
        assertThat(code(post("/api/ar/upload-settle", Map.of("id", "AR-NOPE",
                "files", List.of(Map.of("name", "a.pdf", "size", 1)))))).isEqualTo("AR-0001");
        // 空单号同口径
        assertThat(code(post("/api/ar/confirm-pay", Map.of("id", "")))).isEqualTo("AR-0001");
    }

    @Test
    void ar0002AlreadyReceivedCannotConfirmAgain() {
        insertCust(9101, "AR错误码客户");
        insertReceivable(9301, "AR-2605-01", 9101, "AR错误码客户", null, "100", 2, null, "2026-08-01", null);
        assertThat(code(post("/api/ar/confirm-pay", Map.of("id", "AR-2605-01")))).isEqualTo("AR-0002");
    }

    @Test
    void ar0003FinishEntryRejectedWhenNotOrganizing() {
        insertCust(9101, "AR错误码客户");
        insertReceivable(9302, "AR-2605-02", 9101, "AR错误码客户", null, "100", 1, null, null, null);
        assertThat(code(post("/api/ar/finish-entry", Map.of("id", "AR-2605-02",
                "invoice", "I", "due", "2026-12-01")))).isEqualTo("AR-0003");
        insertReceivable(9303, "AR-2605-03", 9101, "AR错误码客户", null, "100", 2, null, null, null);
        assertThat(code(post("/api/ar/finish-entry", Map.of("id", "AR-2605-03",
                "invoice", "I", "due", "2026-12-01")))).isEqualTo("AR-0003");
    }

    @Test
    void ar0004DuplicatePdfRejectedOnAddAndUpdate() {
        insertCust(9101, "AR错误码客户");
        insertCustMap(9501, "北京快手科技有限公司", 9101, "快手");
        // add 查重
        assertThat(code(post("/api/ar/custmap-add", Map.of("pdf", "北京快手科技有限公司", "cust", "9101"))))
                .isEqualTo("AR-0004");
        // update 改成他人 pdf 同样查重
        insertCustMap(9502, "北京达佳互联信息技术有限公司", 9101, "达佳互联");
        assertThat(code(post("/api/ar/custmap-update", Map.of("id", "9502",
                "pdf", "北京快手科技有限公司", "cust", "9101")))).isEqualTo("AR-0004");
        // 排除自身: 9501 原名回写不触发
        assertThat(code(post("/api/ar/custmap-update", Map.of("id", "9501",
                "pdf", "北京快手科技有限公司", "cust", "9101")))).isEqualTo("OK");
    }

    @Test
    void ar0005FormInvalidOnValueDomainAndRequiredViolations() {
        insertCust(9101, "AR错误码客户");
        insertProject(9105, "PRJ-E1", "错误码项目", 1, 9101L);
        // 手动录入: 客户不存在 / 金额 0 / 项目不存在 / 缺客户
        assertThat(code(post("/api/ar/manual-entry", Map.of("customer", "9999", "proj", "PRJ-E1",
                "amount", 100)))).isEqualTo("AR-0005");
        assertThat(code(post("/api/ar/manual-entry", Map.of("customer", "9101", "proj", "PRJ-E1",
                "amount", 0)))).isEqualTo("AR-0005");
        assertThat(code(post("/api/ar/manual-entry", Map.of("customer", "9101", "proj", "PRJ-NOPE",
                "amount", 100)))).isEqualTo("AR-0005");
        assertThat(code(post("/api/ar/manual-entry", Map.of("proj", "PRJ-E1", "amount", 100))))
                .isEqualTo("AR-0005");
        // 开票: 票种/税率/抵扣 值域外、客户不存在
        assertThat(code(post("/api/ar/invoice-launch", Map.of("customer", "9101", "type", "收据",
                "amount", 100, "tax", "6%", "deduct", "全额抵扣", "proj", "PRJ-E1")))).isEqualTo("AR-0005");
        assertThat(code(post("/api/ar/invoice-launch", Map.of("customer", "9101", "type", "专票",
                "amount", 100, "tax", "7%", "deduct", "全额抵扣", "proj", "PRJ-E1")))).isEqualTo("AR-0005");
        assertThat(code(post("/api/ar/invoice-launch", Map.of("customer", "9101", "type", "专票",
                "amount", 100, "tax", "6%", "deduct", "随便抵扣", "proj", "PRJ-E1")))).isEqualTo("AR-0005");
        assertThat(code(post("/api/ar/invoice-launch", Map.of("customer", "9999", "type", "专票",
                "amount", 100, "tax", "6%", "deduct", "全额抵扣", "proj", "PRJ-E1")))).isEqualTo("AR-0005");
        // 催收: way 值域外 / note 空
        insertReceivable(9304, "AR-2605-04", 9101, "AR错误码客户", null, "100", 1, null, null, null);
        assertThat(code(post("/api/ar/dunning", Map.of("id", "AR-2605-04", "way", "短信", "note", "x"))))
                .isEqualTo("AR-0005");
        assertThat(code(post("/api/ar/dunning", Map.of("id", "AR-2605-04", "way", "电话", "note", " "))))
                .isEqualTo("AR-0005");
        // 结算单上传: 空 files / 缺 files
        assertThat(code(post("/api/ar/upload-settle", Map.of("id", "AR-2605-04", "files", List.of()))))
                .isEqualTo("AR-0005");
        assertThat(code(post("/api/ar/upload-settle", Map.of("id", "AR-2605-04")))).isEqualTo("AR-0005");
        // 映射: pdf 空 / cust 不存在
        assertThat(code(post("/api/ar/custmap-add", Map.of("pdf", " ", "cust", "9101")))).isEqualTo("AR-0005");
        assertThat(code(post("/api/ar/custmap-add", Map.of("pdf", "某公司", "cust", "9999"))))
                .isEqualTo("AR-0005");
    }

    @Test
    void a10NullableTextRoundTripsEmptyNotMissing() {
        insertCust(9101, "AR错误码客户");
        insertProject(9106, "PRJ-E2", "A10项目", 1, 9101L);
        // manual-entry 不传 invoice/due/remark → 读回 "" 而非 null/缺键 (A10)
        String body = post("/api/ar/manual-entry", Map.of("customer", "9101", "proj", "PRJ-E2",
                "amount", 78000));
        assertThat(code(body)).isEqualTo("OK");
        String code = JsonPath.parse(body).read("$.data.id", String.class);
        Map<String, Object> row = arRow(code);
        assertThat(row).containsEntry("invoice", "").containsEntry("due", "")
                .containsEntry("gotAt", "");
        // B5 行包砍 remark/logs/dunLogs/settleFiles (B9b 端点轨): A10 归一语义在活键承载, 砍键不出线
        assertThat(row).doesNotContainKeys("remark", "logs", "dunLogs", "settleFiles");
    }
}
