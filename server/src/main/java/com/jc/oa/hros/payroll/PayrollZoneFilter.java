package com.jc.oa.hros.payroll;

import com.jc.oa.hros.payroll.enums.PayrollZoneEnum;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 薪酬区请求上下文装配 (V333): 保密区接口前缀 /api/payroll-confidential → CONFIDENTIAL;
 * 自助接口 /api/payroll/self/ → CROSS (跨两区只读本人); 其余 NORMAL。
 * 请求结束必清 ThreadLocal (线程池复用防串区)。
 */
@Component
public class PayrollZoneFilter extends OncePerRequestFilter {

    /** 保密区接口前缀 (镜像普通 /api/payroll 的全部端点) */
    public static final String CONFIDENTIAL_API_PREFIX = "/api/payroll-confidential";
    /** 普通自助接口前缀 (web 员工中心 + app 共用; 跨两区取本人数据) */
    public static final String SELF_API_PREFIX = "/api/payroll/self/";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        String uri = request.getRequestURI();
        try {
            if (isConfidentialPath(uri)) {
                PayrollZoneHolder.set(PayrollZoneEnum.CONFIDENTIAL);
            } else if (uri.startsWith(SELF_API_PREFIX)) {
                PayrollZoneHolder.setCross();
            } else {
                PayrollZoneHolder.set(PayrollZoneEnum.NORMAL);
            }
            filterChain.doFilter(request, response);
        } finally {
            PayrollZoneHolder.clear();
        }
    }

    public static boolean isConfidentialPath(String uri) {
        return uri != null
                && (uri.equals(CONFIDENTIAL_API_PREFIX) || uri.startsWith(CONFIDENTIAL_API_PREFIX + "/"));
    }
}