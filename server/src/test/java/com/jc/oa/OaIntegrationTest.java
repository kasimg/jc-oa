package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.system.entity.SysUserEntity;
import com.jc.oa.system.mapper.SysUserMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.sql.DataSource;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 集成测试基类 — 真 PG (技术栈规范 §2.7 配套-1, 禁 H2)。
 * **验收口径 (2026-10-01 用户批)**: 不走 Testcontainers/本地 Docker, 连 OA_TEST_PG_* 指向的 PG
 * (缺省 127.0.0.1:15432; 凭据在本机 server/dev-env.local, 由 check-integration.sh 自动 source,
 * env 可逐项覆盖)。每 JVM 建临时库 oa_test_<随机> (只跑 Flyway 不灌业务 seed, 与 Testcontainers
 * 语义等价: 干净库 + 迁移), shutdown hook drop, 跑完即删 — dev 库与生产一律不碰。
 * 前置: 连接账号须 CREATEDB。
 * @SpringBootTest (@Inherited) 统一钉在基类: 全部集成测试同一配置 → 共享缓存上下文;
 * ADMIN_INIT_PASSWORD 固定, 使管理员引导密码跨上下文一致 (§11.4 env 覆盖路径)。
 * oa.upload-dir 一并钉 target/test-uploads (E5 附件落盘): 随 mvn clean 走且不脏工作区 uploads/。
 * 4 fork 共享此目录安全: 落盘名全部服务端生成唯一, 无跨 fork 同名互踩 (试过按 fork 分目录,
 * 会把写死目录断言磁盘状态的测试绊红, 已回退)。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"ADMIN_INIT_PASSWORD=" + OaIntegrationTest.ADMIN_INIT_PASSWORD,
                // 此行不可丢: 缺省会落 ./uploads = dev 真实上传区 (槽1 附件), 测试写删会污染它
                "oa.upload-dir=target/test-uploads",
                // 测试态 BCrypt 降强度 (4 vs 生产 10, 算法全真但快 64 倍), 消除上万次登录/建号 CPU 瓶颈
                "oa.bcrypt-strength=4",
                // 多 fork 并行共占 PG 实例: 每 fork 池 4 (保并发锁测试余量), 8×4=32 远低于 100 上限
                "spring.datasource.hikari.maximum-pool-size=4",
                "spring.datasource.hikari.minimum-idle=1",
                // 关闭测试不消费的启动项与噪音日志
                "springdoc.api-docs.enabled=false",
                "springdoc.swagger-ui.enabled=false",
                "spring.jmx.enabled=false",
                "spring.main.banner-mode=off",
                "spring.session.jdbc.cleanup-cron=-",
                "logging.level.root=WARN",
                // 多 fork 并行控线程数, 避免 8 fork × 默认 200 线程争抢 CPU
                "server.tomcat.threads.max=8",
                "server.tomcat.threads.min-spare=2",
                // 人脸通道恒 mock: 防 dev-env.local 的 OA_FACE_PROVIDER (如 baidu) 漏入测试致活体真外呼失败
                "oa.face.provider=mock",
                // 企微凭据恒空: 防 dev-env.local 含真值致测试真外呼 (共享上下文统一钉死)
                "oa.wecom.corp-id=",
                "oa.wecom.secret=",
                // 测试超大文件触发 FILE-0003 时吞完余量请求体, 防 Tomcat 提前断连拿不到 200 信封
                "server.tomcat.max-swallow-size=-1"})
public abstract class OaIntegrationTest {

    public static final String ADMIN_INIT_PASSWORD = "TestOnly123";

    /** 测试库路由 env (check-integration.sh 从 server/dev-env.local 加载): 缺省 = 本机 127.0.0.1:15432 */
    static final String LAN_HOST = System.getenv().getOrDefault("OA_TEST_PG_HOST", "127.0.0.1");
    static final String LAN_PORT = System.getenv().getOrDefault("OA_TEST_PG_PORT", "15432");
    static final String LAN_USER = System.getenv().getOrDefault("OA_TEST_PG_USER", "oa_copy");
    static final String LAN_PASS = System.getenv().getOrDefault("OA_TEST_PG_PASSWORD", "");

    /** 每 JVM 一临时库, 并发安全 */
    static final String LAN_DB = "oa_test_" + UUID.randomUUID().toString().substring(0, 8);

    /** 模板库克隆成功时库内已含全部 Flyway 迁移，Spring Boot 启动可跳过重复校验 (~3.5s/fork) */
    static final boolean TEMPLATE_READY;

