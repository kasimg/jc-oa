package com.jc.oa.permission;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jc.oa.common.audit.OpLogWriter;
import com.jc.oa.common.audit.SysOpLogMapper;
import com.jc.oa.common.audit.entity.SysOpLogEntity;
import com.jc.oa.common.base.OperatorHolder;
import com.jc.oa.common.permission.PermissionPolicy;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.permission.UserPointsSource;
import com.jc.oa.common.web.CommonErrorCode;
import com.jc.oa.common.web.WriteGateInterceptor;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.method.HandlerMethod;

/**
 * 写闸判定矩阵单测 (批 3, 设计稿 §6「授权闸补齐」): policy 是判据载体, source 用桩 ——
 * 不启 Spring, 逐格钉「谁放行谁 403」。真 HTTP 行为见 WriteGateIntegrationTest。
 * 审计覆盖刀 (2026-10-31): 判定对象收为方法级四种写映射 (占位 handler 必须真挂注解),
 * 查不到翻 fail-closed, 403 落 sys_op_log 一行 (mapper 用 Mockito 桩捕获)。
 */
@Tag("data-safety")
class WriteGatePolicyTest {

    /** 桩身份: base 固定, 树点/若依点分开注入以便逐格断言 */
    private record StubSource(RoleView view, List<String> menuPerms)
            implements RoleViewSource, UserPointsSource {
        @Override
        public RoleView current() {
            return view;
        }

        @Override
        public List<String> pointsOf(Long userId) {
            return menuPerms;
        }

        @Override
        public List<Long> holdersOf(String point) {
            return List.of();
        }
    }

    private final PermissionPolicy policy = new PermissionPolicy();
    private final ObjectMapper om = new ObjectMapper();
    private final SysOpLogMapper opLogMapper = mock(SysOpLogMapper.class);

    private WriteGateInterceptor gate(RoleView view, List<String> menuPerms) {
        return new WriteGateInterceptor(policy, new PointGate(
                new StubSource(view, menuPerms), new StubSource(view, menuPerms)), om,
                new OpLogWriter(opLogMapper));
    }

    private static RoleView view(String base, List<String> can) {
        return new RoleView(base, base, !"pm".equals(base) && !"employee".equals(base)
                && !"hr".equals(base) && !"supplier".equals(base), "all", can, base + "操作员");
    }

    @AfterEach
    void clearOperator() {
        OperatorHolder.clear();
    }

    @Test
    @DisplayName("非 HandlerMethod (静态资源等) 放行")
    void nonHandlerMethodPasses() throws Exception {
        assertThat(gate(view("employee", List.of()), List.of()).preHandle(
                new MockHttpServletRequest("GET", "/index.html"),
                new MockHttpServletResponse(), new Object())).isTrue();
    }

    @Test
    @DisplayName("policy 查不到的写映射 fail-closed: 403 + 落账 FORBIDDEN (审计覆盖刀翻面, 此前放行)")
    void unregisteredWritePathDenied() throws Exception {
        MockHttpServletResponse res = new MockHttpServletResponse();
        assertThat(gate(view("employee", List.of()), List.of()).preHandle(
                req("/api/nope/action"), res, writeHandler())).isFalse();
        assertThat(res.getStatus()).isEqualTo(403);
        SysOpLogEntity row = recordedRow();
        assertThat(row.getOk()).isFalse();
        assertThat(row.getErrCode()).isEqualTo(CommonErrorCode.FORBIDDEN.code());
        assertThat(row.getUri()).isEqualTo("/api/nope/action");
    }

