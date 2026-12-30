package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * F160 集成 (真库链): 三枚唯一位被撞时端点回人话业务码而非裸 SYS-500 ——
 * ① 邀约撞逻辑删档同名 (预检只挡生效行, 表级 UNIQUE 不带 deleted, insert 撞) → SUP-0001;
 * ② save 撞逻辑删档的统一社会信用代码 → SUP-0011 (文案点明已删除档占位);
 * ③ save 联系人手机号撞他档生效行 (partial index 跨供应商全局) → SUP-0012。
 * 修复前这三条在 post() 的 HTTP 200 断言处直接红 (SYS-500 → HTTP 500)。
 */
public class SupplierUniqueF160Test extends SupplierTestSupport {

    @Test
    void inviteNameClashWithDeletedRowReturnsSup0001() {
        insertSupplier(902101L, "唯一位邀约企业甲", 0);
        jdbc.update("update sup_supplier set deleted = true where id = 902101");
        String body = post("/api/supplier/invite", Map.of("name", "唯一位邀约企业甲"));
        assertThat(code(body)).isEqualTo("SUP-0001");
    }

    @Test
    void saveCreditCodeClashWithDeletedRowReturnsSup0011() {
        insertSupplier(902102L, "唯一位税号企业乙", 0);
        // 乙3 起 SupplierFormatGuard 挂 RE_USCC 格式闸 (18 位字符集), 假格式进不了唯一位路径,
        // 占位串换成合法形态值 (夹具 profileBody 派生值尾段 = 编号尾 4 位 + 0000, 本值不与其相撞)
        jdbc.update("update sup_supplier set deleted = true, credit_code = '91350211MA7350000X' "
                + "where id = 902102");
        Map<String, Object> live = invite("唯一位税号企业丙");
        String cid = (String) live.get("id");
        Map<String, Object> body = profileBody(cid, "唯一位税号企业丙");
        body.put("usci", "91350211MA7350000X");
        String resp = post("/api/supplier/save", body);
        assertThat(code(resp)).isEqualTo("SUP-0011");
    }

    @Test
    void contactPhoneClashCrossSupplierReturnsSup0012() {
        insertSupplier(902103L, "唯一位手机号企业丁", 0);
        insertContact(902103L, "占位联系人", "13800009021", 1);
        Map<String, Object> live = invite("唯一位手机号企业戊");
        String cid = (String) live.get("id");
        Map<String, Object> body = profileBody(cid, "唯一位手机号企业戊");
        body.put("contacts", List.of(
                Map.of("name", "撞号联系人", "phone", "13800009021", "role", "主对接人"),
                Map.of("name", "另一位联系人", "phone", "13800009022", "role", "普通")));
        String resp = post("/api/supplier/save", body);
        assertThat(code(resp)).isEqualTo("SUP-0012");
    }

    @Test
    void contactPhoneClashWithinSameSubmitReturnsSup0012() {
        Map<String, Object> live = invite("唯一位同单撞号企业己");
        String cid = (String) live.get("id");
        Map<String, Object> body = profileBody(cid, "唯一位同单撞号企业己");
        body.put("contacts", List.of(
                Map.of("name", "联系人一", "phone", "13800009031", "role", "主对接人"),
                Map.of("name", "联系人二", "phone", "13800009031", "role", "普通")));
        String resp = post("/api/supplier/save", body);
        assertThat(code(resp)).isEqualTo("SUP-0012");
    }
}
