package com.jc.oa;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.jc.oa.system.config.entity.SysDictDataEntity;
import com.jc.oa.system.config.entity.SysDictTypeEntity;
import com.jc.oa.system.config.mapper.SysDictDataMapper;
import com.jc.oa.system.config.mapper.SysDictTypeMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 上线线 L04 后端切片: 系统配置页四处写链里的标签 / 打款公司 / 付款时机三段
 * (POST /api/system/tagSave · /payerSave · /payTimingSave + 读键 config)。
 *
 * <p>夹具一律另起 tag_ 分类与探针简称, 不碰 SystemDictConfigTest 断言的 tag_project 与
 * payer 三行; 收尾物理删本类造的 payer 行, 保证同一临时库里别的用例不受串扰。</p>
 */
public class SystemConfigWriteChainTest extends SystemApiTestSupport {

    /** 探针标签分类: dict_name 即前端「标签管理」页签里的分类显示名 */
    private static final String PROBE_TYPE = "tag_launch_probe";
    private static final String PROBE_CAT = "上线探针标签";

    /** 探针打款公司简称 (payer 字典一行) */
    private static final String PROBE_PAYER = "上线探针公司";

    @Autowired
    SysDictTypeMapper typeMapper;

    @Autowired
    SysDictDataMapper dataMapper;

    @AfterEach
    void cleanProbeRows() {
        // 逻辑删 (本仓读路径按 status + deleted 过滤), 效果是让 payer 行数回到 3
        dataMapper.delete(Wrappers.<SysDictDataEntity>lambdaQuery()
                .eq(SysDictDataEntity::getDictType, PROBE_TYPE));
        dataMapper.delete(Wrappers.<SysDictDataEntity>lambdaQuery()
                .eq(SysDictDataEntity::getDictLabel, PROBE_PAYER));
        typeMapper.delete(Wrappers.<SysDictTypeEntity>lambdaQuery().eq(SysDictTypeEntity::getDictType, PROBE_TYPE));
    }

    /** 标签维护保存: 名称 + 标识符一并落库, 再读 bootstrap 值还在 (标识符落 dict_value) */
    @Test
    void tagSavePersistsNamesAndIdentifiers() {
        fixtureTagType();
        String cookie = loginCookie();
        JsonNode saved = postJson(cookie, "/api/system/tagSave", Map.of(
                "cat", PROBE_CAT,
                "values", List.of(Map.of("v", "1", "t", "第一批"),
                        Map.of("v", "LAUNCH_B", "t", "第二批")))).path("data");
        assertThat(saved.path("cat").asText()).isEqualTo(PROBE_CAT);
        assertThat(saved.path("values").get(0).path("v").asText()).isEqualTo("1");
        assertThat(saved.path("values").get(1).path("v").asText()).isEqualTo("LAUNCH_B");

        JsonNode reloaded = bootstrap(cookie, "DICT").path("tagVals").path(PROBE_CAT);
        assertThat(reloaded.isArray()).as("tagVals 该分类应出数组, 实际=%s", reloaded).isTrue();
        assertThat(reloaded).hasSize(2);
        assertThat(reloaded.get(0).path("t").asText()).isEqualTo("第一批");
        assertThat(reloaded.get(0).path("v").asText()).isEqualTo("1");
        assertThat(reloaded.get(1).path("t").asText()).isEqualTo("第二批");
        assertThat(reloaded.get(1).path("v").asText()).isEqualTo("LAUNCH_B");
    }

    /** 标签校验: 分类不存在 / 名称空 / 名称重复 / 标识符重复 (大小写不敏感) */
    @Test
    void tagSaveRejectsInvalidInput() {
        fixtureTagType();
        String cookie = loginCookie();
        assertThat(postJson(cookie, "/api/system/tagSave", Map.of(
                "cat", "没有这个分类", "values", List.of(Map.of("v", "1", "t", "甲")))).path("code").asText())
                .isEqualTo("SYS-0037");
        assertThat(postJson(cookie, "/api/system/tagSave", Map.of(
                "cat", PROBE_CAT, "values", List.of(Map.of("v", "1", "t", "  ")))).path("code").asText())
                .isEqualTo("SYS-0031");
        assertThat(postJson(cookie, "/api/system/tagSave", Map.of(
                "cat", PROBE_CAT, "values", List.of(Map.of("v", "1", "t", "甲"),
                        Map.of("v", "2", "t", "甲")))).path("code").asText())
                .isEqualTo("SYS-0033");
        assertThat(postJson(cookie, "/api/system/tagSave", Map.of(
                "cat", PROBE_CAT, "values", List.of(Map.of("v", "AB", "t", "甲"),
                        Map.of("v", "ab", "t", "乙")))).path("code").asText())
                .isEqualTo("SYS-0048");
    }

