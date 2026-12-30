package com.jc.oa;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.jc.oa.system.config.entity.SysDictDataEntity;
import com.jc.oa.system.config.entity.SysDictTypeEntity;
import com.jc.oa.system.config.mapper.SysDictDataMapper;
import com.jc.oa.system.config.mapper.SysDictTypeMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * S2 写侧并轨冒烟 (keyed 先行刀, 自 SystemDictConfigTest 顶格拆出 —— 主类 FileLength 300):
 * codes 一律落 dict_code / dict_value 纯保留轨 (覆写轨) / 同批查重统一查 dict_code / 响应回行含真 id;
 * S2b 行级 diff: 改名保 id / 缺行真删 / 新行新 id (ids 缺省=覆写兼容窗口, 现有用例即钉);
 * S2c (2026-11-10 生产 SYS-500 根修): diff 轨 dict_value 影子化跟随 label, 覆写轨批内撞值 SYS-0059。
 * 夹具照主类 fixtureKeyedDict 另持一份 (第二份拷贝容忍, 收敛等 plain 系列刀统一测试底座)。
 */
public class SystemDictKeyedWriteTest extends SystemApiTestSupport {

    @Autowired
    SysDictTypeMapper typeMapper;

    @Autowired
    SysDictDataMapper dataMapper;

    /** S2 并轨 (原 CT5 keyed 轨语义退役, 2026-10-19): codes 一律落 dict_code (前端全量送 codes 路径),
     *  dict_value 不再从请求收 —— 走纯保留轨: 不改名行 (同 label) 两位码保留, 改名/新增行回落 label
     *  (漂移无害已裁决, uk 兜底)。覆写后响应回行 rows 含真行 id (前端本地合并)。 */
    @Test
    void keyedDictSavesCodesToDictCodeAndEchoesRows() {
        String cookie = loginCookie();
        fixtureKeyedDict("keyedCaseDict", "键值测试字典",
                "笔记本", "01", "BJBDN", "台式机", "02", "TSJ");
        // 前端全量送 codes 路径: 行1 改标识+改名, 行2 原样 —— codes 落 dict_code, 来者不拒
        JsonNode saved = postJson(cookie, "/api/system/dictSave", Map.of(
                "code", "keyedCaseDict",
                "values", List.of("笔记本电脑", "台式机"),
                "codes", List.of("BJBDN2", "TSJ"))).path("data");
        List<SysDictDataEntity> rows = keyedRows("keyedCaseDict");
        assertThat(rows.get(0).getDictCode()).isEqualTo("BJBDN2");
        assertThat(rows.get(1).getDictCode()).isEqualTo("TSJ");
        // dict_value 保留轨: 行2 未改名 (同 label) 两位码 02 照旧; 行1 改名回落 label
        assertThat(rows.get(0).getDictValue()).isEqualTo("笔记本电脑");
        assertThat(rows.get(1).getDictValue()).isEqualTo("02");
        // 响应回行含真行 id (Long 出 JSON 串) 与 label/value/code, 顺序照 dict_sort
        assertThat(saved.path("rows").isArray()).isTrue();
        assertThat(saved.path("rows").size()).isEqualTo(2);
        assertThat(saved.path("rows").get(0).path("id").asText())
                .isEqualTo(String.valueOf(rows.get(0).getId()));
        assertThat(saved.path("rows").get(0).path("label").asText()).isEqualTo("笔记本电脑");
        assertThat(saved.path("rows").get(0).path("value").asText()).isEqualTo("笔记本电脑");
        assertThat(saved.path("rows").get(0).path("code").asText()).isEqualTo("BJBDN2");
        assertThat(saved.path("rows").get(1).path("value").asText()).isEqualTo("02");
        // values 字段照旧回灌 (前端现合并吃它, W1 切 rows 后再议退役)
        assertThat(texts(saved.path("values"))).containsExactly("笔记本电脑", "台式机");
    }

