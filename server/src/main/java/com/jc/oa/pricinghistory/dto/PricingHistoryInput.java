package com.jc.oa.pricinghistory.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 历史计价台账写入口的领域输入 (各业务域钩子只传本域事实, 统一由历史计价域沉淀):
 * 询报价记录、项目承接报价/执行计价明细、供应商时段参考价、客户结算期、执行结算申请.
 */
public final class PricingHistoryInput {

    private PricingHistoryInput() {
    }

    /** 询报价记录快照与调价前后值 */
    public record Inquiry(Long id, Integer version, Long customerId, String customerName, LocalDate bizDate,
            String stage, String dataType, String unit, String queue, BigDecimal quotePrice,
            BigDecimal quoteAmount, String conditionsJson, String rawNote, String source, Integer status,
            Long projectId, String lostReason, String attachmentsJson, String action, String reason,
            BigDecimal beforeQuotePrice) {
    }

    /** 客户计价行 (承接报价) 快照 */
    public record CustomerLine(Long id, Long customerStageId, String dataType, String unit, String queue,
            String remark, BigDecimal arPrice, BigDecimal estQty, Integer supplierHeadcount,
            Boolean disabled) {
    }

    /** 执行计价明细 (项目执行参考价/完成量) 快照 (available = 父行未停用 AND 自身未停用) */
    public record ExecDetail(Long id, Long customerPricingId, String stage, String dataType, String unit,
            String queue, String remark, BigDecimal apPrice, BigDecimal doneQty, BigDecimal doneManual,
            BigDecimal baseDone, Boolean disabled, Boolean available) {
    }

    /** 项目计价维护前后对比 (客户计价行 + 执行计价明细) */
    public record Project(Long projectId, List<CustomerLine> beforeCustomerLines,
            List<CustomerLine> afterCustomerLines, List<ExecDetail> beforeExecDetails,
            List<ExecDetail> afterExecDetails, String reason) {
    }

    /** 供应商参考价时段 (ranges JSONB 项) */
    public record SupplierRange(String ap, String ar, String from, String to, String note) {
    }

    /** 供应商参考价行快照 */
    public record SupplierLine(Long executionDetailId, Long customerPricingId, String stage,
            String dataType, String unit, String queue, String remark, BigDecimal apPrice,
            List<SupplierRange> ranges) {
    }

    /** 供应商参考价维护 (新增/平铺改价/时段区间增删改) 前后对比 */
    public record Supplier(Long projectId, Long supplierId, List<SupplierLine> beforeLines,
            List<SupplierLine> afterLines, String reason, LocalDate effectiveFrom, String event) {
    }

    /** 基地参考价行快照 */
    public record BaseLine(Long baseId, String baseName, Long executionDetailId,
            Long customerPricingId, String stage, String dataType, String unit, String queue,
            String remark, BigDecimal apPrice) {
    }

    /** 基地参考价维护 (挂载/改价/取消挂载/改单位清空) 前后对比 */
    public record Base(Long projectId, List<BaseLine> beforeLines, List<BaseLine> afterLines,
            String reason, LocalDate effectiveFrom, String event) {
    }

    /** 客户结算明细行快照 (含客户侧系数/奖惩/最终金额) */
    public record CustomerSettlementLine(Long id, Long customerPricingId, String pricingKey,
            String customerStageId, String customerStageName, String stage, String dataType, String unit,
            String queue, String pricingRemark, BigDecimal arPrice, BigDecimal qty, BigDecimal amount,
            Integer coef, BigDecimal bonus, BigDecimal finalAmount, String remark,
            String calcBasisJson) {
    }

    /** 客户结算期保存/更正快照 (含税总额模式无明细行, 仅标总额) */
    public record CustomerSettlement(Long id, Integer version, Long projectId, String projectCode,
            String projectName, String period, LocalDate startOn, LocalDate endOn, String mode,
            BigDecimal amountTotal, Long customerId, String customerName, String industry, String owner,
            String pm, List<CustomerSettlementLine> lines, boolean correction, String reason) {
    }

    /** 执行结算申请明细行快照 */
    public record ExecutionSettlementLine(Long id, Long combinationRowId, Long customerPricingId,
            String dataType, String unit, String queue, String pricingRemark, String remark,
            BigDecimal qty, BigDecimal price, BigDecimal amount, BigDecimal bonus, Integer coef,
            BigDecimal listPrice, Boolean priceEdited, Boolean amountEdited, BigDecimal finalAmount,
            String calcBasisJson) {
    }

    /** 执行结算申请提交/审批/结算事件快照 */
    public record ExecutionSettlement(Long applyId, String applyCode, Long projectId, String projectName,
            Long supplierId, String supplierName, String period, String payMonth, Integer status,
            String event, Integer version, LocalDate settledOn, String reason,
            List<ExecutionSettlementLine> lines) {
    }
}
