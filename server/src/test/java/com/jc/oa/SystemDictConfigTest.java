package com.jc.oa;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.jc.oa.system.config.entity.SysDictDataEntity;
import com.jc.oa.system.config.entity.SysDictTypeEntity;
import com.jc.oa.system.config.mapper.SysDictDataMapper;
import com.jc.oa.system.config.mapper.SysDictTypeMapper;
import com.jc.oa.system.config.service.DictService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * D-sys 字典切片冒烟 (契约 docs/api-contracts/system.md §1.1/§2):
 * DICT 白名单键 + {t,v} 形状判定 + 全量覆写保存与内部码保留 + 派生键 tagVals/payerInfo + 校验错误码。
 */
public class SystemDictConfigTest extends SystemApiTestSupport {

    @Autowired
    SysDictTypeMapper typeMapper;

    @Autowired
    SysDictDataMapper dataMapper;

    /** 抓包 DICT 的 19 个展示类编码恒定出现 (V31 后由 seed 或页面写入灌值, 空值出 []) */
    @Test
    void dictWhitelistKeysAlwaysPresent() {
        JsonNode dict = bootstrap(loginCookie(), "DICT");
        assertThat(dict.isObject()).isTrue();
        for (String code : DictService.DISPLAY_CODES) {
            assertThat(dict.has(code)).as("DICT 缺少键 %s", code).isTrue();
        }
        assertThat(dict.path("unit").isArray()).isTrue();
    }

    /** 抽屉保存 = 全量覆写并保序; 回灌 data 与再读 bootstrap 一致 */
    @Test
    void dictSaveOverwritesValuesInOrder() {
        String cookie = loginCookie();
        JsonNode saved = postJson(cookie, "/api/system/dictSave",
                Map.of("code", "unit", "values", List.of("条", "张", "帧", "分钟", "小时")))
                .path("data");
        assertThat(saved.path("code").asText()).isEqualTo("unit");
        assertThat(saved.path("name").asText()).isEqualTo("计价单位");
        assertThat(texts(saved.path("values"))).containsExactly("条", "张", "帧", "分钟", "小时");

        JsonNode again = postJson(cookie, "/api/system/dictSave",
                Map.of("code", "unit", "values", List.of("条", "张")));
        assertThat(texts(again.path("data").path("values"))).containsExactly("条", "张");
        assertThat(texts(bootstrap(cookie, "DICT").path("unit"))).containsExactly("条", "张");
    }

    /** label≠value 的字典输出 {t,v}; 覆写时同标签保留原内部码, 新标签 value 回落 label */
    @Test
    void codedDictKeepsInternalValueOnSave() {
        // Map.of 不保证顺序，而 dict_sort 决定 DICT 数组顺序，所以夹具用有序可变参数
        fixtureDict("testCaseDict", "测试编码字典", "甲方案", "CODE_A", "乙方案", "CODE_B");
        String cookie = loginCookie();
        JsonNode coded = bootstrap(cookie, "DICT").path("testCaseDict");
        assertThat(coded.get(0).path("t").asText()).isEqualTo("甲方案");
        assertThat(coded.get(0).path("v").asText()).isEqualTo("CODE_A");
        assertThat(coded.get(1).path("t").asText()).isEqualTo("乙方案");
        assertThat(coded.get(1).path("v").asText()).isEqualTo("CODE_B");

        JsonNode saved = postJson(cookie, "/api/system/dictSave",
                Map.of("code", "testCaseDict", "values", List.of("乙方案改名", "甲方案"))).path("data");
        assertThat(texts(saved.path("values"))).containsExactly("乙方案改名", "甲方案");

        JsonNode after = bootstrap(cookie, "DICT").path("testCaseDict");
        assertThat(after.get(0).path("t").asText()).isEqualTo("乙方案改名");
        // CT1 v 语义: 该行 dict_value 回落=label (无真内部码) → v 取 dict_code, 未补填为 null (前端 keys 空=可补填)
        assertThat(after.get(0).path("v").isNull()).isTrue();
        assertThat(after.get(1).path("t").asText()).isEqualTo("甲方案");
        assertThat(after.get(1).path("v").asText()).isEqualTo("CODE_A");
    }

