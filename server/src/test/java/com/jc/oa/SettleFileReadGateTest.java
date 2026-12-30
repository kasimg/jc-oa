package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import com.jc.oa.common.base.handler.OaJsonb;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * settle 路径文件读闸集成测试 (V309 SettleFileReadGate): 持结算域点 (PM=settle.apply /
 * 财务=settle.finApprove) download/preview 200; 无点 AUTH-403; 既有 bill.upload 仍 200。
 */
@Tag("data-safety")
public class SettleFileReadGateTest extends SettleTestSupport {

    private static final String PASSWORD = "SettleGate123";
    private static final byte[] BYTES = "SETTLE-GATE-BYTES".getBytes(StandardCharsets.UTF_8);

    @Test
    void domainPointsReadSettleFileAndNoPointDenied() {
        String path = uploadSettleFile();
        String pm = loginWithPoints("stl_gate_pm", "stl_gate_pm_role", "act:settle.apply");
        String fin = loginWithPoints("stl_gate_fin", "stl_gate_fin_role", "act:settle.finApprove");
        String bill = loginWithPoints("stl_gate_bill", "stl_gate_bill_role", "act:bill.upload");
        String none = loginWithPoints("stl_gate_none", "stl_gate_none_role");

        assertAllowed(download(pm, path));
        assertAllowed(download(fin, path));
        assertAllowed(download(bill, path));
        assertAllowed(preview(pm, path));
        assertDenied(download(none, path));
        assertDenied(preview(none, path));
    }

