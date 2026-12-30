package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.project.entity.DailyReportLogEntity;
import com.jc.oa.project.entity.DailyReportEntity;
import com.jc.oa.project.entity.PrjChangeLogEntity;
import com.jc.oa.project.entity.PrjPricingEntity;
import com.jc.oa.project.entity.PrjProjectEntity;
import com.jc.oa.project.mapper.DailyReportLogMapper;
import com.jc.oa.project.mapper.DailyReportMapper;
import com.jc.oa.project.mapper.PrjChangeLogMapper;
import com.jc.oa.project.mapper.PrjPricingMapper;
import com.jc.oa.project.mapper.PrjProjectMapper;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 项目域集成测试公共夹具 (D-proj) —— 照 CustomerTestSupport 模式:
 * 真 HTTP + Session Cookie, 冒烟账号不碰 admin 口令, checkstyle 300 行上限倒逼用例拆类。
 */
public abstract class ProjectTestSupport extends OaIntegrationTest {

    protected static final String SMOKE_USER = "prj_smoke";
    protected static final String SMOKE_NAME = "项目域冒烟账号";
    protected static final String SMOKE_PASSWORD = "ProjSmoke123";

    @Autowired
    protected PrjProjectMapper projectMapper;
    @Autowired
    protected PrjPricingMapper pricingMapper;
    @Autowired
    protected PrjChangeLogMapper changeLogMapper;
    @Autowired
    protected DailyReportMapper dailyMapper;
    @Autowired
    protected DailyReportLogMapper dailyLogMapper;
    @Autowired
    protected JdbcTemplate jdbc;

    protected Long smokeUserId;

    @BeforeEach
    void establishSmokeSession() {
        seedPricingDictStubs();
        smokeUserId = authSmokeAdmin(SMOKE_USER, SMOKE_NAME, SMOKE_PASSWORD);
        jdbc.execute("select setval(pg_get_serial_sequence('cus_customer','id'), "
                + "greatest((select coalesce(max(id), 0) from cus_customer where id < 91880000), 1))");
    }

    /** PRJ-0030 值域闸判据桩 (dev seed system.sql 同款四行, 先删后插保幂等): 真轨库只跑
     *  Flyway 不灌 seed, 且 SystemDomainReadEndpointTest 会全表清 sys_dict_data 不还原
     *  (留 unit={个,米}) —— project 域带计价行的用例必须自建桩, 否则合规值吃 PRJ-0030。 */
    protected void seedPricingDictStubs() {
        jdbc.update("delete from sys_dict_data where dict_type in ('dataType', 'unit')");
        jdbc.update("""
                insert into sys_dict_data (dict_type, dict_label, dict_value, dict_sort, status)
                values ('dataType', '语音转写', '语音转写', 1, 0),
                       ('dataType', '文本情感', '文本情感', 2, 0),
                       ('unit', '条', '条', 1, 0),
                       ('unit', '张', '张', 2, 0)
                """);
    }

