package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import org.springframework.http.HttpMethod;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * KB4 公司资料写端点 HTTP 级测试 (任务计划 2026-10-19 刀④): POST /api/kbfile/save +
 * DELETE /api/kbfile/delete —— 新增/编辑合一 (kbfile.upload 一把锁) + 删除双语义
 * (删自己的无需点 = created_by 比对 / 删别人的要 kbfile.deleteAny / 双语义都不满足
 * AUTH-403 信封 HTTP 200); 物理删行 (行真消失, 非软删) + 落盘文件同删。
 * PointGate 并集口径/admin 恒通由 policy 三件兜, 这里钉 HTTP 层行为。
 */
public class KbFileWriteEndpointTest extends KbFileTestSupport {

    private String adminCookie;
    private String bizCookie;
    private String staffCookie;

    @BeforeEach
    void establishSessions() {
        // business 载体补 act:kbfile.upload (V65 只默认授 menu:kbfiles; 本类测写端点行为
        // 不是权限矩阵, 照 FX6 seedRoleCarrier 惯例给建行主角色补点, 收尾回撤)
        seedRoleCarrier("business", "act:kbfile.upload");
        adminCookie = asUserWithRole("kb_write_admin", "公司资料写端点·管理员", "admin");
        bizCookie = asUserWithRole("kb_write_biz", "公司资料写端点·商务", "business");
        staffCookie = asUserWithRole("kb_write_staff", "公司资料写端点·无点", "kbwstaff");
    }

    @AfterEach
    void cleanTable() {
        cleanTables("kb_file");
        jdbc.update("delete from sys_field_data where biz_id = "
                + "(select id from sys_role where role_key = 'kbwstaff')");
        unseedRoleCarrier("business", "act:kbfile.upload");
        jdbc.update("delete from sys_user_role where role_id = "
                + "(select id from sys_role where role_key = 'kbwstaff')");
        jdbc.update("delete from sys_role where role_key = 'kbwstaff'");
    }

    @Test
    void adminSavesNewRowThenEditsTitleAndFiles() {
        // 新增 (id 空): files 后补先落空数组
        String created = postSave(adminCookie, Map.of("title", "制度定稿 A", "cat", "制度定稿"));
        assertThat(code(created)).isEqualTo("OK");
        String id = JsonPath.read(created, "$.data.row.id");
        assertThat(JsonPath.<List<Object>>read(created, "$.data.row.files")).isEmpty();
        assertThat(JsonPath.<String>read(created, "$.data.row.createdAt")).isNotEmpty();
        // 编辑 (id 非空): 改 title + files 全量新数组后补
        Map<String, Object> file = Map.of("path", "kbfile/202610/aaaaaaaaaaaa_form.pdf",
                "name", "表单.pdf", "size", 2048, "type", "application/pdf");
        String edited = postSave(adminCookie, Map.of("id", id, "title", "制度定稿 A(修订)",
                "cat", "制度定稿", "note", "2026 秋补", "files", List.of(file)));
        assertThat(code(edited)).isEqualTo("OK");
        assertThat(JsonPath.<String>read(edited, "$.data.row.title")).isEqualTo("制度定稿 A(修订)");
        assertThat(JsonPath.<String>read(edited, "$.data.row.note")).isEqualTo("2026 秋补");
        List<Map<String, Object>> rowFiles = JsonPath.read(edited, "$.data.row.files");
        assertThat(rowFiles).hasSize(1);
        assertThat(rowFiles.get(0)).containsKeys("path", "name", "size", "type");
        assertThat(rowFiles.get(0).get("name")).isEqualTo("表单.pdf");
        // 编辑不改 created_by/created_at
        Map<String, Object> before = jdbc.queryForMap(
                "select created_by, created_at from kb_file where id = ?", Long.parseLong(id));
        postSave(adminCookie, Map.of("id", id, "title", "制度定稿 A(修订2)", "cat", "制度定稿"));
        Map<String, Object> kept = jdbc.queryForMap(
                "select created_by, created_at from kb_file where id = ?", Long.parseLong(id));
        assertThat(kept.get("created_by")).isEqualTo(before.get("created_by"));
        assertThat(kept.get("created_at")).isEqualTo(before.get("created_at"));
    }

    @Test
    void saveValidatesTitleCatLengthAndMissingRow() {
        assertThat(code(postSave(adminCookie, Map.of("title", " ", "cat", "制度定稿"))))
                .isEqualTo("KBF-0001");
        assertThat(code(postSave(adminCookie, Map.of("title", "制度 A", "cat", " "))))
                .isEqualTo("KBF-0002");
        assertThat(code(postSave(adminCookie, Map.of("title", "长".repeat(201), "cat", "制度定稿"))))
                .isEqualTo("KBF-0004");
        // 编辑分支 id 定位不到 live 行 → KBF-0003 (白名单方向)
        assertThat(code(postSave(adminCookie,
                Map.of("id", "999999", "title", "制度 A", "cat", "制度定稿")))).isEqualTo("KBF-0003");
    }

