package com.jc.oa;

import com.jc.oa.supplier.mapper.SupSupplierMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 丙4 草稿口 (POST /api/supplier/draft-save): 全量草稿跳过全部校验落 draft_payload,
 * 只写本列不碰主档与 status; 提交成功清空。B6b (2026-11-07) 补读口 GET /api/portal/draft:
 * 只许供应商会话按会话 sid 读自己的草稿 (换设备找回)。集成测试吃真 HTTP + Session (SupplierTestSupport 模式)。
 */
class SupplierDraftTest extends SupplierTestSupport {

    @Autowired
    private SupSupplierMapper supplierMapper;

    /** draft_payload 直读列值 (行读端点 /api/suppliers 不下发草稿, 读口单独出 —— 后端列是服务端真相) */
    private String draftOf(long id) {
        return supplierMapper.selectById(id).getDraftPayload();
    }

    /** 邀约 + 自设密码激活 → 门户会话 cookie (激活即登录, 档案停在待完善) */
    private String portalSession(Map<String, Object> invited) {
        ResponseEntity<String> resp = rest.postForEntity("/api/portal/activate",
                Map.of("token", invited.get("token"), "password", "Portal123"), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return sessionCookie(resp.getHeaders());
    }

    @Test
    @DisplayName("读口: 供应商会话读到自己的草稿 (draft-save 请求体同形); 别家会话带编号也读不到; 无草稿/非供应商会话 draft=null")
    @SuppressWarnings("unchecked")
    void portalDraftReadIsSelfOnly() {
        Map<String, Object> mine = invite("草稿读档甲");
        Map<String, Object> other = invite("草稿读档乙");
        String mineSession = portalSession(mine);
        String otherSession = portalSession(other);
        String sid = (String) mine.get("id");
        var body = profileBody(sid, "草稿读档甲");
        body.put("addrDetail", "填到一半的详细地址");
        // 冒烟管理员代存 (写闸 admin 基线恒通, 与 draftSkipsAllValidation 同); 门户会话存草稿的写闸链路不在本例
        assertThat(code(post("/api/supplier/draft-save", body))).isEqualTo("OK");
        // ① 自己能读: id = 会话 sid 反查的本档编号, draft = 存进去的那份
        Map<String, Object> self = read(getAs(mineSession, "/api/portal/draft"), "$.data", Map.class);
        assertThat(self).containsEntry("id", sid);
        assertThat((Map<String, Object>) self.get("draft")).containsEntry("addrDetail", "填到一半的详细地址")
                .containsEntry("name", "草稿读档甲");
        // ② 读不到别人的: 乙会话带甲的编号来, 档案仍按会话 sid 定 → 乙自己 (③ 无草稿 → draft=null)
        Map<String, Object> theirs = read(getAs(otherSession, "/api/portal/draft?id=" + sid), "$.data", Map.class);
        assertThat(theirs).containsEntry("id", other.get("id"));
        assertThat(theirs.get("draft")).isNull();
        // 非供应商会话 (冒烟管理员, 无 sid): 不给任何档的草稿
        Map<String, Object> admin = read(get("/api/portal/draft?id=" + sid), "$.data", Map.class);
        assertThat(admin.get("id")).isNull();
        assertThat(admin.get("draft")).isNull();
        // 匿名: 不在 permit 名单, 401
        assertThat(rest.getForEntity("/api/portal/draft", String.class).getStatusCode().value()).isEqualTo(401);
    }

    @Test
    @DisplayName("草稿跳过全部校验: 坏手机号/缺必填也能存, 主档字段与 status 不动")
    void draftSkipsAllValidation() {
        long id = 990;
        insertSupplier(id, "草稿档甲", 2);
        String before = supplierRow("S-0990").get("name").toString();
        var body = profileBody("S-0990", "草稿档甲");
        ((Map<String, Object>) ((List<?>) body.get("contacts")).get(0)).put("phone", "123"); // 乙3 闸必拦的坏号
        body.remove("usci"); // 企业必填 (SUP-0004) 也缺着
        assertThat(code(post("/api/supplier/draft-save", body))).isEqualTo("OK");
        assertThat(draftOf(id)).isNotBlank();
        // 主档零触碰: name/status 照旧, changeReqs 不产单
        assertThat(supplierRow("S-0990")).containsEntry("name", before).containsEntry("status", "待供应商完善");
        assertThat((List<?>) supplierRow("S-0990").get("changeReqs")).isEmpty();
    }

    @Test
    @DisplayName("再存即覆盖 (回填语义=服务端只留最新一份); 提交 change-submit 成功后草稿清空")
    void overwriteThenClearedOnSubmit() {
        long id = 991;
        insertSupplier(id, "草稿档乙", 2);
        var body = profileBody("S-0991", "草稿档乙");
        body.put("legalIdNo", "110101199003070003");
        assertThat(code(post("/api/supplier/draft-save", body))).isEqualTo("OK");
        assertThat(draftOf(id)).contains("草稿档乙");
        body.put("legalIdNo", "11010119900307002X"); // 同档再存一份改过的
        post("/api/supplier/draft-save", body);
        assertThat(draftOf(id)).contains("11010119900307002X");
        // 提交变更 (与草稿同形状) → 单落库 + 草稿列清空
        assertThat(code(post("/api/supplier/change-submit", body))).isEqualTo("OK");
        assertThat(draftOf(id)).isNull();
    }

    @Test
    @DisplayName("序列化后超 256KB 拒 SUP-0019, 不落库")
    void oversizedDraftRejected() {
        long id = 992;
        insertSupplier(id, "草稿档丙", 2);
        var body = profileBody("S-0992", "草稿档丙");
        body.put("addrDetail", "占".repeat(300_000)); // profileBody 其余段小, 这一段顶过 256KB
        assertThat(code(post("/api/supplier/draft-save", body))).isEqualTo("SUP-0019");
        assertThat(draftOf(id)).isNull();
    }
}
