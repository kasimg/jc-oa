package com.jc.oa.ar.service;

import com.jc.oa.ar.ArErrorCode;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * 手动应收归属校验: 所选客户须与项目当前所属客户一致.
 * 保留裁决: 与开票校验 ArInvoiceValidator#requireTarget 的客户-项目归属同口径; 换客户后旧页面/直调
 * 仍带原客户提交时拒绝, 防止原客户应收挂到已换客户项目 (ADR 0014 并发/边界要求).
 */
@Component
public class ArEntryValidator {

    public void requireCustomerProjectMatch(Long customerId, Long projectCustomerId) {
        if (!Objects.equals(customerId, projectCustomerId)) {
            throw ArErrorCode.FORM_INVALID.of();
        }
    }
}
