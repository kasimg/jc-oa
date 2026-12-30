package com.jc.oa.common.audit;

import com.jc.oa.common.permission.PermissionPolicy;
import com.jc.oa.common.permission.WriteAclRules;
import com.jc.oa.common.web.BizException;
import com.jc.oa.common.web.CommonErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 全站写端点审计切面 (轮6 ②): @Around 切 RestController 内四种写映射 (与权限生成器、写闸同判据,
 * 新端点自动进), writeAcl 命中 (精确或 {var} 模板, {@link PermissionPolicy#findWrite} 单口) 且不是
 * 认证面才落 sys_op_log。失败也留痕 (ok=false; BizException 带码, 方法级 @PreAuthorize 拒绝记 FORBIDDEN)。
 * 入账 URI = 策略键: 模板键原样落库, 路径里的 token 段不进表。
 *
 * <p>审计覆盖刀 (2026-10-31): 写闸 403 原是本切面盲区 (preHandle 拒掉不进 handler), 现由
 * WriteGateInterceptor 自落 FORBIDDEN 行; 认证面豁免从整张 PERMIT_PATHS 收窄为
 * {@link AuditConstants#AUTH_EXEMPT_PATHS} 三条。划界: 本表 = HTTP 写面; 域留痕 *Logs = 业务面,
 * sys_oper_log = sysadmin 手工面。</p>
 */
@Aspect
@Component
@RequiredArgsConstructor
public class OpLogAspect {

    private final PermissionPolicy policy;
    private final OpLogWriter writer;

    /** pointcut = RestController 内四种写映射 (注解值字面量豁免, 红线 21) */
    @Around("within(@org.springframework.web.bind.annotation.RestController *)"
            + " && (@annotation(org.springframework.web.bind.annotation.PostMapping)"
            + " || @annotation(org.springframework.web.bind.annotation.PutMapping)"
            + " || @annotation(org.springframework.web.bind.annotation.DeleteMapping)"
            + " || @annotation(org.springframework.web.bind.annotation.PatchMapping))")
    public Object around(ProceedingJoinPoint pjp) throws Throwable {
        HttpServletRequest request = currentRequest();
        WriteAclRules.Match match = request == null ? null : policy.findWrite(request.getRequestURI());
        boolean audit = match != null && !AuditConstants.AUTH_EXEMPT_PATHS.contains(match.path());
        long startNanos = System.nanoTime();
        try {
            Object out = pjp.proceed();
            if (audit) {
                writer.record(request, match.path(), pjp.getArgs(), true, null, elapsedMs(startNanos));
            }
            return out;
        } catch (Throwable t) {
            if (audit) {
                writer.record(request, match.path(), pjp.getArgs(), false, errCodeOf(t), elapsedMs(startNanos));
            }
            throw t;
        }
    }

    /** 失败码: 业务异常带码; 方法级安全拒绝记 FORBIDDEN; 其余统一 SYS-500 */
    private static String errCodeOf(Throwable t) {
        if (t instanceof BizException biz) {
            return biz.getErrorCode().code();
        }
        if (t instanceof AccessDeniedException) {
            return CommonErrorCode.FORBIDDEN.code();
        }
        return CommonErrorCode.SYSTEM_ERROR.code();
    }

    private static HttpServletRequest currentRequest() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            return attrs.getRequest();
        }
        return null;
    }

    private static int elapsedMs(long startNanos) {
        return (int) ((System.nanoTime() - startNanos) / 1_000_000L);
    }
}
