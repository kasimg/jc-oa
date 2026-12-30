package com.jc.oa.settle.mapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 项目月度对账台账跨域只读投影 (ticket 08): 销项发票/应收单/客户回款/发票结算关联的纯投影,
 * 聚合与口径计算全部回到 settle 域服务内存完成 (无聚合语句; 钦定 *RefMapper 投影形态)。
 */
@Mapper
public interface SettleReconcileRefMapper {

    /** 项目主档 + 客户归属投影 (台账行元数据当前主档回落来源; 跨项目全量, 量级小) */
    record LedgerProjectRef(Long pid, String pcode, String pname, Long customerId,
            String customerName, String customerShort, String industry, String tags, String pm,
            String owners, String bizOwner) {
    }

    /** 全量非删项目主档 (含 tags/行业/负责人当前值) */
    @Select("""
        select p.id as pid, p.code as pcode, p.name as pname, p.customer_id as customerId,
        c.name as customerName,
        coalesce(nullif(c.short_name, ''), c.name) as customerShort,
        c.industry as industry, p.tags::text as tags, p.pm as pm,
        p.biz_owners::text as owners, p.biz_owner as bizOwner
        from prj_project p
        left join cus_customer c on c.id = p.customer_id and c.deleted = false
        where p.deleted = false
        order by p.id
        """)
    List<LedgerProjectRef> ledgerProjects();

    /** 销项发票投影 (direction=1; 票面日期/价税合计/开票主体/购销双方) */
    record InvoiceRef(Long id, String invoiceNo, Integer direction, String invoiceType,
            LocalDate issuedOn, BigDecimal amountIncl, BigDecimal amountExcl, BigDecimal taxAmount,
            BigDecimal taxRate, Integer payState, Long customerId, Long projectId,
            String sellerName, String sellerTaxId, String buyerName, String buyerTaxId,
            Integer version, String remark) {
    }

    /** 全量销项发票 (direction=1) */
    @Select("""
        select id, invoice_no as invoiceNo, direction, invoice_type as invoiceType,
        issued_on as issuedOn, amount_incl as amountIncl, amount_excl as amountExcl,
        tax_amount as taxAmount, tax_rate as taxRate, pay_state as payState,
        customer_id as customerId, project_id as projectId,
        seller_name as sellerName, seller_tax_id as sellerTaxId,
        buyer_name as buyerName, buyer_tax_id as buyerTaxId, version, remark
        from fin_invoice
        where direction = 1 and deleted = false
        order by id
        """)
    List<InvoiceRef> ledgerInvoices();

    /** 发票↔客户结算期关联投影 */
    record InvoiceLinkRef(Long id, Long invoiceId, Long settleId, BigDecimal linkAmount) {
    }

    /** 全量有效发票结算关联 */
    @Select("""
        select id, invoice_id as invoiceId, settle_customer_id as settleId,
        link_amount as linkAmount
        from fin_invoice_settle_link
        where deleted = false
        order by id
        """)
    List<InvoiceLinkRef> ledgerInvoiceLinks();

    /** 应收单投影 (存量已回款无到账行补入 + 下钻明细) */
    record ReceivableRef(Long id, String code, Long customerId, String customerName,
            Long projectId, String projectName, Long invoiceId, String invoiceNo,
            BigDecimal amount, Integer status, LocalDate dueOn, LocalDate receivedOn,
            String remark, LocalDateTime createdAt) {
    }

    /** 全量应收单 */
    @Select("""
        select id, code, customer_id as customerId, customer_name as customerName,
        project_id as projectId, project_name as projectName, invoice_id as invoiceId,
        invoice_no as invoiceNo, amount, status, due_on as dueOn, received_on as receivedOn,
        remark, created_at as createdAt
        from fin_receivable
        where deleted = false
        order by id
        """)
    List<ReceivableRef> ledgerReceivables();

    /** 客户回款到账行投影 */
    record ReceiptRef(Long id, Long receivableId, String receivableCode, Long customerId,
            Long projectId, BigDecimal amount, LocalDate receivedOn, Long batchId, String source,
            String operatorName, LocalDateTime createdAt) {
    }

    /** 全量客户回款到账记录 (append-only) */
    @Select("""
        select id, receivable_id as receivableId, receivable_code as receivableCode,
        customer_id as customerId, project_id as projectId, amount,
        received_on as receivedOn, batch_id as batchId, source,
        operator_name as operatorName, created_at as createdAt
        from fin_receivable_receipt
        order by id
        """)
    List<ReceiptRef> ledgerReceipts();

    /** 按项目编号定位客户+项目归属 (发票/应收 unmapped 校验与明细参数校验用) */
    record ProjectCustomerRef(Long pid, String pcode, String pname, Long customerId,
            String customerName) {
    }

    @Select("""
        select p.id as pid, p.code as pcode, p.name as pname, p.customer_id as customerId,
        c.name as customerName
        from prj_project p
        left join cus_customer c on c.id = p.customer_id and c.deleted = false
        where p.code = #{code} and p.deleted = false limit 1
        """)
    ProjectCustomerRef projectByCode(@Param("code") String code);

    /** 按 id 集批量取发票关联的应收单 (下钻: invoice → 应收单) */
    @Select("""
        <script>
        select id, code, customer_id as customerId, customer_name as customerName,
        project_id as projectId, project_name as projectName, invoice_id as invoiceId,
        invoice_no as invoiceNo, amount, status, due_on as dueOn, received_on as receivedOn,
        remark, created_at as createdAt
        from fin_receivable
        where deleted = false
          and invoice_id in <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>
        order by id
        </script>
        """)
    List<ReceivableRef> receivablesByInvoiceIds(@Param("ids") List<Long> ids);
}