    @Test
    void ownerDeletesOwnRowWithoutAnyPointAndForeignDenied() {
        // biz 删自己建的行: 双语义腿一 (created_by 比对) 放行, 无需任何删除点
        String own = createBy(bizCookie, "biz 自己建的", null);
        var del = exchange(bizCookie, HttpMethod.DELETE,
                "/api/kbfile/delete?id=" + own);
        assertThat(del.getStatusCode().value()).isEqualTo(200);
        assertThat(code(del.getBody())).isEqualTo("OK");
        assertThat(Long.parseLong(JsonPath.read(del.getBody(), "$.data.id")))
                .isEqualTo(Long.parseLong(own));
        // 物理删: 行真没了 (不是 deleted=true 软删)
        assertThat(rowCount(own)).isZero();
        // staff (kbwstaff 无点) 建行被 upload 点闸 403 (WriteGate 静态闸, 与动态闸无关)
        assertThat(exchange(staffCookie, HttpMethod.POST, "/api/kbfile/save",
                Map.of("title", "staff 无点建行", "cat", "制度定稿"))
                .getStatusCode().value()).isEqualTo(403);
        // 删别人的 → AUTH-403 信封 (业务异常恒 HTTP 200, 照 FileController.download 动态闸先例);
        // 先清 kbwstaff 载体保「无点」前提 (用例乱序时 deleteAny 用例可能先绑过点)
        jdbc.update("delete from sys_field_data where biz_id = "
                + "(select id from sys_role where role_key = 'kbwstaff')");
        staffCookie = asUserWithRole("kb_write_staff", "公司资料写端点·无点", "kbwstaff");
        String foreign = createBy(adminCookie, "admin 建的资料", null);
        var denied = exchange(staffCookie, HttpMethod.DELETE,
                "/api/kbfile/delete?id=" + foreign);
        assertThat(denied.getStatusCode().value()).isEqualTo(200);
        assertThat(code(denied.getBody())).isEqualTo("AUTH-403");
        assertThat(rowCount(foreign)).isEqualTo(1);
        // 删不存在的行 → KBF-0003 (端点无静态闸, 方法内 requireLive 先于双语义判定)
        assertThat(code(exchange(bizCookie, HttpMethod.DELETE,
                "/api/kbfile/delete?id=999999").getBody())).isEqualTo("KBF-0003");
    }

    @Test
    void deleteAnyPointDeletesForeignRowPhysically() {
        // staff 绑 act:kbfile.deleteAny 载体 → 删别人 (biz) 的行放行 (PointGate 动态判)
        seedRoleCarrier("kbwstaff", "act:kbfile.deleteAny");
        staffCookie = asUserWithRole("kb_write_staff", "公司资料写端点·无点", "kbwstaff");
        String id = createBy(bizCookie, "商务建的资料",
                filesJsonWith(plantDiskFile("bbbbbbbbbbbb_del.pdf")));
        var del = exchange(staffCookie, HttpMethod.DELETE,
                "/api/kbfile/delete?id=" + id);
        assertThat(del.getStatusCode().value()).isEqualTo(200);
        assertThat(code(del.getBody())).isEqualTo("OK");
        assertThat(rowCount(id)).isZero();
        // admin 恒通 (基线恒真, 与 deleteAny 勾选无关): 删 biz 建的也行
        String own = createBy(bizCookie, "biz 再建一行", null);
        var byAdmin = exchange(adminCookie, HttpMethod.DELETE,
                "/api/kbfile/delete?id=" + own);
        assertThat(byAdmin.getStatusCode().value()).isEqualTo(200);
        assertThat(code(byAdmin.getBody())).isEqualTo("OK");
        assertThat(rowCount(own)).isZero();
    }

    @Test
    void deleteRemovesFileOnDiskAndToleratesMissingFile() throws Exception {
        // files 指向真实落盘文件 → 删行后盘上同删 (biz 删自己建的: 双语义腿一)
        String rel = plantDiskFile("cccccccccccc_gone.pdf");
        String id = createBy(bizCookie, "带真件的资料", filesJsonWith(rel));
        assertThat(code(exchange(bizCookie, HttpMethod.DELETE,
                "/api/kbfile/delete?id=" + id).getBody())).isEqualTo("OK");
        assertThat(Files.exists(Path.of("target/test-uploads").resolve(rel))).isFalse();
        // 盘上缺文件 (历史孤儿) 不阻断删行: 目标态「盘上没有它」本就达成
        String id2 = createBy(bizCookie, "孤儿件资料",
                filesJsonWith("kbfile/202610/deadbeefdead_never.pdf"));
        assertThat(code(exchange(bizCookie, HttpMethod.DELETE,
                "/api/kbfile/delete?id=" + id2).getBody())).isEqualTo("OK");
        assertThat(rowCount(id2)).isZero();
    }

    // ---------- 夹具 ----------

    private String filesJsonWith(String rel) {
        return "[{\"path\":\"" + rel + "\",\"name\":\"件.pdf\",\"size\":1,\"type\":\"application/pdf\"}]";
    }

    /** 建行并返回 id (save OK 断言内嵌; files null = 空数组后补) */
    private String createBy(String cookie, String title, String filesJson) {
        Map<String, Object> body = filesJson == null
                ? Map.of("title", title, "cat", "制度定稿")
                : Map.of("title", title, "cat", "制度定稿", "files", jsonList(filesJson));
        String created = postSave(cookie, body);
        assertThat(code(created)).isEqualTo("OK");
        return JsonPath.read(created, "$.data.row.id");
    }

    private long rowCount(String id) {
        return jdbc.queryForObject("select count(*) from kb_file where id = ?",
                Long.class, Long.parseLong(id));
    }

}
