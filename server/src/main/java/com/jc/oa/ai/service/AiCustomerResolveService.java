package com.jc.oa.ai.service;

import com.jc.oa.ai.dto.AiCustomerResolveItemView;
import com.jc.oa.ai.dto.AiCustomerResolveRequest;
import com.jc.oa.ai.dto.AiCustomerResolveView;
import com.jc.oa.ai.mapper.AiCustomerRefMapper;
import com.jc.oa.ai.mapper.AiCustomerRefMapper.CustomerRow;
import com.jc.oa.ai.mapping.AiCustomerMapping;
import com.jc.oa.common.permission.BootstrapKeys;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 客户批量匹配服务 (纯读, 零副作用): 池 = live 客户经 customers 读键窄化, 逐项按
 * 名称/简称/代号精确匹配 (trim + 小写), 逐项态/计数全走 {@link AiCustomerMapping} 单源。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class AiCustomerResolveService {

    private final AiCustomerRefMapper customerRefs;
    private final AiAccessValidator access;

    /** 批量解析: 不可读整键不发时 access 抛 AI-0008 (HTTP 403 FORBIDDEN) */
    public AiCustomerResolveView resolve(AiCustomerResolveRequest req) {
        List<CustomerRow> rows = access.readable(BootstrapKeys.CUSTOMERS,
                customerRefs.customers());
        Map<String, List<CustomerRow>> index = AiCustomerMapping.indexOf(rows);
        List<AiCustomerResolveItemView> items = req.items().stream()
                .map(item -> AiCustomerMapping.itemOf(item.sourceRef(),
                        index.getOrDefault(AiCustomerMapping.norm(item.name()), List.of())))
                .toList();
        return AiCustomerMapping.viewOf(items);
    }
}