    static {
        TEMPLATE_READY = createLanDb();
        Runtime.getRuntime().addShutdownHook(new Thread(OaIntegrationTest::dropLanDb));
    }

    private static boolean createLanDb() {
        return TestPgDatabaseHelper.createTestDatabase(LAN_HOST, LAN_PORT, LAN_USER, LAN_PASS, LAN_DB);
    }

    private static void dropLanDb() {
        TestPgDatabaseHelper.dropTestDatabase(LAN_HOST, LAN_PORT, LAN_USER, LAN_PASS, LAN_DB);
    }

    @Autowired
    protected JdbcTemplate jdbc;
    @Autowired
    protected DataSource dataSource;

    protected void insertFrameworkAgreement(long supplierId, String agreementNo) {
        jdbc.update("""
                insert into sup_framework_agreement (supplier_id, agreement_no, signed_on, is_default)
                values (?, ?, date '2025-01-01', true)
                """, supplierId, agreementNo);
    }

    /**
     * 迁移种入行幂等补缺装载 (2026-11-12 跨类污染同债, 55559be0 ReimEngine 先例):
     * 「清 form_type>=2000 / 清定义」夹具类与受害类同 fork 时, 迁移只在建库跑一次的
     * 种入行 (模板/流程定义/标签) 被卷走 —— 受害类例前照迁移原文幂等补缺
     * (db/reseed/*.sql = 迁移逐字拷贝 + 用途头注); 失败直透 JUnit 报红 (SQL 异常
     * ScriptUtils 自抛, 连接异常 checked 随 throws 出)。
     */
    protected void reseedFrom(String classpathSql) throws Exception {
        try (Connection conn = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(conn,
                    new EncodedResource(new ClassPathResource(classpathSql), StandardCharsets.UTF_8));
        }
    }

    // ---------- HTTP/会话夹具 (T1 收编: 原 17 份 TestSupport 逐字重复的请求与会话原语) ----------

    @Autowired
    protected TestRestTemplate rest;
    @Autowired
    protected SysUserMapper sysUserMapper;
    @Autowired
    protected PasswordEncoder passwordEncoder;

    /** 当前测试会话 cookie (authSession 写入; post/get/patch 默认带它出请求) */
    protected String cookie;

    private record SmokeAdminSession(Long userId, String cookie) {
    }

    /** 同 JVM 冒烟管理员会话缓存 (供不改动该冒烟账号的业务域夹具复用, 省去上千次重复登录写库) */
    private static final Map<String, SmokeAdminSession> SMOKE_ADMIN_CACHE = new ConcurrentHashMap<>();

    protected Long authSmokeAdmin(String username, String nickname, String password) {
        SmokeAdminSession cached = SMOKE_ADMIN_CACHE.computeIfAbsent(username, k -> {
            Long uid = ensureUser(username, nickname, password);
            grantAdminRole(username);
            return new SmokeAdminSession(uid, loginSession(username, password));
        });
        // 幂等补挂 admin 角色 (防前序同 fork 测试清 sys_user_role 导致 403, 仅 0.2ms)
        grantAdminRole(username);
        cookie = cached.cookie();
        return cached.userId();
    }

