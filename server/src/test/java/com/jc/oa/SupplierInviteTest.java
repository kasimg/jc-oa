package com.jc.oa;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.supplier.entity.SupInviteEntity;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 邀约流测试 (D-sup 契约 §2 /invite 与 /resend-invite 及 /toggle) —— 名称查重、
 * 一次性 token 7 天 (链接不含口令, 本仓优化稿)、重发作废旧 token、待完善不可停用。
 */
public class SupplierInviteTest extends SupplierTestSupport {

    @Test
    void inviteCreatesPendingShellAndReturnsTokenUrl() {
        Map<String, Object> data = invite("邀约流企业甲");
        // 返回邀约信息五键: id/url/token/expiresAt/account (url 不含口令, 本仓优化稿)
        String idCode = (String) data.get("id");
        assertThat(idCode).startsWith("S-");
        // 账号与档案编号同源: s + 4 位零填充 seq (seq≥100 溢出口径契约 §5-C1 未定, %04d 确定性延拓)
        assertThat(String.valueOf(data.get("account"))).isEqualTo("s"
                + String.format("%04d", Long.parseLong(idCode.substring(2))));
        assertThat(String.valueOf(data.get("url"))).contains("/invite/").contains((String) data.get("token"));
        assertThat((String) data.get("expiresAt")).matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}");
        assertThat(String.valueOf(data.get("token"))).hasSize(32);
        // 建档 = 待供应商完善全空壳
        Map<String, Object> row = supplierRow((String) data.get("id"));
        assertThat(row).containsEntry("name", "邀约流企业甲").containsEntry("status", "待供应商完善")
                .containsEntry("type", "").containsEntry("revShare", "").containsEntry("taxRate", "");
        assertThat((List<?>) row.get("contacts")).isEmpty();
        // 留痕「创建 → 邀约建号(s00xx)」
        List<?> logs = (List<?>) row.get("logs");
        assertThat(logs).hasSize(1);
        assertThat((Map<String, Object>) logs.get(0)).containsEntry("field", "创建")
                .containsEntry("from", "—").containsEntry("to", "邀约建号(" + data.get("account") + ")");
    }

    @Test
    void inviteRejectsDuplicateNameWithSup0001() {
        invite("邀约查重企业乙");
        String again = post("/api/supplier/invite", Map.of("name", "邀约查重企业乙"));
        assertThat(code(again)).isEqualTo("SUP-0001");
    }

    @Test
    void resendVoidsOldTokensAndIssuesNewOne() {
        Map<String, Object> data = invite("重发流企业丙");
        String code = (String) data.get("id");
        String firstToken = (String) data.get("token");
        Map<String, Object> row = read(post("/api/supplier/resend-invite", Map.of("id", code)), "$.data", Map.class);
        // 返回 /invite 同款邀约对象 (契约 portal.md §5-C5: 前端 resendInvite 期望 url/token/expiresAt/account);
        // 新 token 落库且旧 token 作废 (库里 used_at 置时间)
        String body = endpointRaw("suppliers"); // B9b 端点轨原始报文 (token 不落读轨)
        assertThat(body).doesNotContain(firstToken);
        assertThat(row).containsEntry("id", code);
        assertThat(row.get("token")).asString().isNotBlank().isNotEqualTo(firstToken);
        assertThat((String) row.get("url")).endsWith("/invite/" + row.get("token"));
        assertThat(row).containsKeys("expiresAt", "account");
        Long sid = Long.parseLong(code.substring(2));
        assertThat(inviteMapper.selectList(
                Wrappers.<SupInviteEntity>lambdaQuery()
                        .eq(SupInviteEntity::getSupplierId, sid)))
                .allSatisfy(t -> {
                    if (firstToken.equals(t.getToken())) {
                        assertThat(t.getUsedAt()).isNotNull();
                    } else {
                        assertThat(t.getUsedAt()).isNull();
                    }
                });
        List<?> logs = (List<?>) supplierRow(code).get("logs");
        assertThat((Map<String, Object>) logs.get(0)).containsEntry("field", "重发邀请")
                .containsEntry("to", "作废旧链接，生成一次性 token 新链接");
    }

    @Test
    void toggleFlipsStatusAndPendingRejectsWithSup0005() {
        Map<String, Object> data = invite("停启用流企业丁");
        String sid = (String) data.get("id");
        // 待供应商完善 → SUP-0005 拒绝停用
        assertThat(code(post("/api/supplier/toggle", Map.of("id", sid)))).isEqualTo("SUP-0005");
        // 商务确认初始完善 → 置启用 (AGENTS 定稿: save 不改状态, 启用唯一入口是 confirm)
        post("/api/supplier/change-submit", profileBody(sid, "停启用流企业丁"));
        String reqCode = (String) ((Map<String, Object>) ((List<?>) supplierRow(sid)
                .get("changeReqs")).get(0)).get("id");
        post("/api/supplier/change-review", Map.of("id", sid, "req", reqCode, "action", "confirm"));
        Map<String, Object> off = read(post("/api/supplier/toggle", Map.of("id", sid)), "$.data", Map.class);
        assertThat(off).containsEntry("status", "停用");
        Map<String, Object> on = read(post("/api/supplier/toggle", Map.of("id", sid)), "$.data", Map.class);
        assertThat(on).containsEntry("status", "启用");
        List<?> logs = (List<?>) supplierRow(sid).get("logs");
        assertThat((Map<String, Object>) logs.get(0)).containsEntry("field", "状态")
                .containsEntry("from", "停用").containsEntry("to", "启用");
    }

    @Test
    void unknownSupplierCodeIsSup0002() {
        assertThat(code(post("/api/supplier/resend-invite", Map.of("id", "S-9999")))).isEqualTo("SUP-0002");
        assertThat(code(post("/api/supplier/toggle", Map.of("id", "S-9999")))).isEqualTo("SUP-0002");
    }
}
