package com.jc.oa.settle.service;

import com.jc.oa.common.code.NextCodeContributor;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.mapper.SettleApplyMapper;
import com.jc.oa.settle.mapper.SettleUrgeLogMapper;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import com.jc.oa.settle.mapping.SettleMapping;
import com.jc.oa.common.base.OaTexts;

/**
 * 结算域发号 (OPT-B2)：申请单号 SA-YYMM-NNN、催办编号 UG-NNN。
 *
 * <p>直接转调写路径在用的 {@link SettleMapping} 同一函数 —— 预览与落库共用一套规则，
 * 不存在「端点算一个号、写库算另一个号」的第二真相。</p>
 */
@Component
@RequiredArgsConstructor
public class SettleNextCodeContributor implements NextCodeContributor {

    private final SettleApplyMapper applyMapper;
    private final SettleUrgeLogMapper urgeMapper;

    @Override
    public List<String> domains() {
        return List.of(SettleConstants.DOMAIN_APPLY, SettleConstants.DOMAIN_URGE);
    }

    @Override
    public String point(String domain) {
        // 申请号消费点 = 结算申请, 催办编号消费点 = 催促 (SettleController 同款挂点)
        return SettleConstants.DOMAIN_APPLY.equals(domain)
                ? SettleConstants.APPLY_POINT : SettleConstants.URGE_POINT;
    }

    @Override
    public String next(String domain, String period) {
        return switch (domain) {
            // 申请号按月递增，期间缺失会退化成 "SA--001" 这种残号，宁可报错不给
            case SettleConstants.DOMAIN_APPLY -> SettleMapping.nextApplyCode(applyMapper, requirePeriod(domain, period));
            case SettleConstants.DOMAIN_URGE -> SettleMapping.nextUrgeCode(urgeMapper);
            default -> throw SettleErrorCode.CODE_DOMAIN_BAD.of(domain);
        };
    }

    private static String requirePeriod(String domain, String period) {
        if (!OaTexts.hasText(period)) {
            throw SettleErrorCode.PERIOD_REQUIRED.of(domain);
        }
        return period;
    }
}
