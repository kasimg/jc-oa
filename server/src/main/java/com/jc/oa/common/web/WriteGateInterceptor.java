package com.jc.oa.common.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jc.oa.common.audit.OpLogWriter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.PermissionPolicy;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.WriteAclRules;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 写闸 : 全部业务写端点的统一授权判定点。
 *
 * <p>判定对象 = HandlerMethod 上挂四种写映射的端点 (与生成器、OpLogAspect 同一判据)。判据 =
 * policy.writeAcl (结构层唯一载体, 由端点上的 {@code @RequiresPoint}/@PreAuthorize 经生成器导出,
 * 经 {@link PermissionPolicy#findWrite} 精确或 {var} 模板查找): bases 含 {@code "*"}
 * (会话/自助/域内有意不设闸端点) 或含当前会话基线 (admin 基线恒在 —— SRC 戒律「管理员不受勾选影响,
 * 误勾选不能把自己关在门外」) 即放行; 否则要求有效功能点集 (树点 ∪ 若依 perms, {@link UserPointsSource})
 * 命中任一点 (SRC writePoints 语义)。全不中 → HTTP 403 + AUTH-403 信封, 与 SecurityConfig
 * accessDeniedHandler 同形。</p>
 *
 * <p>两条边界 (审计覆盖刀 2026-10-31 翻面): ① policy 里查不到的写映射 <b>fail-closed 403</b> ——
 * 此前「查不到放行」的前提是「生成器扫全部写映射」, 实证生成器正则漏了 value=/常量引用两种写法共 14 端点,
 * 双静默 (不设闸 + 不留痕); 现 WriteEndpointArchTest 按字节码对账 + FreshTest 逐字节钉, 查不到只剩
 * 「漏重跑生成器」一种可能, 403 比敞开安全。非写映射 (GET 等) 不归本闸, 照常放行。② 401 (未登录)
 * 不归本闸 —— anyRequest.authenticated 在 security 链已拒, 走到这里的会话必有身份, bases={@code "*"}
 * 的短路只是让 permit 链 (login/activate/entry) 不必解析角色。</p>
 *
 * <p>拒绝即留痕: 403 两种情形 (未登记 / 点不中) 均落 sys_op_log 一行 ok=false FORBIDDEN —— OpLogAspect
 * 原自述盲区「preHandle 拒掉不进 handler」在此补齐; 无 handler 入参, params 落空对象。</p>
 */
@Component
public class WriteGateInterceptor implements HandlerInterceptor {

    private static final Object[] NO_ARGS = {};

    private final PermissionPolicy policy;
    private final PointGate gate;
    private final ObjectMapper objectMapper;
    private final OpLogWriter opLog;

    public WriteGateInterceptor(PermissionPolicy policy, PointGate gate, ObjectMapper objectMapper,
            OpLogWriter opLog) {
        this.policy = policy;
        this.gate = gate;
        this.objectMapper = objectMapper;
        this.opLog = opLog;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response,
            Object handler) throws IOException {
        if (!(handler instanceof HandlerMethod method) || !isWriteMapping(method)) {
            return true;
        }
        WriteAclRules.Match match = policy.findWrite(request.getRequestURI());
        if (match == null) {
            deny(request, response, request.getRequestURI());
            return false;
        }
        PermissionPolicy.WriteRule rule = match.rule();
        if (rule.bases().contains(PermissionConstants.WILDCARD) || rule.bases().contains(gate.base())
                || gate.holds(rule.points().toArray(new String[0]))) {
            return true;
        }
        deny(request, response, match.path());
        return false;
    }

    /** 四种写映射 = 本闸判定对象 (与 GenPermissionPolicy / OpLogAspect 同一判据) */
    private static boolean isWriteMapping(HandlerMethod method) {
        return method.hasMethodAnnotation(PostMapping.class) || method.hasMethodAnnotation(PutMapping.class)
                || method.hasMethodAnnotation(DeleteMapping.class) || method.hasMethodAnnotation(PatchMapping.class);
    }

    /** 403 信封 + 越权尝试留痕 (ok=false / FORBIDDEN; 未进 handler, 耗时记 0) */
    private void deny(HttpServletRequest request, HttpServletResponse response, String uri) throws IOException {
        opLog.record(request, uri, NO_ARGS, false, CommonErrorCode.FORBIDDEN.code(), 0);
        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        objectMapper.writeValue(response.getWriter(), ApiResult.fail(CommonErrorCode.FORBIDDEN));
    }
}