    /** keyed 先行刀 S1: KEYED_CODES 集合内字典 (assetOrg/assetCat) 每行追加 id (行主键, Long 走 JSON 串)
     *  与 c (英文标识, 空出空串); 集合外四形零变化 —— plain 有码 {t,v} / plain 无码字符串 / payWay {t,v} /
     *  tagVals 均不出 id/c (硬判据: 非 keyed 输出零变化) */
    @Test
    void keyedDictRowsExposeIdAndCode() {
        String cookie = loginCookie();
        // keyed 集合内: 空码行走空串 (第二行 c=""), id 正数即 BaseEntity 行主键回填
        fixtureKeyedDict("assetOrg", "公司 / 子公司", "总公司", "01", "ZGS", "分公司", "02", null);
        JsonNode keyed = bootstrap(cookie, "DICT").path("assetOrg");
        assertThat(keyed.get(0).path("id").asText()).as("id=行主键, Long 串行化非空").isNotEmpty();
        assertThat(Long.parseLong(keyed.get(0).path("id").asText())).isPositive();
        assertThat(keyed.get(0).path("c").asText()).isEqualTo("ZGS");
        assertThat(keyed.get(1).path("c").asText()).isEmpty();
        // plain 有码: {t,v} 对象, 不含 id/c
        postJson(cookie, "/api/system/dictSave", Map.of(
                "code", "unit", "values", List.of("条", "张"), "codes", List.of("pcs", "sheet")));
        JsonNode plainCoded = bootstrap(cookie, "DICT").path("unit");
        assertThat(plainCoded.get(0).path("v").asText()).isEqualTo("pcs");
        assertThat(plainCoded.get(0).has("id")).isFalse();
        assertThat(plainCoded.get(0).has("c")).isFalse();
        // plain 无码 (label==value): 字符串数组原形
        fixtureDict("s1BareDict", "裸枚举", "甲", "甲", "乙", "乙");
        assertThat(texts(bootstrap(cookie, "DICT").path("s1BareDict"))).containsExactly("甲", "乙");
        // payWay (真内部码): {t,v} 不含 id/c
        fixtureDict("payWay", "付款时机", "月中全付", "MONTHLY_MID", "月末全付", "MONTHLY_END");
        JsonNode payWay = bootstrap(cookie, "DICT").path("payWay");
        assertThat(payWay.get(0).path("t").asText()).isEqualTo("月中全付");
        assertThat(payWay.get(0).path("v").asText()).isEqualTo("MONTHLY_MID");
        assertThat(payWay.get(0).has("id")).isFalse();
        assertThat(payWay.get(0).has("c")).isFalse();
        // tagVals: {t,v} 同样不含 id/c
        fixtureDict("tag_s1probe", "S1探针标签", "标注", "TAG_BIAOZHU");
        JsonNode tagVal = bootstrap(cookie, "DICT").path("tagVals").path("S1探针标签");
        assertThat(tagVal.get(0).path("t").asText()).isEqualTo("标注");
        assertThat(tagVal.get(0).has("id")).isFalse();
        assertThat(tagVal.get(0).has("c")).isFalse();
    }

    /** 执行环节字典值不能带 +/＋ (复合环节须拆成原子环节); dictSave / dictAppend 双入口兜底 */
    @Test
    void acceptStageRejectsPlusSign() {
        fixtureDict("acceptStage", "验收环节", "标注", "标注");
        String cookie = loginCookie();
        JsonNode saved = postJson(cookie, "/api/system/dictSave",
                Map.of("code", "acceptStage", "values", List.of("标注", "标+检")));
        assertThat(saved.path("code").asText()).isEqualTo("SYS-0066");
        JsonNode savedFullWidth = postJson(cookie, "/api/system/dictSave",
                Map.of("code", "acceptStage", "values", List.of("标注", "标＋检")));
        assertThat(savedFullWidth.path("code").asText()).isEqualTo("SYS-0066");
        JsonNode appended = postJson(cookie, "/api/system/dictAppend",
                Map.of("code", "acceptStage", "label", "标+检"));
        assertThat(appended.path("code").asText()).isEqualTo("SYS-0066");
        assertThat(texts(bootstrap(cookie, "DICT").path("acceptStage"))).doesNotContain("标+检", "标＋检");
    }

    /** 校验: 空值 / 重复值 / 未知字典编码 (类型不存在时不自动建类型) */
    @Test
    void dictSaveRejectsInvalidInput() {
        String cookie = loginCookie();
        assertThat(postJson(cookie, "/api/system/dictSave",
                Map.of("code", "unit", "values", List.of("条", "  "))).path("code").asText())
                .isEqualTo("SYS-0031");
        assertThat(postJson(cookie, "/api/system/dictSave",
                Map.of("code", "unit", "values", List.of("条", "条"))).path("code").asText())
                .isEqualTo("SYS-0033");
        assertThat(postJson(cookie, "/api/system/dictSave",
                Map.of("code", "noSuchDict", "values", List.of("x"))).path("code").asText())
                .isEqualTo("SYS-0030");
        assertThat(bootstrap(cookie, "DICT").has("noSuchDict")).isFalse();
    }

