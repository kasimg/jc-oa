package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.jc.oa.common.web.BizException;
import com.jc.oa.common.web.CommonErrorCode;
import com.jc.oa.system.config.entity.SysDictDataEntity;
import com.jc.oa.system.config.entity.SysDictTypeEntity;
import com.jc.oa.system.config.mapper.SysDictDataMapper;
import com.jc.oa.system.config.mapper.SysDictTypeMapper;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

/**
 * 字典快捷入口追加端点 (CT5 二期 T1): POST /api/system/dictAppend 闸 = dict.add ∨ dict (2026-11-10
 * 对齐三期文档/前端 hasAnyPoint 口径, 原单 dict.add 是偏离方) —— 无点 403 / 持任一点放行 / admin 基线恒通;
 * plain 尾插走覆写轨 (重名 SYS-0033 / 格式 SYS-0052 / 未知码 SYS-0030);
 * keyed INSERT-only 存量行 id 一个不动一行不删 (ident 必填 SYS-0057 / 撞码忽略大小写 SYS-0056 /
 * label 撞存量内部值 SYS-0059 〔S2c, 2026-11-10 生产 SYS-500 根修〕);
 * coded payWay / payer 轨拒 (SYS-0058); tag_ 前缀 (tag_project) 三期翻案 CT5 二期 F117, 同落 plain
 * 覆写轨 (行 id 全换无害 / 标识可选照标签管理页)。复用 KbFileTestSupport 账号与载体助手
 * (seedRoleCarrier 第三份收敛, 不再自持拷贝)。
 */
public class SystemDictAppendTest extends KbFileTestSupport {

    private static final String APPEND = "/api/system/dictAppend";

    @Autowired
    SysDictTypeMapper typeMapper;

    @Autowired
    SysDictDataMapper dataMapper;

    private String adminCookie;

    /** fixtureDict 清场前快照 (code → 两表行 jsonb), @AfterEach 原样还回 —— 清场是按 code
     *  无差删除, 会抹掉迁移种行 (payer 三行等); 只删不还则跑在其后的域见行数塌缩
     *  (SystemDictConfigTest#tagAndPayerDerivedKeys, 2026-10-22 Mac 执行序债定凶) */
    private final Map<String, String> typeSnapshots = new LinkedHashMap<>();

    private final Map<String, String> dataSnapshots = new LinkedHashMap<>();
    private String noneCookie;

    @BeforeEach
    void establishSessions() {
        adminCookie = asUserWithRole("dict_ap_admin", "字典快捷·管理员", "admin");
        noneCookie = asUserWithRole("dict_ap_none", "字典快捷·无点", "dictapstaff");
    }