    @Test
    @DisplayName("非写映射 (GET) 不归写闸: 查不到也放行, 不落账")
    void readMappingNotGated() throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/nope/list");
        req.setRequestURI("/api/nope/list");
        assertThat(gate(view("employee", List.of()), List.of()).preHandle(
                req, new MockHttpServletResponse(), readHandler())).isTrue();
        verify(opLogMapper, never()).insert(any(SysOpLogEntity.class));
    }

    @Test
    @DisplayName("{var} 模板键按段匹配运行时 URI: 匿名入职登记提交 bases=* 放行 (此前查不中, 靠 fail-open 放过)")
    void templateKeyMatchesConcreteUri() throws Exception {
        assertThat(gate(view("employee", List.of()), List.of()).preHandle(
                req("/api/portal/entry/tok-9f3a"), new MockHttpServletResponse(), writeHandler())).isTrue();
        verify(opLogMapper, never()).insert(any(SysOpLogEntity.class));
    }

    @Test
    @DisplayName("bases 含 * 的端点 (会话/自助/不设闸) 放行, 且不解析身份")
    void wildcardBasePasses() throws Exception {
        MockHttpServletRequest req = req("/api/auth/login");
        assertThat(gate(view("employee", List.of()), List.of()).preHandle(
                req, new MockHttpServletResponse(), writeHandler())).isTrue();
        req.setRequestURI("/api/msg/read-all");
        assertThat(gate(view("employee", List.of()), List.of()).preHandle(
                req, new MockHttpServletResponse(), writeHandler())).isTrue();
    }

    @Test
    @DisplayName("admin 基线恒通 (不受勾选影响), 树点为空也放行")
    void adminBaseAlwaysPasses() throws Exception {
        OperatorHolder.set(1L);
        assertThat(gate(view("admin", List.of()), List.of()).preHandle(
                req("/api/settle/create"), new MockHttpServletResponse(), writeHandler())).isTrue();
    }

    @Test
    @DisplayName("树点命中放行 (can 集来自载体)")
    void treePointPasses() throws Exception {
        OperatorHolder.set(1L);
        RoleView pm = view("pm", List.of("settle.apply"));
        assertThat(gate(pm, List.of()).preHandle(
                req("/api/settle/create"), new MockHttpServletResponse(), writeHandler())).isTrue();
    }

    @Test
    @DisplayName("若依 perms 命中放行 (sysadmin 域两套点并轨)")
    void menuPermPasses() throws Exception {
        OperatorHolder.set(1L);
        RoleView pm = view("pm", List.of());
        assertThat(gate(pm, List.of("system:user:create")).preHandle(
                req("/api/sysadmin/user-create"), new MockHttpServletResponse(), writeHandler())).isTrue();
    }

    @Test
    @DisplayName("基线不中且点全不中 → 403 + AUTH-403 信封, 放行判 false, 越权尝试落账")
    void noBaseNoPointDenied() throws Exception {
        OperatorHolder.set(1L);
        RoleView pm = view("pm", List.of("settle.apply"));
        MockHttpServletResponse res = new MockHttpServletResponse();
        boolean pass = gate(pm, List.of()).preHandle(req("/api/settle/reject"), res, writeHandler());
        assertThat(pass).isFalse();
        assertThat(res.getStatus()).isEqualTo(403);
        assertThat(res.getContentAsString()).contains("AUTH-403").contains("无权访问");
        SysOpLogEntity row = recordedRow();
        assertThat(row.getOk()).isFalse();
        assertThat(row.getErrCode()).isEqualTo(CommonErrorCode.FORBIDDEN.code());
        assertThat(row.getUri()).isEqualTo("/api/settle/reject");
    }

    @Test
    @DisplayName("多值挂点任一命中即放行 (settle/pass 四审批点)")
    void anyOfMultiplePointsPasses() throws Exception {
        OperatorHolder.set(1L);
        RoleView supplier = view("supplier", List.of("settle.confirm"));
        assertThat(gate(supplier, List.of()).preHandle(
                req("/api/settle/pass"), new MockHttpServletResponse(), writeHandler())).isTrue();
        RoleView finance = view("finance", List.of("settle.finApprove"));
        assertThat(gate(finance, List.of()).preHandle(
                req("/api/settle/pass"), new MockHttpServletResponse(), writeHandler())).isTrue();
    }

    @Test
    @DisplayName("上线线 L14 换格: /api/file/upload 挂点集 —— 无点角色 403, 任一击中放行 (KB5 后八点并集)")
    void fileUploadIsGatedByTheRegisteredConsumerPoints() throws Exception {
        OperatorHolder.set(1L);
        assertThat(policy.writeAcl().get("/api/file/upload").bases()).containsExactly("admin");
        assertThat(policy.writeAcl().get("/api/file/upload").points()).containsExactlyInAnyOrder(
                "ar.entry", "bill.upload", "contract.edit", "kbfile.upload",
                "personnel.employee.edit", "reim.apply", "supplier.selfEdit",
                "demand.use", "inquiry.edit"); // 需求管理刀 (V273 第八点) + 询报价记录 (V383 第九点)
        // KB5 七点 + personnel.employee.edit (P1 人事附件/导入共用上传口, 挂编辑点; 方法内按 biz 精判)
        // 审批解耦刀 (2026-10-29): approval.form.apply 退出本口 —— 审批附件走 /api/file/upload-approval
        // 登录口 (NO_GATE), 点点全不中 (新建角色/未挂业务点) 即被拦 —— L14 前它是 bases=["*"], 只要登录就能往六个业务目录落盘
        MockHttpServletResponse res = new MockHttpServletResponse();
        assertThat(gate(view("employee", List.of()), List.of()).preHandle(
                req("/api/file/upload"), res, writeHandler())).isFalse();
        assertThat(res.getStatus()).isEqualTo(403);
        assertThat(gate(view("employee", List.of()), List.of()).preHandle(
                req("/api/file/upload-approval"), new MockHttpServletResponse(), writeHandler())).isTrue(); // 审批附件登录口, 无点放行
        // 报销发起必传发票 / 供应商自助传执照 / 结算单传盖章件: 三族各凭自己那一点过闸
        assertThat(gate(view("employee", List.of("reim.apply")), List.of()).preHandle(
                req("/api/file/upload"), new MockHttpServletResponse(), writeHandler())).isTrue();
        assertThat(gate(view("supplier", List.of("supplier.selfEdit")), List.of()).preHandle(
                req("/api/file/upload"), new MockHttpServletResponse(), writeHandler())).isTrue();
        assertThat(gate(view("business", List.of("bill.upload")), List.of()).preHandle(
                req("/api/file/upload"), new MockHttpServletResponse(), writeHandler())).isTrue();
        assertThat(gate(view("admin", List.of()), List.of()).preHandle(
                req("/api/file/upload"), new MockHttpServletResponse(), writeHandler())).isTrue();
    }

    private static MockHttpServletRequest req(String uri) {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", uri);
        req.setRequestURI(uri);
        return req;
    }

    /** deny 唯一一次落账行 */
    private SysOpLogEntity recordedRow() {
        ArgumentCaptor<SysOpLogEntity> captor = ArgumentCaptor.forClass(SysOpLogEntity.class);
        verify(opLogMapper).insert(captor.capture());
        return captor.getValue();
    }

    /** 写映射占位: 拦截器按方法级四种写映射判定对象, 占位方法必须真挂注解 */
    private HandlerMethod writeHandler() throws NoSuchMethodException {
        return new HandlerMethod(this, getClass().getDeclaredMethod("writeStub"));
    }

    private HandlerMethod readHandler() throws NoSuchMethodException {
        return new HandlerMethod(this, getClass().getDeclaredMethod("readStub"));
    }

    @PostMapping
    void writeStub() {
    }

    @GetMapping
    void readStub() {
    }
}
