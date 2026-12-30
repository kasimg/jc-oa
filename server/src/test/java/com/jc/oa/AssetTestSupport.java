package com.jc.oa;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 资产域集成测试公共夹具 (上线线 L20) —— 照 FinTestSupport 模式: 真 HTTP + Session Cookie。
 * 资产种子随 V35 migration (批3·2 落的 5 台账+6 流转), 临时库 Flyway 自带; @BeforeEach 清两表
 * + 复位序列, 需要种子基线的用例显式 {@link #loadV35()} 重放 (该文件幂等: IF NOT EXISTS +
 * ON CONFLICT + NOT EXISTS, 清表后重灌只影响资产/科目两段)。写闸 200 链用 grantAdminRole
 * (admin 恒通); 非 admin 的 403 格子归 smoke pm 腿与 WriteGate*Test, 本夹具不重复造。
 */
public abstract class AssetTestSupport extends OaIntegrationTest {

    protected static final String SMOKE_USER = "asset_smoke";
    protected static final String SMOKE_NAME = "资产冒烟账号";
    protected static final String SMOKE_PASSWORD = "AssetSmoke123";
    protected static final String V35 = "src/main/resources/db/migration/V35__launch_batch3.sql";
    protected static final String V42 = "src/main/resources/db/migration/V42__asset_dep_offline.sql";
    protected static final String V43 = "src/main/resources/db/migration/V43__asset_audit_offline.sql";

    @Autowired
    protected ObjectMapper json;
    @Autowired
    protected DataSource dataSource;

    protected Long smokeUserId;

    @BeforeEach
    void establishSmokeSession() {
        ensureAssetDictBaseline();
        clearAssetTables();
        smokeUserId = ensureUser(SMOKE_USER, SMOKE_NAME, SMOKE_PASSWORD);
        grantAdminRole(SMOKE_USER);
        authSession(SMOKE_USER, SMOKE_PASSWORD);
    }

    /** 临时库被同 JVM 全量测试类共享, 类跑完必须清回空 —— 残留会撞后续类的净种子钉 (收官终验红过一次) */
    @AfterEach
    void clearAssetTablesAfterTest() {
        clearAssetTables();
    }

    private void clearAssetTables() {
        // 先子表后主表清本域表 + 复位 identity 序列 (显式 id 桩防撞, fin 夹具同款纪律);
        // asset_warn_cfg 无 identity, 直接清 (AS6); asset_repair 随 AB2 入清表集 (有 identity)
        cleanTables("asset_log", "asset_item", "asset_warn_cfg", "asset_repair");
        resetSequence("asset_log");
        resetSequence("asset_item");
        resetSequence("asset_repair");
    }

    /**
     * 资产字典基线自建 (V41 assetCat 段原样: 类型 1 + 数据 9) —— 临时库被同 JVM
     * 全部测试类共享, 他类 (SystemDomainReadEndpointTest) 会全表清 sys_dict_data 且不还原,
     * 资产类别归一 (catIdOf) 吃这型字典行, 不自建则先跑类一清即全族炸。
     * delete+insert 只圈 assetCat 型, 他型行 (unit/payWay/payer 等他类夹具) 不动;
     * assetOrg 已随 V325 退役 (org 改引组织树部门, 见 deptId), 残留行照清不复灌。
     */
    private void ensureAssetDictBaseline() {
        jdbc.update("delete from sys_dict_data where dict_type in ('assetOrg', 'assetCat')");
        jdbc.update("delete from sys_dict_type where dict_type in ('assetOrg', 'assetCat')");
        jdbc.update("""
                insert into sys_dict_type (dict_name, dict_type, status, remark) values
                ('资产类别', 'assetCat', 0,
                    '资产编号第二段 (原 AssetCategoryEnum 迁入; dict_value=两位内部码, dict_code=英文标识)')
                """);
        jdbc.update("""
                insert into sys_dict_data (dict_type, dict_label, dict_value, dict_code, dict_sort) values
                ('assetCat', '笔记本电脑', '01', 'BJBDN', 10),
                ('assetCat', '台式机', '02', 'TSJ', 20),
                ('assetCat', '显示器', '03', 'XSQ', 30),
                ('assetCat', '标注工位设备', '04', 'BZGWSB', 40),
                ('assetCat', '服务器 / 存储', '05', 'FWQCC', 50),
                ('assetCat', '手机 / 平板', '06', 'SJPB', 60),
                ('assetCat', '办公家具', '07', 'BGJJ', 70),
                ('assetCat', '门禁 / 工牌', '08', 'MJGP', 80),
                ('assetCat', '其他', '09', 'QT', 90)
                """);
    }

    /** 字典行 id (S3 资产引用键: asset_item.cat 落 sys_dict_data.id 文本; 按 dict_code 定位,
     *  基线每用例重灌 identity 递增故不得写死数字) */
    protected String dictRowId(String type, String code) {
        return jdbc.queryForObject(
                "select id::text from sys_dict_data where dict_type = ? and dict_code = ?",
                String.class, type, code);
    }

    /** 部门 id 文本 (V325 org 引用键: asset_item.org 落 hros_department.id 文本; 按 serial_no 定位,
     *  V163 演示树 Flyway-only 恒在, identity 不写死数字) */
    protected String deptId(String serialNo) {
        return jdbc.queryForObject(
                "select id::text from hros_department where serial_no = ? and deleted = false",
                String.class, serialNo);
    }

    /** 部门名「 / 」拼接 (校验句可选段独立反查, 与读侧 orgNames 同口径: sort,id 序) */
    protected String deptNames() {
        return String.join(" / ", jdbc.queryForList(
                "select name from hros_department where deleted = false order by sort, id", String.class));
    }

    /** 动作式写端点: 原始 JSON 直发 (不经 Jackson 反序列化, 抓得住字段名漂移与形状错误) */
    protected String postJson(String path, String rawBody) {
        HttpHeaders headers = cookieHeader(cookie);
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(rawBody.getBytes(StandardCharsets.UTF_8), headers), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    /** envelope 取值 (code/message/data.*) */
    protected <T> T read(String json, String path, Class<T> type) {
        return JsonPath.parse(json).read(path, type);
    }

    /** 读端点按键取行 (B9b 端点轨唯一轨; 整键不发 = null → 空列表, 缺键语义与聚合缺键同判) */
    @SuppressWarnings("unchecked")
    protected List<Map<String, Object>> rows(String key) {
        Object value = TestTableReader.rows(rest, cookieHeader(cookie), key);
        return value == null ? List.of() : (List<Map<String, Object>>) value;
    }

    /** 按 id 取读键里的某一行 (找不到返回 null) */
    protected Map<String, Object> rowById(String key, String id) {
        return rows(key).stream().filter(r -> id.equals(r.get("id"))).findFirst().orElse(null);
    }


    /** 重放 V35 (幂等) —— 资产 5 台账+6 流转种子基线; acct 段 ON CONFLICT DO NOTHING 无害 */
    protected void loadV35() {
        try (Connection conn = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(conn,
                    new EncodedResource(new FileSystemResource(V35), StandardCharsets.UTF_8));
            // V35 建列段会把 AS2/AS5 已删的折旧四列与审核三列加回 (ADD COLUMN IF NOT EXISTS),
            // 尾随补放 V42+V43 删回
            ScriptUtils.executeSqlScript(conn,
                    new EncodedResource(new FileSystemResource(V42), StandardCharsets.UTF_8));
            ScriptUtils.executeSqlScript(conn,
                    new EncodedResource(new FileSystemResource(V43), StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException("V35 重放失败: " + V35, e);
        }
    }

}
