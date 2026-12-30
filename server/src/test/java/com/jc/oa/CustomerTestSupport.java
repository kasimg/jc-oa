package com.jc.oa;

import com.jc.oa.customer.entity.CusCustomerEntity;
import com.jc.oa.customer.entity.CusCustomerInvoiceEntity;
import com.jc.oa.customer.mapper.CusCustomerInvoiceMapper;
import com.jc.oa.customer.mapper.CusCustomerMapper;
import com.jayway.jsonpath.JsonPath;
import com.jc.oa.customer.mapping.CustomerMapping;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 客户域集成测试公共夹具 (D-cust) —— 会话与信封取值简写, 两个测试类共用。
 *
 * <p>SOP 要点 (契约 §5-A 补记):
 * ① <b>不碰 admin 口令</b>。ADMIN_INIT_PASSWORD 与 must_change_password 是同一 JVM 临时库上的
 *    跨测试类共享状态, 改掉它会打破 AuthChainTest 的「首登 403」前提 —— 造专用冒烟账号才是并行安全解。
 * ② 冒烟账号 must_change_password=false, 免掉「先改密解除 403」这一跳。
 * ③ checkstyle 的类 ≤300 行同样管测试源, 大域用例要提前拆分。</p>
 */
public abstract class CustomerTestSupport extends OaIntegrationTest {

    protected static final String SMOKE_USER = "cust_smoke";
    protected static final String SMOKE_NAME = "客户域冒烟账号";
    protected static final String SMOKE_PASSWORD = "CustSmoke123";

    @Autowired
    protected CusCustomerMapper customerMapper;

    @Autowired
    protected CusCustomerInvoiceMapper invoiceMapper;

    protected Long smokeUserId;

    @BeforeEach
    void establishSmokeSession() {
        // identity 复位到窄化桩段 (91880001~91880008) 之下 —— 同 fork 装箱顺序敏感:
        // NarrowedView 桩行在表时, 序列若被推入桩段, identity 发桩内 id 即撞 pkey (2026-11-06 full 实测)
        jdbc.execute("select setval(pg_get_serial_sequence('cus_customer','id'), "
                + "greatest((select coalesce(max(id), 0) from cus_customer where id < 91880000), 1))");
        smokeUserId = ensureUser(SMOKE_USER, SMOKE_NAME, SMOKE_PASSWORD);
        grantAdminRole(SMOKE_USER);
        authSession(SMOKE_USER, SMOKE_PASSWORD);
    }

    /**
     * 原报文 POST —— 绕开 Java 对象序列化, 直接验「线上键名」。
     * 只用对象版 post() 会漏一类假绿: record 组件的 @JsonProperty 若序列化/反序列化两头都按
     * Java 字段名走, 测试全绿而真实前端 (按抓包键名发报文) 静默丢字段。
     * 请求体按 UTF-8 字节发, 不给 StringHttpMessageConverter 的字符集默认值添变量。
     */
    protected String postJson(String path, String rawBody) {
        HttpHeaders headers = cookieHeader(cookie);
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(rawBody.getBytes(StandardCharsets.UTF_8), headers), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    /** 读端点按键取行 (B9b 端点轨唯一轨; 整键不发 = null) */
    protected Object rows(String key) {
        return TestTableReader.rows(rest, cookieHeader(cookie), key);
    }

    /** 信封取值简写 (json-path 静态 read 无 (String,String,Class) 重载, 走 DocumentContext) */
    protected static <T> T read(String json, String path, Class<T> type) {
        return JsonPath.parse(json).read(path, type);
    }

    /**
     * 造「存量脏数据」: 直连 mapper 插客户 + 只填抬头的开票行 (走写端点会被成组校验挡住, 建不出脏行)。
     * 用于复刻 AGENTS.md 已知坑 —— 脏行一字未改时编辑其他字段必须放行。
     */
    protected String seedDirtyInvoiceCustomer(String code, String name, String titleOnly) {
        String id = insertCustomer(code, name);
        CusCustomerInvoiceEntity invoice = new CusCustomerInvoiceEntity();
        invoice.setCustomerId(Long.valueOf(id));
        invoice.setTitle(titleOnly);
        invoiceMapper.insert(invoice);
        return id;
    }

    /** 直连 mapper 插一行干净客户 (只给 NOT NULL 三件套 + V178 负责人闸默认「管理员」), 返回 id 字符串 */
    protected String insertCustomer(String code, String name) {
        CusCustomerEntity customer = new CusCustomerEntity();
        customer.setCode(code);
        customer.setName(name);
        customer.setStatus(CustomerMapping.STATUS_ON);
        customer.setBizOwners("管理员");
        customer.setBizOwner("管理员");
        customerMapper.insert(customer);
        return String.valueOf(customer.getId());
    }

    /** bootstrap tables 里按合同编号取一行 (缺行即断言失败, 免得后续断言在 null 上绕) */
    @SuppressWarnings("unchecked")
    protected Map<String, Object> contractRowOf(String no) {
        List<Map<String, Object>> rows = (List<Map<String, Object>>) rows("contracts");
        return rows.stream().filter(r -> no.equals(r.get("no"))).findFirst().orElseThrow();
    }

}