    /** 打款公司: 新增落 ext_json → 编辑只改全称/地址/电话 → 三种拒绝分支 */
    @Test
    void payerSaveCreatesThenEditsAndGuards() {
        String cookie = loginCookie();
        JsonNode created = postJson(cookie, "/api/system/payerSave", Map.of(
                "was", "", "shortName", PROBE_PAYER, "full", "上线探针公司全称",
                "addr", "探针路 1 号", "tel", "010-00000000")).path("data");
        assertThat(payerRow(created, PROBE_PAYER).path("full").asText()).isEqualTo("上线探针公司全称");

        JsonNode reloaded = bootstrap(cookie, "DICT").path("payerInfo");
        assertThat(payerRow(reloaded, PROBE_PAYER).path("addr").asText()).isEqualTo("探针路 1 号");

        postJson(cookie, "/api/system/payerSave", Map.of(
                "was", PROBE_PAYER, "shortName", PROBE_PAYER, "full", "改了的全称",
                "addr", "探针路 2 号", "tel", "010-11111111"));
        assertThat(payerRow(bootstrap(cookie, "DICT").path("payerInfo"), PROBE_PAYER)
                .path("full").asText()).isEqualTo("改了的全称");

        assertThat(postJson(cookie, "/api/system/payerSave", Map.of(
                "was", "", "shortName", PROBE_PAYER, "full", "重复简称",
                "addr", "", "tel", "")).path("code").asText()).isEqualTo("SYS-0038");
        assertThat(postJson(cookie, "/api/system/payerSave", Map.of(
                "was", "没有这家公司", "shortName", "新公司", "full", "全称",
                "addr", "", "tel", "")).path("code").asText()).isEqualTo("SYS-0039");
        assertThat(postJson(cookie, "/api/system/payerSave", Map.of(
                "was", PROBE_PAYER, "shortName", "换了简称", "full", "全称",
                "addr", "", "tel", "")).path("code").asText()).isEqualTo("SYS-0045");
    }

    /** 字典抽屉对 payer 编码全量覆写时不得抹掉 ext_json (打款公司的全称/地址/电话住在这里) */
    @Test
    void dictSaveOnPayerKeepsExtJson() {
        String cookie = loginCookie();
        JsonNode before = bootstrap(cookie, "DICT").path("payerInfo");
        List<String> labels = payerLabels(before);
        assertThat(labels).isNotEmpty();
        String fullBefore = before.get(0).path("full").asText();

        postJson(cookie, "/api/system/dictSave", Map.of("code", "payer", "values", labels));

        JsonNode after = bootstrap(cookie, "DICT").path("payerInfo");
        assertThat(payerLabels(after)).isEqualTo(labels);
        assertThat(after.get(0).path("full").asText()).isEqualTo(fullBefore);
    }

    /** 付款时机: 落 sys_config (读键 config) 并回显; 1~31 之外拒收 */
    @Test
    void payTimingSaveLandsInSysConfig() {
        String cookie = loginCookie();
        assertThat(bootstrap(cookie, "config").isObject()).as("读键 config 应是对象").isTrue();

        assertThat(postJson(cookie, "/api/system/payTimingSave", Map.of("day", 20)).path("data").asInt())
                .isEqualTo(20);
        assertThat(bootstrap(cookie, "config").path("settle.expected_day").asText()).isEqualTo("20");

        assertThat(postJson(cookie, "/api/system/payTimingSave", Map.of("day", 31)).path("data").asInt())
                .isEqualTo(31);
        assertThat(bootstrap(cookie, "config").path("settle.expected_day").asText()).isEqualTo("31");

        assertThat(postJson(cookie, "/api/system/payTimingSave", Map.of("day", 0)).path("code").asText())
                .isEqualTo("SYS-0040");
        assertThat(postJson(cookie, "/api/system/payTimingSave", Map.of("day", 32)).path("code").asText())
                .isEqualTo("SYS-0040");
    }

    /** 造探针标签分类 (tag_ 前缀类型, dict_name = 页面显示名) */
    private void fixtureTagType() {
        typeMapper.delete(Wrappers.<SysDictTypeEntity>lambdaQuery().eq(SysDictTypeEntity::getDictType, PROBE_TYPE));
        SysDictTypeEntity type = new SysDictTypeEntity();
        type.setDictType(PROBE_TYPE);
        type.setDictName(PROBE_CAT);
        type.setStatus(0);
        typeMapper.insert(type);
    }

    private JsonNode payerRow(JsonNode payerInfo, String shortName) {
        for (JsonNode row : payerInfo) {
            if (shortName.equals(row.path("short").asText())) {
                return row;
            }
        }
        throw new AssertionError("payerInfo 里没有简称 " + shortName + ", 实际=" + payerInfo);
    }

    private List<String> payerLabels(JsonNode payerInfo) {
        return payerInfo.findValuesAsText("short");
    }
}
