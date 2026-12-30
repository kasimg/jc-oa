package com.jc.oa.ar.service;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.ar.ArConstants;
import com.jc.oa.ar.ArErrorCode;
import com.jc.oa.ar.mapper.FinInvoiceMapper;
import com.jc.oa.ar.mapper.FinReceivableMapper;
import com.jc.oa.common.code.NextCodeContributor;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import com.jc.oa.ar.mapping.ArMapping;

/**
 * 收款与开票域发号 (OPT-B2)：应收单号 AR-yymm-NN、销项发票号 {@code 25********NN}。
 *
 * <p>{@code period} 参数本域<b>不吃</b>：两个号都按「服务端今天的月/全表最大」现算，
 * 写路径 (ArFlowService / ArInvoiceService) 用的就是 {@code LocalDate.now}，
 * 允许调用方传期间只会让预览号和落库号分叉。</p>
 */
@Component
@RequiredArgsConstructor
public class ArNextCodeContributor implements NextCodeContributor {

    private final FinReceivableMapper receivableMapper;
    private final FinInvoiceMapper invoiceMapper;

    @Override
    public List<String> domains() {
        return List.of(ArConstants.DOMAIN_AR, ArConstants.DOMAIN_INVOICE);
    }

    @Override
    public String point(String domain) {
        // 应收号消费点 = 录入应收, 发票号消费点 = 开票登记 (ArController 同款挂点)
        return ArConstants.DOMAIN_AR.equals(domain)
                ? ArConstants.ENTRY : ArConstants.INVOICE_POINT;
    }

    @Override
    public String next(String domain, String period) {
        return switch (domain) {
            case ArConstants.DOMAIN_AR -> ArMapping.nextArCode(receivableMapper, OaTime.today());
            case ArConstants.DOMAIN_INVOICE -> ArMapping.nextInvoiceNo(invoiceMapper);
            default -> throw ArErrorCode.CODE_DOMAIN_BAD.of(domain);
        };
    }
}