    /** 派生子键: tagVals (tag_ 前缀类型) 与 payerInfo (V5 遗留 pay_company ext_json 回落) */
    @Test
    void tagAndPayerDerivedKeys() {
        fixtureDict("tag_project", "项目标签", "图像标注", "图像标注", "ISO 认证", "ISO 认证");
        JsonNode dict = bootstrap(loginCookie(), "DICT");
        assertThat(texts(dict.path("tagVals").path("项目标签"))).containsExactly("图像标注", "ISO 认证");
        assertThat(dict.path("tagVals").has("客户标签")).as("空分类不进 tagVals").isFalse();

        JsonNode payerInfo = dict.path("payerInfo");
        assertThat(payerInfo).hasSize(3);
        assertThat(payerInfo.get(0).path("short").asText()).isEqualTo("镇江嘉创");
        assertThat(payerInfo.get(0).path("full").asText()).isEqualTo("镇江嘉创");
    }

    /** CT1: 条目英文标识 (dict_code) 落列 + bootstrap {t,v} 回显 + 缺省/空码按同 label 保留 */
    @Test
    void dictCodesRoundTripAndPreserve() {
        String cookie = loginCookie();
        // 带 codes 保存 → 普通字典出对象数组, v=英文标识
        JsonNode saved = postJson(cookie, "/api/system/dictSave", Map.of(
                "code", "unit", "values", List.of("条", "张"), "codes", List.of("pcs", "sheet"))).path("data");
        assertThat(texts(saved.path("values"))).containsExactly("条", "张");
        JsonNode after = bootstrap(cookie, "DICT").path("unit");
        assertThat(after.get(0).path("t").asText()).isEqualTo("条");
        assertThat(after.get(0).path("v").asText()).isEqualTo("pcs");
        assertThat(after.get(1).path("v").asText()).isEqualTo("sheet");
        // 不带 codes 重存 (旧调用方形状): 同 label 保留已补填的标识
        postJson(cookie, "/api/system/dictSave", Map.of("code", "unit", "values", List.of("条", "张", "帧")));
        JsonNode kept = bootstrap(cookie, "DICT").path("unit");
        assertThat(kept.get(0).path("v").asText()).isEqualTo("pcs");
        assertThat(kept.get(1).path("v").asText()).isEqualTo("sheet");
        assertThat(kept.get(2).path("v").isNull()).isTrue();
        // 同批标识重复 (忽略大小写) 拒
        assertThat(postJson(cookie, "/api/system/dictSave", Map.of(
                "code", "unit", "values", List.of("条", "张"), "codes", List.of("PCS", "pcs")))
                .path("code").asText()).isEqualTo("SYS-0056");
        // 格式非法拒
        assertThat(postJson(cookie, "/api/system/dictSave", Map.of(
                "code", "unit", "values", List.of("条"), "codes", List.of("bad key!")))
                .path("code").asText()).isEqualTo("SYS-0052");
    }

    /** CT1②: 新建字典类型 (挂现成 dict 写点) + 查重/前缀/格式拒 + dictTypes 键下发 */
    @Test
    void dictTypeSaveCreatesTypeAndCatalog() {
        String cookie = loginCookie();
        JsonNode created = postJson(cookie, "/api/system/dictTypeSave",
                Map.of("dictName", "教育程度", "dictType", "eduLevel")).path("data");
        assertThat(created.path("code").asText()).isEqualTo("eduLevel");
        assertThat(created.path("name").asText()).isEqualTo("教育程度");
        // dictTypes 键含新建类型 (含中文名, 前端 DICT_ROWS 常量外补行)
        JsonNode catalog = bootstrap(cookie, "dictTypes");
        boolean found = false;
        for (JsonNode row : catalog) {
            if ("eduLevel".equals(row.path("code").asText())) {
                found = "教育程度".equals(row.path("name").asText());
            }
        }
        assertThat(found).as("dictTypes 缺新建类型 eduLevel").isTrue();
        // 新类型可正常覆写值 (类型存在性由 requireType 认)
        assertThat(postJson(cookie, "/api/system/dictSave",
                Map.of("code", "eduLevel", "values", List.of("本科"))).path("code").asText()).isEqualTo("OK");
        // 查重 / tag_ 前缀 / 格式非法
        assertThat(postJson(cookie, "/api/system/dictTypeSave",
                Map.of("dictName", "重复", "dictType", "eduLevel")).path("code").asText()).isEqualTo("SYS-0054");
        assertThat(postJson(cookie, "/api/system/dictTypeSave",
                Map.of("dictName", "前缀", "dictType", "tag_x")).path("code").asText()).isEqualTo("SYS-0055");
        assertThat(postJson(cookie, "/api/system/dictTypeSave",
                Map.of("dictName", "格式", "dictType", "9bad")).path("code").asText()).isEqualTo("SYS-0052");
    }

