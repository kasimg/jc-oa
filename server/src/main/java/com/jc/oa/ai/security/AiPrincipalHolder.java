package com.jc.oa.ai.security;

import com.jc.oa.ai.AiConstants;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** AI 请求认证主体读取单点 (请求属性 ai.keyPrincipal)。 */
public final class AiPrincipalHolder {

    private AiPrincipalHolder() {
    }

    public static AiKeyPrincipal current() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            Object value = attrs.getRequest().getAttribute(AiConstants.ATTR_KEY_PRINCIPAL);
            if (value instanceof AiKeyPrincipal principal) {
                return principal;
            }
        }
        return null;
    }
}