    @AfterEach
    void cleanup() {
        // fixtureDict 清场过的 code: 删现态 → 快照原样还回 (迁移行/他类行都在; 探针 code 快照即空)
        // 删必须物理删: mapper.delete 走 @TableLogic 逻辑删, 行还在会撞快照行的主键
        for (String code : typeSnapshots.keySet()) {
            jdbc.update("delete from sys_dict_data where dict_type = ?", code);
            jdbc.update("delete from sys_dict_type where dict_type = ?", code);
            jdbc.update("insert into sys_dict_type OVERRIDING SYSTEM VALUE "
                    + "select * from jsonb_populate_recordset(null::sys_dict_type, ?::jsonb)",
                    typeSnapshots.get(code));
            jdbc.update("insert into sys_dict_data OVERRIDING SYSTEM VALUE "
                    + "select * from jsonb_populate_recordset(null::sys_dict_data, ?::jsonb)",
                    dataSnapshots.get(code));
        }
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id = "
                + "(select id from sys_role where role_key = 'dictapstaff')");
        jdbc.update("delete from sys_user_role where role_id = "
                + "(select id from sys_role where role_key = 'dictapstaff')");
        jdbc.update("delete from sys_user where username = 'dict_ap_none'");
        jdbc.update("delete from sys_role where role_key = 'dictapstaff'");
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id = "
                + "(select id from sys_role where role_key = 'dictapdict')");
        jdbc.update("delete from sys_user_role where role_id = "
                + "(select id from sys_role where role_key = 'dictapdict')");
        jdbc.update("delete from sys_user where username = 'dict_ap_dict'");
        jdbc.update("delete from sys_role where role_key = 'dictapdict'");
    }

    @Test
    void appendRequiresDictAddPoint() {
        fixtureDict("apPlain", "单位", "个", "个", "");
        ResponseEntity<String> denied = exchange(noneCookie, HttpMethod.POST, APPEND,
                Map.of("code", "apPlain", "label", "米"));
        assertThat(denied.getStatusCode().value()).isEqualTo(403);
        assertThat(denied.getBody()).contains("AUTH-403");
        // 载体补 act:dict.add 后放行 (点闸放行语义, 照 KbFileWriteEndpointTest 惯例)
        seedRoleCarrier("dictapstaff", "act:dict.add");
        String retry = asUserWithRole("dict_ap_none", "字典快捷·无点", "dictapstaff");
        assertThat(post(retry, Map.of("code", "apPlain", "label", "米")).path("code").asText())
                .isEqualTo("OK");
        assertThat(rows("apPlain")).extracting(SysDictDataEntity::getDictLabel)
                .containsExactly("个", "米");
    }

    /** 闸对齐 (2026-11-10 生产排障拍板): dictAppend 认 dict.add ∨ dict —— 与三期文档口径/前端
     *  DictQuickAdd hasAnyPoint 同式; 持 dict 者抽屉本可全量覆写新增, 快捷入口不构成实质扩权 */
    @Test
    void appendPassesWithDictPointAlone() {
        fixtureDict("apPlain", "单位", "个", "个", "");
        asUserWithRole("dict_ap_dict", "字典快捷·仅dict", "dictapdict");
        seedRoleCarrier("dictapdict", "act:dict");
        String cookie = asUserWithRole("dict_ap_dict", "字典快捷·仅dict", "dictapdict");
        assertThat(post(cookie, Map.of("code", "apPlain", "label", "米")).path("code").asText())
                .isEqualTo("OK");
        assertThat(rows("apPlain")).extracting(SysDictDataEntity::getDictLabel)
                .containsExactly("个", "米");
    }

    /** S2c (2026-11-10 生产 SYS-500 根修): 新行 value=label 回落撞存量内部值 → SYS-0059 预检转业务码,
     *  不再裸 DuplicateKeyException SYS-500 */
    @Test
    void keyedAppendRejectsLabelCollidingWithExistingValue() {
        fixtureDict("assetOrg", "公司 / 子公司", "笔记本", "01", "BJBDN");
        assertThat(post(adminCookie, Map.of("code", "assetOrg", "label", "01", "ident", "NEWID"))
                .path("code").asText()).isEqualTo("SYS-0059");
    }

    @Test
    void plainAppendAddsRowAndEchoesRows() {
        fixtureDict("apPlain", "单位", "个", "个", "g", "克", "克", "");
        JsonNode data = post(adminCookie, Map.of("code", "apPlain", "label", "服务器 / 存储", "ident", "FWQ"))
                .path("data");
        List<SysDictDataEntity> all = rows("apPlain");
        assertThat(all).extracting(SysDictDataEntity::getDictLabel)
                .containsExactly("个", "克", "服务器 / 存储");
        assertThat(all.get(2).getDictCode()).isEqualTo("FWQ");
        assertThat(all.get(2).getDictValue()).isEqualTo("服务器 / 存储");
        assertThat(all.get(0).getDictCode()).isEqualTo("g"); // 同 label 保留轨: 老行标识原样
        // 响应回全行 rows (前端 applyDictRow 要真行 id), id 与库一致
        assertThat(data.path("rows").size()).isEqualTo(3);
        assertThat(data.path("rows").get(2).path("id").asText())
                .isEqualTo(String.valueOf(all.get(2).getId()));
        assertThat(data.path("rows").get(2).path("code").asText()).isEqualTo("FWQ");
    }

    @Test
    void plainAppendRejectsDuplicateLabelAndBadIdent() {
        fixtureDict("apPlain", "单位", "个", "个", "");
        assertThat(post(adminCookie, Map.of("code", "apPlain", "label", "个"))
                .path("code").asText()).isEqualTo("SYS-0033");
        assertThat(post(adminCookie, Map.of("code", "apPlain", "label", "新值", "ident", "非法!"))
                .path("code").asText()).isEqualTo("SYS-0052");
        assertThat(post(adminCookie, Map.of("code", "noSuchDict", "label", "新值"))
                .path("code").asText()).isEqualTo("SYS-0030");
    }

    @Test
    void keyedAppendKeepsExistingRowIds() {
        fixtureDict("assetOrg", "公司 / 子公司", "笔记本", "01", "BJBDN", "台式机", "02", "TSJ");
        List<Long> before = rows("assetOrg").stream().map(SysDictDataEntity::getId).toList();
        JsonNode data = post(adminCookie,
                Map.of("code", "assetOrg", "label", "服务器 / 存储", "ident", "FWQ")).path("data");
        List<SysDictDataEntity> after = rows("assetOrg");
        // INSERT-only 不变量: 已有行 id 一个不变、一行不删, 新行尾插
        assertThat(after).extracting(SysDictDataEntity::getId)
                .containsExactly(before.get(0), before.get(1), after.get(2).getId());
        assertThat(after.get(2).getId()).isNotIn(before);
        assertThat(after.get(2).getDictValue()).isEqualTo("服务器 / 存储");
        assertThat(after.get(2).getDictCode()).isEqualTo("FWQ");
        assertThat(data.path("rows").size()).isEqualTo(3);
    }

    @Test
    void keyedAppendRejectsMissingAndDuplicateIdent() {
        fixtureDict("assetOrg", "公司 / 子公司", "笔记本", "01", "BJBDN");
        assertThat(post(adminCookie, Map.of("code", "assetOrg", "label", "服务器"))
                .path("code").asText()).isEqualTo("SYS-0057");
        // 撞现有行码, 忽略大小写 (SYS-0056 口径)
        assertThat(post(adminCookie, Map.of("code", "assetOrg", "label", "服务器", "ident", "bjbdn"))
                .path("code").asText()).isEqualTo("SYS-0056");
    }

    @Test
    void codedPayerTrackIsRejected() {
        fixtureDict("payWay", "付款方式", "月中全付", "MONTHLY_MID", "", "月末全付", "MONTHLY_END", "");
        assertThat(post(adminCookie, Map.of("code", "payWay", "label", "季付"))
                .path("code").asText()).isEqualTo("SYS-0058");
        // payer 类型行存在 (打款公司轨) → SYS-0058
        fixtureDict("payer", "打款公司", "嘉创", "嘉创", "");
        assertThat(post(adminCookie, Map.of("code", "payer", "label", "新主体"))
                .path("code").asText()).isEqualTo("SYS-0058");
    }

    @Test
    void tagAppendGoesThroughPlainOverwriteTrack() {
        fixtureDict("tag_project", "项目标签", "图像标注", "图像标注", "");
        List<Long> before = rows("tag_project").stream().map(SysDictDataEntity::getId).toList();
        JsonNode data = post(adminCookie,
                Map.of("code", "tag_project", "label", "ISO 认证", "ident", "ISO")).path("data");
        List<SysDictDataEntity> all = rows("tag_project");
        assertThat(all).extracting(SysDictDataEntity::getDictLabel)
                .containsExactly("图像标注", "ISO 认证");
        assertThat(all.get(1).getDictValue()).isEqualTo("ISO 认证");
        assertThat(all.get(1).getDictCode()).isEqualTo("ISO");
        // plain 覆写轨不变量 (与 keyed INSERT-only 反向): 老行 id 全换 —— 标签行 id 无引用锚点
        // (TagService 本就 DELETE+重插, 项目侧存标签名文本), 覆写换 id 无害, 三期翻案钉此口径
        assertThat(all).extracting(SysDictDataEntity::getId).doesNotContainAnyElementsOf(before);
        assertThat(data.path("rows").size()).isEqualTo(2);
    }

    @Test
    void tagAppendAllowsBlankIdent() {
        fixtureDict("tag_project", "项目标签", "图像标注", "图像标注", "");
        JsonNode data = post(adminCookie, Map.of("code", "tag_project", "label", "ISO 认证")).path("data");
        List<SysDictDataEntity> all = rows("tag_project");
        assertThat(all).extracting(SysDictDataEntity::getDictLabel)
                .containsExactly("图像标注", "ISO 认证");
        // 标识可选照标签管理页现状 (只填名称也能建): 留空不设标识, 回显 code 空串
        assertThat(all.get(1).getDictCode()).isNull();
        assertThat(data.path("rows").get(1).path("code").asText()).isEmpty();
    }

    // ---------- 夹具 ----------

    private JsonNode post(String cookie, Map<String, ?> body) {
        ResponseEntity<String> resp = exchange(cookie, HttpMethod.POST, APPEND, body);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        try {
            return json.readTree(resp.getBody());
        } catch (Exception e) {
            throw new BizException(CommonErrorCode.SYSTEM_ERROR, "响应非 JSON: " + resp.getBody());
        }
    }

    private List<SysDictDataEntity> rows(String code) {
        return dataMapper.selectList(Wrappers.<SysDictDataEntity>lambdaQuery()
                .eq(SysDictDataEntity::getDictType, code)
                .orderByAsc(SysDictDataEntity::getDictSort).orderByAsc(SysDictDataEntity::getId));
    }

    /** 造字典夹具: 三元组建行 label/value/dictCode (空串→null 空码), 类型清场内联 (照 SystemDictKeyedWriteTest 形) */
    private void fixtureDict(String code, String name, String... triples) {
        assertThat(triples.length % 3).as("入参须三元: label, value, dictCode").isZero();
        typeSnapshots.putIfAbsent(code, jdbc.queryForObject(
                "select coalesce(jsonb_agg(to_jsonb(t)), '[]'::jsonb) from sys_dict_type t where t.dict_type = ?",
                String.class, code));
        dataSnapshots.putIfAbsent(code, jdbc.queryForObject(
                "select coalesce(jsonb_agg(to_jsonb(t)), '[]'::jsonb) from sys_dict_data t where t.dict_type = ?",
                String.class, code));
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
            row.setDictCode(triples[i + 2].isEmpty() ? null : triples[i + 2]);
            row.setDictSort(sort);
            row.setStatus(0);
            row.setIsDefault(Boolean.FALSE);
            dataMapper.insert(row);
            sort += 10;
        }
    }
}