    /** 原报文 POST —— 验「线上键名」不被 record 组件名静默改写 (假绿防线) */
    protected String postJson(String path, String rawBody) {
        HttpHeaders headers = cookieHeader(cookie);
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(rawBody.getBytes(StandardCharsets.UTF_8), headers), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    /** 读端点原始报文 (JSON 线上证据轨: number/null 形状) */
    protected String endpointRaw(String key) {
        return TestTableReader.raw(rest, cookieHeader(cookie), key);
    }

    /** 读端点按键取行 (B9b 端点轨唯一轨; 整键不发 = null) */
    protected Object rows(String key) {
        return TestTableReader.rows(rest, cookieHeader(cookie), key);
    }

    /** tables.projects 里按编号 (code) 取行, 缺行即失败 */
    @SuppressWarnings("unchecked")
    protected Map<String, Object> projectRow(String code) {
        List<Map<String, Object>> rows = (List<Map<String, Object>>) rows("projects");
        return rows.stream().filter(r -> code.equals(r.get("id"))).findFirst().orElseThrow();
    }

    /** K2 单行端点轨: GET /api/project/{code} 壳里取单行 —— 全量胖行 (读模型三刀 K3 起
     *  列表行史嵌套置空, logs/pricingLogs/dailyLogs/urges 断言一律走此轨), 缺行/不可见即失败 */
    @SuppressWarnings("unchecked")
    protected Map<String, Object> projectRowOf(String code) {
        ResponseEntity<String> resp = rest.exchange("/api/project/" + code, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(cookie)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        List<Map<String, Object>> rows = (List<Map<String, Object>>) read(resp.getBody(), "$.data.rows", List.class);
        assertThat(rows).hasSize(1);
        return rows.get(0);
    }

    /** 信封取值简写 */
    protected static <T> T read(String json, String path, Class<T> type) {
        return JsonPath.parse(json).read(path, type);
    }

    /** 直连 mapper 插项目桩 (start 当天, 空数组三件套), 返回 code。
     *  V178 闸: customer_id NOT NULL (null → 999999999 死 id 悬空钉语义保持) +
     *  pm/pms/商务必填 (默认「管理员」, 测试可后续覆写) */
    protected String insertProject(String code, String name, int status, Long customerId) {
        PrjProjectEntity p = new PrjProjectEntity();
        p.setCode(code);
        p.setName(name);
        p.setStatus(status);
        p.setCustomerId(customerId != null ? customerId : 999999999L);
        p.setPm("管理员");
        p.setPms("[\"管理员\"]");
        p.setBizOwners("[\"管理员\"]");
        p.setBizOwner("管理员");
        p.setStartOn(LocalDate.of(2026, 9, 1));
        p.setInsiderCount(2);
        p.setAcceptanceStages("[\"标注\"]");
        p.setTags("[]");
        p.setMembers("[]");
        projectMapper.insert(p);
        return code;
    }

    /** 直连 mapper 插供应商计价行 (ranges JSONB 原文), 返回行 id; V297 挂回项目组合行 */
    protected long insertPartyItem(long projectId, long supplierId, String type, String unit, String stage,
            String ap, String baseDone, String rangesJson) {
        Long comboId = comboIdOf(projectId, type, unit, stage);
        if (comboId != null && baseDone != null) {
            jdbc.update("update prj_pricing set base_done = ? where id = ?",
                    new BigDecimal(baseDone), comboId);
        }
        PrjPricingEntity row = new PrjPricingEntity();
        row.setProjectId(projectId);
        row.setSupplierId(supplierId);
        row.setCombinationRowId(comboId);
        row.setDataType(type);
        row.setUnit(unit);
        row.setStage(stage);
        row.setApPrice(ap == null ? null : new BigDecimal(ap));
        row.setEstQty(BigDecimal.ZERO);
        row.setDoneQty(BigDecimal.ZERO);
        row.setSupplierHeadcount(3);
        row.setSortNo(0);
        row.setRanges(rangesJson);
        row.setBaseDone(BigDecimal.ZERO);
        pricingMapper.insert(row);
        return row.getId();
    }

    /** 直连 mapper 插项目自身计价行 (supplier_id NULL, V297 二级组合行) + 自动带出一级明细 */
    protected long insertSelfItem(long projectId, String type, String unit, String stage) {
        long lineId = ensureLine(projectId, stage);
        PrjPricingEntity row = new PrjPricingEntity();
        row.setProjectId(projectId);
        row.setParentLineId(lineId);
        row.setSupplierId(null);
        row.setDataType(type);
        row.setUnit(unit);
        row.setStage(stage);
        row.setFactorVals(String.format("{\"data_type\":\"%s\",\"unit\":\"%s\"}", type, unit));
        row.setEstQty(BigDecimal.ZERO);
        row.setDoneQty(BigDecimal.ZERO);
        row.setDoneManual(BigDecimal.ZERO);
        row.setSortNo(0);
        row.setRanges("[]");
        row.setBaseDone(BigDecimal.ZERO);
        pricingMapper.insert(row);
        return row.getId();
    }

    /** 一级明细 (执行环节行) 取或建, 返回行 id; 模板挂默认 类型×单位 模板 */
    protected long ensureLine(long projectId, String stage) {
        Long existing = jdbc.query("select id from prj_pricing_line where project_id = ? and stage = ? "
                + "and deleted = false limit 1", rs -> rs.next() ? rs.getLong(1) : null, projectId, stage);
        if (existing != null) {
            return existing;
        }
        Long templateId = jdbc.query("select id from prj_combo_template where deleted = false "
                + "order by id limit 1", rs -> rs.next() ? rs.getLong(1) : null);
        return jdbc.query("insert into prj_pricing_line (project_id, stage, template_id, sort_no) "
                + "values (?, ?, ?, 0) returning id",
                rs -> rs.next() ? rs.getLong(1) : 0L, projectId, stage, templateId);
    }

    /** 项目组合行 id (按 stage + 旧列 type/unit 匹配) */
    protected Long comboIdOf(long projectId, String type, String unit, String stage) {
        return jdbc.query("select id from prj_pricing where project_id = ? and supplier_id is null "
                + "and deleted = false and stage = ? and coalesce(data_type, '') = ? "
                + "and coalesce(unit, '') = ? order by id limit 1",
                rs -> rs.next() ? rs.getLong(1) : null, projectId, stage,
                type == null ? "" : type, unit == null ? "" : unit);
    }

    /** 直连 mapper 插操作留痕 (created_at 显式给值, 定序断言用) */
    protected long insertLog(long projectId, String action, String target, String from, String to,
            String detail, String at) {
        PrjChangeLogEntity row = new PrjChangeLogEntity();
        row.setProjectId(projectId);
        row.setAction(action);
        row.setTarget(target);
        row.setOldValue(from);
        row.setNewValue(to);
        row.setDetail(detail);
        row.setCreatedAt(LocalDateTime.parse(at.replace(' ', 'T')));
        changeLogMapper.insert(row);
        return row.getId();
    }

    /** 直连 mapper 插日报行 (qty JSONB 原文 {"quality":..,"remark":..,"items":[..]}); supplierId 可空=汇总行 */
    protected long insertDaily(long projectId, Long supplierId, String date, String qtyJson, String peopleJson) {
        DailyReportEntity row = new DailyReportEntity();
        row.setProjectId(projectId);
        row.setSupplierId(supplierId);
        row.setReportDate(LocalDate.parse(date));
        row.setQty(qtyJson);
        row.setPeople(peopleJson);
        row.setByName("王磊");
        dailyMapper.insert(row);
        DailyReportLogEntity log = new DailyReportLogEntity();
        log.setReportId(row.getId());
        log.setAction("填写日报");
        log.setDetail("代填留痕");
        log.setOperatorName("沈枭雄");
        dailyLogMapper.insert(log);
        return row.getId();
    }

    /** 供应商档桩 (缺则补; 只为留痕名字反查, 不建他域实体; id 列 identity 需 OVERRIDING) */
    protected void insertSupplier(long id, String name) {
        insertSupplier(id, name, 0);
    }

    /** 状态参数化变体 (供应商状态闸用: 0 启用 1 停用 2 待供应商完善) */
    protected void insertSupplier(long id, String name, int status) {
        jdbc.update("""
                insert into sup_supplier (id, name, team_type, category, register_address,
                    registered_capital, founded_on, revenue_share_pct, vat_rate, special_invoice,
                    coop_agreement, person_id_type, person_id_no, person_id_expiry, status)
                OVERRIDING SYSTEM VALUE
                values (?, ?, 1, '数据标注', '成都市高新区', 100, '2020-01-01', 30, 6, true, true,
                    '居民身份证', ?, '2030-12-31', ?)
                on conflict (id) do nothing
                """, id, name, "IDNO" + id, status);
    }

}
