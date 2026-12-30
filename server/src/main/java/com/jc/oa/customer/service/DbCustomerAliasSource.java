package com.jc.oa.customer.service;

import com.jc.oa.common.permission.CustomerAliases;
import com.jc.oa.common.permission.RowMasker;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 别名源轻查实现 (PR4-4.2): 查 customers 全量行, 提取照搬 {@link RowMasker#customerAliases}
 * 单源 (name 与 short 都进别名)。FA2 面 6 起全站唯一别名源 —— bootstrap 聚合路径的收窄链
 * 也从本类取 (收窄前 tables 提取随 customers 行 Map 化一并退役), 删键前读别名的时序戒律由
 * 「窄器入口先取别名、消费全在其后」+ 轻查与收窄无涉天然满足 (BootstrapGoldenFace6Test 的
 * employee 档 customers 整键不发仍见代号形状为集成证据)。
 */
@Component
@RequiredArgsConstructor
public class DbCustomerAliasSource implements CustomerAliases {

    private final CustomerQueryService customerQueryService;

    @Override
    public Map<String, String> current() {
        return RowMasker.customerAliases(Map.of(RowMasker.CUSTOMER_TABLE, customerQueryService.rows()));
    }
}
