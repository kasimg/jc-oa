package com.jc.oa;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/** 结算测试夹具: 门户账号桩 + 真实材料元信息 (SettleTestSupport 委派, 守 300 行上限) */
final class SettlePortalFixture {

    private SettlePortalFixture() {
    }

    /** 门户账号桩: s{供应商id} + user_type=1 + 启用 (supplierIdsWithAccount 口径; 幂等重置) */
    static void grantPortal(JdbcTemplate jdbc, PasswordEncoder encoder, long supId, String nickname) {
        String username = "s" + supId;
        String pwd = encoder.encode(SettleTestSupport.SMOKE_PASSWORD);
        int updated = jdbc.update("""
                update sys_user set nickname = ?, user_type = 1, status = 0, deleted = false,
                    password = ?, must_change_password = false where username = ?
                """, nickname, pwd, username);
        if (updated == 0) {
            jdbc.update("""
                    insert into sys_user (username, nickname, user_type, status, password,
                        must_change_password, created_at, updated_at, deleted)
                    values (?, ?, 1, 0, ?, false, now(), now(), false)
                    """, username, nickname, pwd);
        }
    }

    /** 停用/摘掉门户账号 (入链闸负例; 下次 insertSup 会重置回来) */
    static void revokePortal(JdbcTemplate jdbc, long supId, boolean disableOnly) {
        if (disableOnly) {
            jdbc.update("update sys_user set status = 1 where username = ?", "s" + supId);
        } else {
            jdbc.update("delete from sys_user where username = ?", "s" + supId);
        }
    }

    /** 真实材料元信息一项 (路径非空, bill-upload 必填) */
    static Map<String, Object> pdfFile(String name, String path) {
        Map<String, Object> file = new LinkedHashMap<>();
        file.put("name", name);
        file.put("size", 204800);
        file.put("type", "application/pdf");
        file.put("path", path);
        return file;
    }

    /** 盖章件 + 发票各一 (真实落盘 path) */
    static Map<String, Object> realFiles() {
        return Map.of("stamps", List.of(pdfFile("盖章.pdf", "settle/test/stamp.pdf")),
                "invs", List.of(pdfFile("专票.pdf", "settle/test/inv.pdf")));
    }
}
