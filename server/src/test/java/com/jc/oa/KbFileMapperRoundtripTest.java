package com.jc.oa;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jc.oa.common.base.OperatorHolder;
import com.jc.oa.kbfile.entity.KbFileEntity;
import com.jc.oa.kbfile.mapper.KbFileMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * KB1 kb_file 骨架 roundtrip 钉 (任务计划 2026-10-19 刀③): insert→select 一条,
 * 钉 files JSONB 数组经 JsonbTypeHandler 保真 + 审计列自动填充 (OperatorHolder 有会话填操作人,
 * createdAt/updatedAt 恒填) + @TableLogic deleted 默认 false。物理清表 (临时库被同 JVM 测试类共享)。
 */
class KbFileMapperRoundtripTest extends OaIntegrationTest {

    private static final String FILES_JSON =
            "[{\"path\":\"kbfile/202610/abc123def456_contract.pdf\",\"name\":\"合同.pdf\","
                    + "\"size\":1024,\"type\":\"application/pdf\"}]";

    @Autowired
    private KbFileMapper kbFileMapper;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ObjectMapper json;

    @AfterEach
    void cleanTable() {
        cleanTables("kb_file");
        OperatorHolder.clear();
    }

    @Test
    void insertSelectRoundtripKeepsJsonbFilesAndAuditColumns() throws Exception {
        OperatorHolder.set(42L);
        KbFileEntity row = new KbFileEntity();
        row.setTitle("VI 源文件包");
        row.setCat("VI 源文件");
        row.setNote("2026 秋季展会用");
        row.setFiles(FILES_JSON);
        assertThat(kbFileMapper.insert(row)).isEqualTo(1);
        assertThat(row.getId()).isNotNull();

        KbFileEntity back = kbFileMapper.selectById(row.getId());
        assertThat(back).isNotNull();
        assertThat(back.getTitle()).isEqualTo("VI 源文件包");
        assertThat(back.getCat()).isEqualTo("VI 源文件");
        assertThat(back.getNote()).isEqualTo("2026 秋季展会用");
        // jsonb 不保字面串 (PG 规范化键序/空格), 钉语义保真: 解析后逐键相等
        assertThat(json.readTree(back.getFiles())).isEqualTo(json.readTree(FILES_JSON));
        assertThat(back.getFiles()).contains("\"kbfile/202610/abc123def456_contract.pdf\"");
        assertThat(back.getCreatedBy()).isEqualTo(42L);
        assertThat(back.getUpdatedBy()).isEqualTo(42L);
        assertThat(back.getCreatedAt()).isNotNull();
        assertThat(back.getUpdatedAt()).isNotNull();
        assertThat(back.getDeleted()).isFalse();
    }
}
