package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

/**
 * 公司资料树盲审补丁 (2026-12-17): tree-file-add path 加固 —— 形状/域前缀/null 元素/type 超长拒
 * (KBF-0014/0015) + path 被 kb_file 或 kb_dir_file live 行占有拒 (KBF-0016, 防无 deleteAny 的
 * upload 账号登记他人附件 path 后借 tree-file-remove 删盘)。真 PG + 真实 HTTP + Cookie, 照
 * KbTreeFileChainTest 基建; 桩用 上线探针* 命名, @AfterEach 物理摘行。
 */
public class KbTreePathHardeningTest extends KbFileTestSupport {

    private static final String DIR_ADD = "/api/kbfile/dir-add";
    private static final String FILE_ADD = "/api/kbfile/tree-file-add";

    @BeforeEach
    void establish() {
        cleanTables("kb_dir_file", "kb_dir");
        asUserWithRole("kb_treeh_admin", "公司资料树路径闸·管理员", "admin");
    }

    @AfterEach
    void cleanup() {
        jdbc.update("delete from kb_dir_file where dir_id in (select id from kb_dir where name like '上线探针%')");
        jdbc.update("delete from kb_dir where name like '上线探针%'");
        jdbc.update("delete from kb_file where title like '上线探针%'");
    }

    /** 形状不符/跨域 path → KBF-0015; type 超长/null 元素 → KBF-0014 (不冒 500) */
    @Test
    void badPathShapeDomainAndBadMetaRejected() {
        String dirId = createDir("上线探针制度");
        String goodPath = "kbfile/202610/aaaaaaaaaaaa_probe.pdf";
        assertReject(meta("not-a-stored-path", "application/pdf"), dirId, "KBF-0015");
        assertReject(meta("approval/202610/aaaaaaaaaaaa_probe.pdf", "application/pdf"), dirId, "KBF-0015");
        assertReject(meta(goodPath, "x".repeat(101)), dirId, "KBF-0014");
        // null 元素 (JSON [null]) 折 KBF-0014 不冒 500
        ResponseEntity<String> nullEl = rest.exchange(FILE_ADD, HttpMethod.POST,
                new HttpEntity<>(Map.of("dirId", dirId, "files", Collections.<Object>singletonList(null)),
                        cookieHeader(cookie)), String.class);
        assertThat(nullEl.getStatusCode().value()).isEqualTo(200);
        assertThat(code(nullEl.getBody())).isEqualTo("KBF-0014");
        assertThat(jdbc.queryForObject("select count(*) from kb_dir_file", Long.class)).isZero();
    }

    /** path 被 kb_dir_file / kb_file live 行占有 → KBF-0016 (防借自己行删盘), 拒写零 live 新增 */
    @Test
    void pathReferencedByOtherRowsRejected() {
        String dirId = createDir("上线探针制度");
        jdbc.update("""
                insert into kb_dir_file (dir_id, name, path, size, type)
                values (?, '上线探针占位件.pdf', 'kbfile/202610/aaaaaaaaaaaa_probe.pdf', 7, 'application/pdf')
                """, Long.parseLong(dirId));
        assertReject(meta("kbfile/202610/aaaaaaaaaaaa_probe.pdf", "application/pdf"), dirId, "KBF-0016");
        String kbFilesJson = """
                [{"path":"kbfile/202610/cccccccccccc_probe.pdf","name":"上线探针参照件.pdf","size":7,"type":"application/pdf"}]
                """;
        jdbc.update("insert into kb_file (title, cat, files) values ('上线探针参照档', '其他', cast(? as jsonb))",
                kbFilesJson);
        assertReject(meta("kbfile/202610/cccccccccccc_probe.pdf", "application/pdf"), dirId, "KBF-0016");
        // 全部拒写零 live 新增: 仅剩 jdbc 占位 1 行, 读键该目录可见该 1 行
        assertThat(jdbc.queryForObject("select count(*) from kb_dir_file where deleted = false", Long.class))
                .isEqualTo(1);
        assertThat(JsonPath.<List<?>>read(get("/api/kbfiletree"), "$.data.rows[0].files")).hasSize(1);
    }

    // ---------- 夹具 ----------

    private String createDir(String name) {
        String body = post(DIR_ADD, Map.of("name", name));
        assertThat(code(body)).isEqualTo("OK");
        return JsonPath.read(body, "$.data[0].id");
    }

    /** 上传元数据 (path/name/size/type 四键; 缺省名「上线探针件.pdf」) */
    private Map<String, Object> meta(String path, String type) {
        return Map.of("path", path, "name", "上线探针件.pdf", "size", 7, "type", type);
    }

    private void assertReject(Map<String, Object> meta, String dirId, String expected) {
        String json = post(FILE_ADD, Map.of("dirId", dirId, "files", List.of(meta)));
        assertThat(code(json)).as("code 应为 %s, 实际=%s", expected, json).isEqualTo(expected);
    }
}