    /** S2 兼容路径: 不带 codes 的旧调用方 —— 英文标识按同 label 保留不丢; 新增行 value=label、
     *  未动老行 value=两位码保留 (S3 前读侧 keyed v 语义不受覆写破坏) */
    @Test
    void keyedDictPreservesCodeByLabelWithoutCodes() {
        String cookie = loginCookie();
        fixtureKeyedDict("keyedCaseDict", "键值测试字典",
                "笔记本", "01", "BJBDN", "台式机", "02", "TSJ");
        // 不带 codes 重存 (旧调用方形状): 新增「服务器」行, 两老行标识按同 label 保留
        postJson(cookie, "/api/system/dictSave", Map.of(
                "code", "keyedCaseDict",
                "values", List.of("笔记本", "台式机", "服务器 / 存储")));
        List<SysDictDataEntity> rows = keyedRows("keyedCaseDict");
        assertThat(rows.get(0).getDictCode()).isEqualTo("BJBDN");
        assertThat(rows.get(1).getDictCode()).isEqualTo("TSJ");
        assertThat(rows.get(2).getDictCode()).isNull();
        // value 保留轨: 未动老行两位码照旧, 新增行回落 label
        assertThat(rows.get(0).getDictValue()).isEqualTo("01");
        assertThat(rows.get(1).getDictValue()).isEqualTo("02");
        assertThat(rows.get(2).getDictValue()).isEqualTo("服务器 / 存储");
    }

    /** S2 查重并轨: 同批 dict_code 重复 (忽略大小写) 全轨统一拒 SYS-0056 (原 keyed 轨查 dict_value 的分叉退役) */
    @Test
    void keyedDictRejectsDuplicateCodesInBatch() {
        String cookie = loginCookie();
        fixtureKeyedDict("keyedCaseDict", "键值测试字典", "笔记本", "01", "BJBDN", "台式机", "02", "TSJ");
        assertThat(postJson(cookie, "/api/system/dictSave", Map.of(
                "code", "keyedCaseDict", "values", List.of("a", "b"), "codes", List.of("NEW", "new")))
                .path("code").asText()).isEqualTo("SYS-0056");
    }

    /** S2b 行级 diff (W1 实证覆写=删+插致行 id 每存必换, id 引用稳定性前提): 改名+改标识走 UPDATE 保行 id,
     *  其余行 id 不变。S2c (2026-11-10 生产 SYS-500 根修) 换格登记: dict_value 影子化跟随 label
     *  (原钉「value 一律不动」是残留祸源 —— 引用锚行 id / 资产编号吃 dict_code, value 无独立语义),
     *  未改名行 (行2 台式机) 同批影子化 value=02→台式机, 下次保存自愈历史残留 */
    @Test
    void keyedDiffSaveKeepsRowIdsOnRename() {
        String cookie = loginCookie();
        // diff 分支按 KEYED_CODES 单源集合认码, 夹具须用真 keyed 码 (照 S1 形状钉用 assetOrg)
        fixtureKeyedDict("assetOrg", "公司 / 子公司",
                "笔记本", "01", "BJBDN", "台式机", "02", "TSJ");
        List<Long> before = keyedRows("assetOrg").stream().map(SysDictDataEntity::getId).toList();
        postJson(cookie, "/api/system/dictSave", Map.of(
                "code", "assetOrg",
                "values", List.of("笔记本电脑", "台式机"),
                "codes", List.of("BJBDN2", "TSJ"),
                "ids", List.of(String.valueOf(before.get(0)), String.valueOf(before.get(1)))));
        List<SysDictDataEntity> rows = keyedRows("assetOrg");
        assertThat(rows).extracting(SysDictDataEntity::getId).containsExactly(before.get(0), before.get(1));
        assertThat(rows.get(0).getDictLabel()).isEqualTo("笔记本电脑");
        assertThat(rows.get(0).getDictCode()).isEqualTo("BJBDN2");
        assertThat(rows.get(0).getDictValue()).isEqualTo("笔记本电脑");
        assertThat(rows.get(1).getDictValue()).isEqualTo("台式机");
    }

    /** S2c 覆写轨批内撞值 SYS-0059 (2026-11-10 生产 SYS-500 根修): 本轨 delete-then-insert 只对同批,
     *  存量行 A 的保留 value (乙) 撞新行 label 回落 (乙) —— 预检转业务码, 事务回滚不再漏裸 SYS-500 */
    @Test
    void overwriteSaveRejectsBatchValueCollision() {
        String cookie = loginCookie();
        fixtureKeyedDict("unitCase", "单位", "甲", "乙", "JIA");
        assertThat(postJson(cookie, "/api/system/dictSave", Map.of(
                "code", "unitCase", "values", List.of("甲", "乙")))
                .path("code").asText()).isEqualTo("SYS-0059");
    }

