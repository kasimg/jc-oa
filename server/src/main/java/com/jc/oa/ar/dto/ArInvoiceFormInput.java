package com.jc.oa.ar.dto;

import com.jc.oa.common.trail.dto.TrailFieldChangeInput;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 销项发票登记/更正校验产物 (ticket 04): 字段/归属/原件/OCR 原值与确认值/更正前后值。
 * 住 dto 包: 批量 OCR 原值/确认值以 Map 承载, 服务层只透传给留痕钩子。
 */
public final class ArInvoiceFormInput {

    private ArInvoiceFormInput() {
    }

    /** 客户+项目归属 (项目必须属于所选客户) */
    public record Target(Long customerId, String customerName, Long projectId, String projectName,
            String projCode) {
    }

    /** 校验后的票面字段 (launch/update 共用) */
    public record Fields(String invoiceNo, LocalDate issuedOn, String type, BigDecimal taxRate,
            int deduct, BigDecimal amountIncl, BigDecimal amountExcl, BigDecimal taxAmount,
            String buyerName, String buyerTaxId, String sellerName, String sellerTaxId, Target target) {
    }

    /** 发票原件附件 (path 必须为 ar 域落盘路径) */
    public record Attachment(String name, Long size, String type, String path) {
    }

    /** 校验后的开票登记输入 (dueOn = 约定回款日, 可选; 空则由异常中心按约定账期推算) */
    public record Launch(Fields fields, Attachment attachment, Map<String, Object> ocrRaw,
            Map<String, Object> confirmed, LocalDate dueOn) {
    }

    /** 校验后的更正输入 (changes 空 = 无字段变化) */
    public record Update(Fields fields, List<TrailFieldChangeInput> changes) {
    }
}
