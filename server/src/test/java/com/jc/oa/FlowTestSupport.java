package com.jc.oa;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jayway.jsonpath.JsonPath;
import com.jc.oa.flow.entity.FlowDefEntity;
import com.jc.oa.flow.entity.FlowFormEntity;
import com.jc.oa.flow.entity.FlowInstanceEntity;
import com.jc.oa.flow.mapper.FlowDefMapper;
import com.jc.oa.flow.mapper.FlowFormMapper;
import com.jc.oa.flow.mapper.FlowInstanceMapper;
import com.jc.oa.flow.mapper.FlowRecordMapper;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * flow 域集成测试公共夹具 (D-flow) — 照 SupplierTestSupport 模式: 真 HTTP + Session Cookie,
 * 冒烟账号不碰 admin 口令; checkstyle 300 行上限倒逼用例拆类 (读/模板写/引擎/生命周期 四面)。
 * 测试库不装 db/seed (migration 外), 模板桩用 mapper 直插 (fields/nodes JSONB 照前端形状)。
 */
public abstract class FlowTestSupport extends OaIntegrationTest {

    protected static final String SMOKE_USER = "flow_smoke";
    protected static final String SMOKE_NAME = "流程域冒烟账号";
    protected static final String SMOKE_PASSWORD = "FlowSmoke123";

    @Autowired
    protected FlowFormMapper formMapper;
    @Autowired
    protected FlowDefMapper defMapper;
    @Autowired
    protected FlowInstanceMapper instMapper;
    @Autowired
    protected FlowRecordMapper recordMapper;
    @Autowired
    protected JdbcTemplate jdbc;

    protected Long smokeUserId;

    private static final AtomicLong INST_SEQ =
            new AtomicLong();

    @BeforeEach
    void establishSmokeSession() {
        smokeUserId = ensureUser(SMOKE_USER, SMOKE_NAME, SMOKE_PASSWORD);
        // 批 3 写闸: flow/launch 等挂 flow.apply/flow.def 点, 冒烟账号挂 admin 基线过闸
        // (approve/reject 是 bases=["*"] 不设闸端点, 但同类其他挂点端点仍要过闸)
        grantAdminRole(SMOKE_USER);
        // 测试库本域独占: 清四表保用例独立 (他域桩不触 flow 表; identity 序列随 trunc 后自增继续, 无撞档面)
        cleanTables("flow_record", "flow_instance", "flow_def", "flow_form");
        authSession(SMOKE_USER, SMOKE_PASSWORD);
    }

    /** 指定会话 POST (会签双账号协同) */
    protected String postAs(String session, String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    /** 读端点按键取行 (B9b 端点轨唯一轨; 整键不发 = null) */
    protected Object rows(String key) {
        return TestTableReader.rows(rest, cookieHeader(cookie), key);
    }

    /** 信封取值简写 */
    protected static <T> T read(String json, String path, Class<T> type) {
        return JsonPath.parse(json).read(path, type);
    }

    /** mapper 直插模板桩, 返回 flow_form.id */
    protected long form(String code, String name, boolean enabled, String fieldsJson) {
        FlowFormEntity row = new FlowFormEntity();
        row.setCode(code);
        row.setName(name);
        row.setDescription(name + "模板");
        row.setFields(fieldsJson);
        row.setStatus(enabled ? 0 : 1);
        formMapper.insert(row);
        return row.getId();
    }

    /** mapper 直插流程定义桩, 返回 flow_def.id */
    protected long def(long formId, int version, String nodesJson) {
        return def(formId, version, nodesJson, null);
    }

    /** 同上带业务钩子配置 (HK1; hooksJson 原样入库, null 走列缺省 []) */
    protected long def(long formId, int version, String nodesJson, String hooksJson) {
        FlowDefEntity row = new FlowDefEntity();
        row.setFormId(formId);
        row.setVersion(version);
        row.setNodes(nodesJson);
        row.setHooks(hooksJson);
        defMapper.insert(row);
        return row.getId();
    }

    /** 实例桩直插 (V169 写链退役后读轨造数: 审批中单实例, 单号形状同 launch FA-<SUFFIX>-序号;
     *  nodesJson = 发起时流程快照, steps 的 role 反查吃它) */
    protected long inst(String formCode, String dataJson, String nodesJson) {
        FlowFormEntity form = formMapper.selectOne(Wrappers.<FlowFormEntity>lambdaQuery()
                .eq(FlowFormEntity::getCode, formCode).last(OaConstants.SQL_LIMIT_ONE));
        FlowInstanceEntity row = new FlowInstanceEntity();
        row.setCode("FA-" + formCode.substring(3) + "-"
                + String.format("%08d", INST_SEQ.incrementAndGet()));
        row.setFormId(form.getId());
        row.setFormCode(formCode);
        row.setFormName(form.getName());
        row.setDefVersion(1);
        row.setNodes(nodesJson);
        row.setData(dataJson);
        row.setStatus(0);
        row.setCurrentSeq(1);
        row.setInitiatedBy(smokeUserId);
        row.setInitiatorName(SMOKE_NAME);
        instMapper.insert(row);
        return row.getId();
    }

    /**
     * 两节点条件模板 (引擎测试主力): 财务审核(无条件) → 总经办审批(when amount>=5000)。
     * launch amount<5000 走跳过支, >=5000 走全节点支。
     */
    /** formCond 模板的 def nodes 快照 (inst 直插用; steps role 反查数据源) */
    protected String condNodes;

    protected long formCond() {
        long id = form("FM-TESTA", "采购测试", true,
                "[{\"key\":\"amount\",\"label\":\"预估金额（元）\",\"type\":\"金额\",\"req\":true},"
                        + "{\"key\":\"cat\",\"label\":\"类别\",\"type\":\"单选\",\"req\":true,\"opts\":\"办公,生产\"}]");
        condNodes = "[{\"n\":\"财务审核\",\"who\":{\"kind\":\"role\",\"val\":\"finance\"},\"mode\":\"single\","
                + "\"act\":\"通过 / 驳回\",\"notify\":\"站内\"},"
                + "{\"n\":\"总经办审批\",\"who\":{\"kind\":\"role\",\"val\":\"gm\"},\"mode\":\"single\","
                + "\"act\":\"通过 / 驳回\",\"when\":{\"field\":\"amount\",\"op\":\">=\",\"val\":\"5000\"},\"notify\":\"站内\"}]";
        return def(id, 1, condNodes);
    }

    /** 单节点指定人会签模板 (mode: all/any), 审批人 u1 */
    protected long formCountersign(String code, String mode) {
        long id = form(code, code + "模板", true,
                "[{\"key\":\"item\",\"label\":\"事项\",\"type\":\"文本\",\"req\":true}]");
        def(id, 1,
                "[{\"n\":\"双签\",\"who\":{\"kind\":\"user\",\"val\":\"u1\"},\"mode\":\"" + mode
                        + "\",\"act\":\"通过 / 驳回\",\"notify\":\"站内\"}]");
        return id;
    }

    /** 指定 username 建号并登录, 返回会话 Cookie (会签第二账号; 建档+登录走基类单源, 不动默认会话) */
    protected String loginAs(String username, String nickname, String password) {
        ensureUser(username, nickname, password);
        return loginSession(username, password);
    }
}