    /** 字典类型改名 (2026-11-12): 只改显示名, 编码与字典值不动; tag_ 前缀与未知编码拒 */
    @Test
    void dictTypeRenameChangesNameOnly() {
        String cookie = loginCookie();
        fixtureDict("renameDemo", "老名字", "甲", "A");
        JsonNode renamed = postJson(cookie, "/api/system/dictTypeRename",
                Map.of("dictType", "renameDemo", "dictName", "新名字")).path("data");
        assertThat(renamed.path("code").asText()).isEqualTo("renameDemo");
        assertThat(renamed.path("name").asText()).isEqualTo("新名字");
        // 目录与 DICT 读侧立刻反映新名, 编码不变
        boolean found = false;
        for (JsonNode row : bootstrap(cookie, "dictTypes")) {
            if ("renameDemo".equals(row.path("code").asText())) {
                found = "新名字".equals(row.path("name").asText());
            }
        }
        assertThat(found).as("dictTypes 未反映改名").isTrue();
        // 字典值不受改名影响 (引用锚是编码)
        assertThat(bootstrap(cookie, "DICT").path("renameDemo").isArray()).isTrue();
        // tag_ 前缀拒 (名称即标签分类业务键) / 未知编码拒 / 名称空拒
        assertThat(postJson(cookie, "/api/system/dictTypeRename",
                Map.of("dictType", "tag_project", "dictName", "改标签")).path("code").asText()).isEqualTo("SYS-0055");
        assertThat(postJson(cookie, "/api/system/dictTypeRename",
                Map.of("dictType", "noSuchType", "dictName", "随便")).path("code").asText()).isEqualTo("SYS-0030");
        assertThat(postJson(cookie, "/api/system/dictTypeRename",
                Map.of("dictType", "renameDemo", "dictName", "  ")).path("code").asText()).isNotEqualTo("OK");
        typeMapper.delete(Wrappers.<SysDictTypeEntity>lambdaQuery().eq(SysDictTypeEntity::getDictType, "renameDemo"));
        dataMapper.delete(Wrappers.<SysDictDataEntity>lambdaQuery().eq(SysDictDataEntity::getDictType, "renameDemo"));
    }

    /** 造字典夹具: 先清同名类型与行, 再按有序 label/value 可变参数建类型与数据 */
    private void fixtureDict(String code, String name, String... labelValuePairs) {
        assertThat(labelValuePairs.length % 2).as("入参须成对: label, value").isZero();
        dataMapper.delete(Wrappers.<SysDictDataEntity>lambdaQuery().eq(SysDictDataEntity::getDictType, code));
        typeMapper.delete(Wrappers.<SysDictTypeEntity>lambdaQuery().eq(SysDictTypeEntity::getDictType, code));
        SysDictTypeEntity type = new SysDictTypeEntity();
        type.setDictName(name);
        type.setDictType(code);
        type.setStatus(0);
        typeMapper.insert(type);
        int sort = 10;
        for (int i = 0; i < labelValuePairs.length; i += 2) {
            SysDictDataEntity row = new SysDictDataEntity();
            row.setDictType(code);
            row.setDictLabel(labelValuePairs[i]);
            row.setDictValue(labelValuePairs[i + 1]);
            row.setDictSort(sort);
            row.setStatus(0);
            row.setIsDefault(Boolean.FALSE);
            dataMapper.insert(row);
            sort += 10;
        }
    }

    /** 造 keyed 夹具 (CT5): 按 V41 seed 形 label/value/dictCode 三元组建行 (类型清场与建型走 fixtureDict 空参) */
    private void fixtureKeyedDict(String code, String name, String... triples) {
        assertThat(triples.length % 3).as("入参须三元: label, value, dictCode").isZero();
        fixtureDict(code, name);
        int sort = 10;
        for (int i = 0; i < triples.length; i += 3) {
            SysDictDataEntity row = new SysDictDataEntity();
            row.setDictType(code);
            row.setDictLabel(triples[i]);
            row.setDictValue(triples[i + 1]);
            row.setDictCode(triples[i + 2]);
            row.setDictSort(sort);
            row.setStatus(0);
            row.setIsDefault(Boolean.FALSE);
            dataMapper.insert(row);
            sort += 10;
        }
    }
}
