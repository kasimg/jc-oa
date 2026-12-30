package com.jc.oa.common.code;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.web.CommonErrorCode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import com.jc.oa.common.base.OaTexts;

/**
 * 发号聚合服务 (OPT-B2) —— {@code GET /api/next-code} 背后的装配纪律与算法。
 *
 * <p>为什么号要由服务端算：客户端只看得见自己权限范围内的行 (bootstrap 表经
 * BootstrapNarrower 收窄)，自己按可见行推「下一个号」必然撞上看不见的既有单号。
 * 原站的处置是发号后把号回给客户端、由客户端写回 (RowsController.nextCode + /api/rows)；
 * <b>本仓反过来做更稳</b>：号只在服务端落库 (各写路径在 {@code @Transactional} 内现算 +
 * 库侧 uk 兜底)，本服务只是把<b>同一个算法</b>开一个只读出口，供表单预览与联调对账。
 * 所以预览号不是预留号 —— 两次调用之间隔了并发，落库以写路径重算的结果为准。</p>
 *
 * <p>错误载体照本仓约定，不抄原站的 {@code {error}} + HTTP 400：未知域 → HTTP 200 +
 * envelope {@code COMMON-0001} (先例 OPT-01)。</p>
 */
@Slf4j
@Component
public class NextCodeService {

    /** domain → 承接者；构造期建表并拒绝重复登记 (同 PermissionPolicy 的 fail-fast 纪律) */
    private final Map<String, NextCodeContributor> registry;

    private final PointGate gate;

    public NextCodeService(List<NextCodeContributor> contributors, PointGate gate) {
        Map<String, NextCodeContributor> map = new LinkedHashMap<>();
        for (NextCodeContributor contributor : contributors) {
            for (String domain : contributor.domains()) {
                if (map.put(domain, contributor) != null) {
                    throw new IllegalStateException(CodeConstants.ERR_DOMAIN_DUP + domain);
                }
            }
        }
        this.registry = Map.copyOf(map);
        this.gate = gate;
        log.info(CodeConstants.LOG_REGISTERED, registry.keySet());
    }

    /**
     * 入册域见各 NextCodeContributor 实现; period 只有按月发号的域吃。
     * FX6 补闸: 预览挂目标域写点 ({@link NextCodeContributor#point}) ——
     * 有该域写点才给号, 无点折 AUTH-403 信封 (业务异常恒 200 先例)。
     */
    public NextCodeView nextCode(String domain, String period) {
        String key = domain == null ? EMPTY : OaTexts.trim(domain);
        NextCodeContributor contributor = registry.get(key);
        if (contributor == null) {
            throw CommonErrorCode.CODE_DOMAIN_BAD.of(key);
        }
        if (!gate.holds(contributor.point(key))) {
            throw CommonErrorCode.FORBIDDEN.of();
        }
        return new NextCodeView(key, contributor.next(key, period == null ? EMPTY : OaTexts.trim(period)));
    }
}
