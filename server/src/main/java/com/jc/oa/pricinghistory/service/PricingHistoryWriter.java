package com.jc.oa.pricinghistory.service;

import com.jc.oa.pricinghistory.dto.PricingHistoryInput;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 历史计价台账统一写入口 (各业务域钩子唯一门面, ticket 06):
 * 询报价记录/项目计价/供应商参考价/客户结算/执行结算自动沉淀, 不增加经办人手工录入.
 * 调用方事务内同传播执行; 生产域只经此口写历史台账, 历史只追加.
 */
@Component
@Transactional
@RequiredArgsConstructor
public class PricingHistoryWriter {

    private final PricingHistoryInquiryWriteSupport inquirySupport;
    private final PricingHistoryProjectWriteSupport projectSupport;
    private final PricingHistorySupplierWriteSupport supplierSupport;
    private final PricingHistoryBaseWriteSupport baseSupport;
    private final PricingHistoryCustomerWriteSupport customerSupport;
    private final PricingHistoryExecutionWriteSupport executionSupport;

    public void recordInquiry(PricingHistoryInput.Inquiry input) {
        if (input != null) {
            inquirySupport.record(input);
        }
    }

    public void recordProject(PricingHistoryInput.Project input) {
        if (input != null) {
            projectSupport.record(input);
        }
    }

    public void recordSupplier(PricingHistoryInput.Supplier input) {
        if (input != null) {
            supplierSupport.record(input);
        }
    }

    public void recordBase(PricingHistoryInput.Base input) {
        if (input != null) {
            baseSupport.record(input);
        }
    }

    public void recordCustomerSettlement(PricingHistoryInput.CustomerSettlement input) {
        if (input != null) {
            customerSupport.record(input);
        }
    }

    public void recordExecutionSettlement(PricingHistoryInput.ExecutionSettlement input) {
        if (input != null) {
            executionSupport.record(input);
        }
    }
}