    /** S2b 全量 diff 删语义: 存量行 id 不在送入集 → 该行被删, 送入行 id 不变 (「已存不可删」由前端拦,
     *  后端语义自然生效 = 与覆写等强) */
    @Test
    void keyedDiffSaveDeletesRowsMissingFromPayload() {
        String cookie = loginCookie();
        fixtureKeyedDict("assetOrg", "公司 / 子公司",
                "笔记本", "01", "BJBDN", "台式机", "02", "TSJ", "服务器", "03", "FWQ");
        List<Long> before = keyedRows("assetOrg").stream().map(SysDictDataEntity::getId).toList();
        postJson(cookie, "/api/system/dictSave", Map.of(
                "code", "assetOrg",
                "values", List.of("笔记本", "台式机"),
                "codes", List.of("BJBDN", "TSJ"),
                "ids", List.of(String.valueOf(before.get(0)), String.valueOf(before.get(1)))));
        List<SysDictDataEntity> rows = keyedRows("assetOrg");
        assertThat(rows).extracting(SysDictDataEntity::getId).containsExactly(before.get(0), before.get(1));
    }

    /** S2b 新增行: 无 id → INSERT (value=label, identity 自取), 响应回行 id 与库一致、存量行 id 不变 */
    @Test
    void keyedDiffSaveInsertsWithFreshIdAndEchoesRows() {
        String cookie = loginCookie();
        fixtureKeyedDict("assetOrg", "公司 / 子公司",
                "笔记本", "01", "BJBDN", "台式机", "02", "TSJ");
        List<Long> before = keyedRows("assetOrg").stream().map(SysDictDataEntity::getId).toList();
        JsonNode saved = postJson(cookie, "/api/system/dictSave", Map.of(
                "code", "assetOrg",
                "values", List.of("笔记本", "台式机", "服务器 / 存储"),
                "codes", List.of("BJBDN", "TSJ", "FWQ"),
                "ids", List.of(String.valueOf(before.get(0)), String.valueOf(before.get(1)), ""))).path("data");
        List<SysDictDataEntity> rows = keyedRows("assetOrg");
        assertThat(rows).extracting(SysDictDataEntity::getId).startsWith(before.get(0), before.get(1));
        assertThat(rows.get(2).getId()).isNotIn(before);
        assertThat(rows.get(2).getDictLabel()).isEqualTo("服务器 / 存储");
        assertThat(rows.get(2).getDictValue()).isEqualTo("服务器 / 存储");
        assertThat(rows.get(2).getDictCode()).isEqualTo("FWQ");
        // 响应回行 (sort 序) id 与库一致: 存量两行 + 新行
        assertThat(saved.path("rows").size()).isEqualTo(3);
        assertThat(saved.path("rows").get(2).path("id").asText())
                .isEqualTo(String.valueOf(rows.get(2).getId()));
        assertThat(saved.path("rows").get(0).path("id").asText())
                .isEqualTo(String.valueOf(before.get(0)));
    }

    private List<SysDictDataEntity> keyedRows(String code) {
        return dataMapper.selectList(Wrappers.<SysDictDataEntity>lambdaQuery()
                .eq(SysDictDataEntity::getDictType, code)
                .orderByAsc(SysDictDataEntity::getDictSort));
    }

    /** 造 keyed 夹具 (CT5): 按 V41 seed 形 label/value/dictCode 三元组建行 (清场与建型内联, 不依主类夹具) */
    private void fixtureKeyedDict(String code, String name, String... triples) {
        assertThat(triples.length % 3).as("入参须三元: label, value, dictCode").isZero();
        dataMapper.delete(Wrappers.<SysDictDataEntity>lambdaQuery().eq(SysDictDataEntity::getDictType, code));
        typeMapper.delete(Wrappers.<SysDictTypeEntity>lambdaQuery().eq(SysDictTypeEntity::getDictType, code));
        SysDictTypeEntity type = new SysDictTypeEntity();
        type.setDictName(name);
        type.setDictType(code);
        type.setStatus(0);
        typeMapper.insert(type);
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