    /** 带会话 POST (业务失败也恒 200, 断言交给 envelope code) */
    protected String post(String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(cookie)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    /** 带会话 GET (读端点; 业务失败也恒 200, 断言交给 envelope code) */
    protected String get(String path) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(cookie)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    /** 带会话 PATCH (业务失败也恒 200, 断言交给 envelope code) */
    protected String patch(String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.PATCH,
                new HttpEntity<>(body, cookieHeader(cookie)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    /** 会话 cookie → 请求头 (COOKIE 单值; 词表归口: 各 TestSupport 不再自建) */
    protected static HttpHeaders cookieHeader(String session) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.COOKIE, session);
        return headers;
    }

    /** 响应 Set-Cookie → 会话 cookie (取首枚剥属性段; split 派 —— 无 ; 也安全, substring 派已收编) */
    protected static String sessionCookie(HttpHeaders headers) {
        List<String> cookies = headers.get(HttpHeaders.SET_COOKIE);
        assertThat(cookies).isNotEmpty();
        return cookies.get(0).split(";", 2)[0];
    }

    /** 信封 code 简写 ($.code, OK/域码; 词表归口: 各 TestSupport 不再自设) */
    protected static String code(String json) {
        return JsonPath.parse(json).read("$.code", String.class);
    }

    /** 登录标准段 (词表归口: POST /api/auth/login 断言 200 + code=OK, 会话存 {@link #cookie}
     *  并返回 —— 登录失败/锁号语义用例别用本方法, 自带断言保留原文)。原 62 处登录段逐字收编,
     *  原本无 code=OK 或恒 200 断言的收编后补挂 (夹具级强断言, 业务断言不动)。 */
    protected String authSession(String username, String password) {
        cookie = loginSession(username, password);
        return cookie;
    }

    /** 登录标准段 (不动 {@link #cookie} 字段的多账号形态): 断言同 {@link #authSession},
     *  会话只回传 —— 第二账号/对端视角登录用这个, 免得覆写默认会话。 */
    protected String loginSession(String username, String password) {
        ResponseEntity<String> login = rest.postForEntity("/api/auth/login",
                Map.of("username", username, "password", password), String.class);
        assertThat(login.getStatusCode().value()).isEqualTo(200);
        assertThat(login.getBody()).contains("\"code\":\"OK\"");
        return sessionCookie(login.getHeaders());
    }

    /** 冒烟/探针账号幂等建档 (T2 收编: 原 12 份 TestSupport ensureSmokeUser 单源;
     *  username 命中即回 id, 否则建启用 + 免改密账号, 调用方自行 grantAdminRole) */
    protected Long ensureUser(String username, String nickname, String password) {
        SysUserEntity existing = sysUserMapper.selectOne(
                Wrappers.<SysUserEntity>lambdaQuery()
                        .eq(SysUserEntity::getUsername, username).last("limit 1"));
        if (existing != null) {
            return existing.getId();
        }
        SysUserEntity user = new SysUserEntity();
        user.setUsername(username);
        user.setNickname(nickname);
        user.setUserType(0);
        user.setStatus(0);
        user.setPassword(passwordEncoder.encode(password));
        user.setMustChangePassword(false);
        sysUserMapper.insert(user);
        return user.getId();
    }

    /** identity 序列复位到 max(id) (T3 收编: 原 15 文件复制循环单源; 显式 id 插桩不推进序列,
     *  不复位则下一个 insert 撞主键)。词表归口: 自定义下限 (如 supplier 9200 擦除带) 不走本方法。 */
    protected void resetSequence(String table) {
        jdbc.execute("select setval(pg_get_serial_sequence('" + table + "','id'), "
                + "greatest((select coalesce(max(id), 0) from " + table + "), 1))");
    }

    /** 清表 (T5 收编: 各 @BeforeEach 裸 delete 循环单源) —— 单次多语句往返、单事务提交,
     *  FK 顺序 (先子后主) 由调用方保证; 带 where 的条件清不走本方法, 词表归口。 */
    protected void cleanTables(String... tables) {
        if (tables == null || tables.length == 0) {
            return;
        }
        String sql = Stream.of(tables)
                .map(table -> "delete from " + table)
                .collect(Collectors.joining("; "));
        jdbc.execute(sql);
    }

    /**
     * 批 2 起, 无角色会话按 NO_ROLE = employee 基线判 (customers/custMap 整键不发 + 金额/客户脱敏)。
     * 各域契约测试要看到的是**全量聚合形状**, 冒烟账号统一挂预置角色 —— 幂等, 建账号后调用。
     * 批 2 挂 business (money=true, 客户可见) 只满足读形状; 批 3 写闸上线后测试库角色无
     * sys_field_data 载体点 (测试库只跑 Flyway), 63 个挂点写端点对非 admin 基线全拒 ——
     * 域契约测的是形状不是权限矩阵, 故统一挂 admin (基线恒通, SRC「管理员不受勾选影响」戒律;
     * V4 预置 role_key='admin' 测试库恒在)。真正的脱敏/写闸行为用例见
     * NarrowedViewIntegrationTest 与 WriteGateIntegrationTest, 不要用本方法。
     */
    protected void grantAdminRole(String username) {
        jdbc.update("""
                insert into sys_user_role (user_id, role_id)
                select u.id, r.id from sys_user u, sys_role r
                where u.username = ? and r.role_key = 'admin'
                on conflict (user_id, role_id) do nothing
                """, username);
    }

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> "jdbc:postgresql://" + LAN_HOST + ":" + LAN_PORT + "/" + LAN_DB);
        registry.add("spring.datasource.username", () -> LAN_USER);
        registry.add("spring.datasource.password", () -> LAN_PASS);
        if (TEMPLATE_READY) {
            registry.add("spring.flyway.enabled", () -> "false");
        }
    }
}