    @Test
    @SuppressWarnings("unchecked")
    void supplierSessionReadsOnlyOwnBillFilesNotApplyAttachments() {
        insertSup(9101, "读闸供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        insertSup(9102, "读闸供应商乙", "李四", "4402****9102");
        insertProject(9101, "PRJ-GATE", "读闸项目");
        insertApply(9301, "SA-GATE-SUP", 9101, "读闸供应商甲", 9101, "2026-11", 1, 1,
                "镇江嘉创", 3, "100");
        insertBill(9501, "SB-2611-S9101", 9101, "读闸供应商甲", "2026-11", "1000", "1000", "0",
                0, null, null);
        insertBill(9502, "SB-2611-S9102", 9102, "读闸供应商乙", "2026-11", "2000", "2000", "0",
                0, null, null);
        String applyPath = uploadSettleFile();
        String ownBillPath = uploadSettleFile();
        String otherBillPath = uploadSettleFile();
        jdbc.update("update settle_apply set attach_files = cast(? as jsonb) where code = ?",
                probeOf(applyPath), "SA-GATE-SUP");
        jdbc.update("update settle_bill set stamp_files = cast(? as jsonb) where code = ?",
                probeOf(ownBillPath), "SB-2611-S9101");
        jdbc.update("update settle_bill set inv_files = cast(? as jsonb) where code = ?",
                probeOf(otherBillPath), "SB-2611-S9102");
        String supA = supplierSession("stl_gate_sup_a", 9101);
        String broken = brokenSupplierSession("stl_gate_sup_broken");
        String pm = loginWithPoints("stl_gate_pm", "stl_gate_pm_role", "act:settle.apply");

        assertDenied(download(supA, applyPath));
        assertDenied(preview(supA, applyPath));
        assertAllowed(download(supA, ownBillPath));
        assertDenied(download(supA, otherBillPath));
        assertDenied(download(broken, ownBillPath));
        assertAllowed(download(pm, applyPath));

        assertThat(applyAttachmentsOf(rows("settleApplies"), "SA-GATE-SUP")).hasSize(1);
        List<Map<String, Object>> supRows = (List<Map<String, Object>>)
                TestTableReader.rows(rest, cookieHeader(supA), "settleApplies");
        assertThat(applyAttachmentsOf(supRows, "SA-GATE-SUP")).isEmpty();
    }

    // ---------- 夹具 ----------

    private String probeOf(String path) {
        return OaJsonb.write(List.of(Map.of("path", path)));
    }

    /** 供应商 A 会话: 建号 + 挂 9101 档联系人 (sid 级) + 授 supplier 角色 */
    private String supplierSession(String username, long supplierId) {
        long userId = ensureUser(username, "读闸·" + username, PASSWORD);
        jdbc.update("update sup_contact set user_id = ? where supplier_id = ?", userId, supplierId);
        jdbc.update("""
                insert into sys_user_role (user_id, role_id)
                select u.id, r.id from sys_user u, sys_role r
                where u.username = ? and r.role_key = 'supplier'
                on conflict (user_id, role_id) do nothing
                """, username);
        return loginSession(username, PASSWORD);
    }

    /** 供应商身份链断: 挂 supplier 角色但无 sid 挂载 */
    private String brokenSupplierSession(String username) {
        ensureUser(username, "读闸·身份链断", PASSWORD);
        jdbc.update("""
                insert into sys_user_role (user_id, role_id)
                select u.id, r.id from sys_user u, sys_role r
                where u.username = ? and r.role_key = 'supplier'
                on conflict (user_id, role_id) do nothing
                """, username);
        return loginSession(username, PASSWORD);
    }

    @SuppressWarnings("unchecked")
    private List<Object> applyAttachmentsOf(Object rowsValue, String code) {
        List<Map<String, Object>> list = (List<Map<String, Object>>) rowsValue;
        Map<String, Object> row = list.stream().filter(r -> code.equals(r.get("id"))).findFirst().orElseThrow();
        return (List<Object>) row.get("attachments");
    }

    private void assertAllowed(ResponseEntity<byte[]> resp) {
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(resp.getBody()).isEqualTo(BYTES);
    }

    private void assertDenied(ResponseEntity<byte[]> resp) {
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(new String(resp.getBody() == null ? new byte[0] : resp.getBody(),
                StandardCharsets.UTF_8)).contains("AUTH-403");
    }

    private String uploadSettleFile() {
        HttpHeaders part = new HttpHeaders();
        part.setContentType(MediaType.APPLICATION_PDF);
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("biz", "settle");
        form.add("file", new HttpEntity<>(new NamedBytes(BYTES, "附测读闸件.pdf"), part));
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        headers.add(HttpHeaders.COOKIE, cookie);
        ResponseEntity<String> up = rest.exchange("/api/file/upload", HttpMethod.POST,
                new HttpEntity<>(form, headers), String.class);
        assertThat(up.getBody()).contains("\"code\":\"OK\"");
        return JsonPath.read(up.getBody(), "$.data.path");
    }

    /** 现建/复用账号 + 自建角色载体点 (act: 树点形) 并登录, 不动 {@code cookie} */
    private String loginWithPoints(String username, String roleKey, String... points) {
        ensureUser(username, "附测·" + username, PASSWORD);
        List<Long> rids = jdbc.queryForList("select id from sys_role where role_key = ?",
                Long.class, roleKey);
        Long roleId;
        if (rids.isEmpty()) {
            roleId = jdbc.queryForObject("""
                    insert into sys_role (name, role_key, order_num, data_scope, status, is_preset)
                    values (?, ?, 999, 1, 0, false) returning id
                    """, Long.class, roleKey + " 角色", roleKey);
        } else {
            roleId = rids.get(0);
        }
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                values ('sysadmin.role', ?, jsonb_build_object('base', 'employee', 'points', ?::jsonb))
                on conflict (biz_object, biz_id) do update set data = excluded.data, deleted = false
                """, roleId, OaJsonb.write(points));
        Long userId = jdbc.queryForObject("select id from sys_user where username = ?",
                Long.class, username);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", userId, roleId);
        return loginSession(username, PASSWORD);
    }

    private ResponseEntity<byte[]> download(String session, String path) {
        return getBytes("/api/file/download?path=" + enc(path), session);
    }

    private ResponseEntity<byte[]> preview(String session, String path) {
        return getBytes("/api/file/preview?path=" + enc(path), session);
    }

    private ResponseEntity<byte[]> getBytes(String uri, String session) {
        return rest.exchange(URI.create(uri), HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), byte[].class);
    }

    private static String enc(String path) {
        return URLEncoder.encode(path, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static class NamedBytes extends ByteArrayResource {

        private final String fileName;

        NamedBytes(byte[] bytes, String fileName) {
            super(bytes);
            this.fileName = fileName;
        }

        @Override
        public String getFilename() {
            return fileName;
        }
    }
}
