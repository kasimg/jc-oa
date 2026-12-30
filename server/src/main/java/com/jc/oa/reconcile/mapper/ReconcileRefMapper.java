package com.jc.oa.reconcile.mapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 对账域跨域只读反查 (fin_invoice / fin_invoice_settle_link / settle_customer / prj_project /
 * cus_customer; 禁写; 钦定投影形态 —— 全文件无跨域写、无聚合语句, 只做单表投影读)。
 * 金额/版本/关联关系供逐票核对与快照计算; 写仍走各归属域写服务。
 */
@Mapper
public interface ReconcileRefMapper {

    /** 销项发票投影 (含项目/客户显示名; 供核对与读侧展示) */
    record InvoiceRef(Long id, String invoiceNo, Integer version, BigDecimal amountIncl,
            Integer direction, Integer payState, Long projectId, Long customerId, LocalDate issuedOn,
            String projectCode, String projectName, String customerName, String customerShort) {
    }

    /** 按 id 取发票 (含进项; 调用方按 direction 判销项) */
    @Select("""
        select i.id as id, i.invoice_no as invoiceNo, coalesce(i.version, 1) as version,
        i.amount_incl as amountIncl, i.direction as direction, i.pay_state as payState,
        i.project_id as projectId,
        i.customer_id as customerId, i.issued_on as issuedOn,
        coalesce(p.code, '') as projectCode, coalesce(p.name, '') as projectName,
        coalesce(c.name, '') as customerName, coalesce(c.short_name, '') as customerShort
        from fin_invoice i
        left join prj_project p on p.id = i.project_id and p.deleted = false
        left join cus_customer c on c.id = i.customer_id and c.deleted = false
        where i.id = #{id} and i.deleted = false
        limit 1
        """)
    InvoiceRef invoiceById(@Param("id") Long id);

    /** 全部销项发票投影 (读侧派生未入册核对行用) */
    @Select("""
        select i.id as id, i.invoice_no as invoiceNo, coalesce(i.version, 1) as version,
        i.amount_incl as amountIncl, i.direction as direction, i.pay_state as payState,
        i.project_id as projectId,
        i.customer_id as customerId, i.issued_on as issuedOn,
        coalesce(p.code, '') as projectCode, coalesce(p.name, '') as projectName,
        coalesce(c.name, '') as customerName, coalesce(c.short_name, '') as customerShort
        from fin_invoice i
        left join prj_project p on p.id = i.project_id and p.deleted = false
        left join cus_customer c on c.id = i.customer_id and c.deleted = false
        where i.direction = 1 and i.deleted = false
        order by i.id
        """)
    List<InvoiceRef> salesInvoices();

    /** 发票↔客户结算期有效关联投影 (结算期当前金额/版本/归属月/起止日期) */
    record LinkSettleRef(Long invoiceId, Long settleId, Integer settleVersion, BigDecimal settleAmount,
            BigDecimal linkAmount, String period, LocalDate startOn, LocalDate endOn) {
    }

    /** 按发票 id 取有效关联结算期 (结算期删除/关联逻辑删均不参与) */
    @Select("""
        select l.invoice_id as invoiceId, l.settle_customer_id as settleId,
        coalesce(s.version, 1) as settleVersion, s.amount_total as settleAmount,
        l.link_amount as linkAmount, s.period as period, s.start_on as startOn, s.end_on as endOn
        from fin_invoice_settle_link l
        join settle_customer s on s.id = l.settle_customer_id and s.deleted = false
        where l.deleted = false and l.invoice_id = #{id}
        order by l.id
        """)
    List<LinkSettleRef> linksByInvoice(@Param("id") Long id);

    /** 全部销项发票的有效关联结算期 (读侧批量一次查禁 N+1; 无聚合) */
    @Select("""
        select l.invoice_id as invoiceId, l.settle_customer_id as settleId,
        coalesce(s.version, 1) as settleVersion, s.amount_total as settleAmount,
        l.link_amount as linkAmount, s.period as period, s.start_on as startOn, s.end_on as endOn
        from fin_invoice_settle_link l
        join fin_invoice i on i.id = l.invoice_id and i.deleted = false and i.direction = 1
        join settle_customer s on s.id = l.settle_customer_id and s.deleted = false
        where l.deleted = false
        order by l.id
        """)
    List<LinkSettleRef> allSalesLinks();

    /** 当前商务负责人名下的项目编号集 (商务基线仅可查看/处理自己负责项目的差异) */
    @Select("""
        select p.code
        from prj_project p
        where p.deleted = false
          and (coalesce(p.biz_owner, '') = #{nick}
               or coalesce(p.biz_owners, '[]'::jsonb) @> jsonb_build_array(cast(#{nick} as text)))
        """)
    List<String> projectCodesByBizOwner(@Param("nick") String nick);

    /** 某笔客户结算期关联的销项发票 id (商务更正结算后触发自动重核) */
    @Select("""
        select l.invoice_id
        from fin_invoice_settle_link l
        join fin_invoice i on i.id = l.invoice_id and i.deleted = false and i.direction = 1
        where l.deleted = false and l.settle_customer_id = #{id}
        order by l.invoice_id
        """)
    List<Long> invoiceIdsBySettle(@Param("id") Long settleId);

    /** 客户结算期投影 (ticket 10: 客户已结算未开票 + 累计客户结算; 归属快照优先回落主档) */
    record CustomerSettleRef(Long id, Long projectId, String projectCode, String projectName,
            Long customerId, String customerName, String customerShort, String period,
            LocalDate startOn, LocalDate endOn, BigDecimal amountTotal, Integer version) {
    }

    /** 全量有效客户结算期 */
    @Select("""
        select s.id as id, s.project_id as projectId,
        coalesce(nullif(s.snapshot_project_code, ''), p.code, '') as projectCode,
        coalesce(nullif(s.snapshot_project_name, ''), p.name, '') as projectName,
        coalesce(s.snapshot_customer_id, p.customer_id) as customerId,
        coalesce(nullif(s.snapshot_customer_name, ''), c.name, '') as customerName,
        coalesce(nullif(s.snapshot_customer_short, ''), nullif(c.short_name, ''), c.name, '') as customerShort,
        s.period as period, s.start_on as startOn, s.end_on as endOn,
        s.amount_total as amountTotal, coalesce(s.version, 1) as version
        from settle_customer s
        left join prj_project p on p.id = s.project_id and p.deleted = false
        left join cus_customer c on c.id = coalesce(s.snapshot_customer_id, p.customer_id)
            and c.deleted = false
        where s.deleted = false
        order by s.id
        """)
    List<CustomerSettleRef> customerSettlePeriods();

    /** 应收单投影 (ticket 10: 已开票未回款/逾期; 含约定回款日与开票关联) */
    record ReceivableRef(Long id, String code, Long customerId, String customerName,
            String customerShort, Long projectId, String projectCode, String projectName,
            Long invoiceId, String invoiceNo, BigDecimal amount, Integer status, LocalDate dueOn,
            LocalDate receivedOn) {
    }

    /** 全量有效应收单 */
    @Select("""
        select r.id as id, r.code as code, r.customer_id as customerId,
        coalesce(r.customer_name, c.name, '') as customerName,
        coalesce(nullif(c.short_name, ''), c.name, '') as customerShort,
        r.project_id as projectId, coalesce(p.code, '') as projectCode,
        coalesce(r.project_name, p.name, '') as projectName,
        r.invoice_id as invoiceId, coalesce(r.invoice_no, '') as invoiceNo,
        r.amount as amount, r.status as status, r.due_on as dueOn, r.received_on as receivedOn
        from fin_receivable r
        left join prj_project p on p.id = r.project_id and p.deleted = false
        left join cus_customer c on c.id = r.customer_id and c.deleted = false
        where r.deleted = false
        order by r.id
        """)
    List<ReceivableRef> receivables();

    /** 结算申请投影 (ticket 10: 供应商已结算未成单 + 累计供应商实付) */
    record SettleApplyRef(Long id, String code, Long projectId, String projectCode,
            String projectName, String supplierName, String payerName, String period,
            Integer status, BigDecimal amountTotal) {
    }

    /** 全量有效结算申请 (单表投影, 无聚合) */
    @Select("""
        select a.id as id, a.code as code, a.project_id as projectId,
        coalesce(p.code, '') as projectCode, coalesce(p.name, a.project_name, '') as projectName,
        coalesce(a.supplier_name, '') as supplierName, coalesce(a.payer_name, '') as payerName,
        a.period as period, a.status as status, a.amount_total as amountTotal
        from settle_apply a
        left join prj_project p on p.id = a.project_id and p.deleted = false
        where a.deleted = false
        order by a.id
        """)
    List<SettleApplyRef> settleApplies();

    /** 结算单投影 (ticket 10: 结算单未付清 + 累计供应商实付) */
    record SettleBillRef(Long id, String code, String supplierName, String payerName,
            String payMonth, BigDecimal amount, Integer status, BigDecimal paidAmount) {
    }

    /** 全量有效结算单 (单表投影, 无聚合) */
    @Select("""
        select b.id as id, b.code as code, coalesce(b.supplier_name, '') as supplierName,
        coalesce(b.payer_name, '') as payerName, b.pay_month as payMonth, b.amount as amount,
        b.status as status, b.paid_amount as paidAmount
        from settle_bill b
        where b.deleted = false
        order by b.id
        """)
    List<SettleBillRef> settleBills();

    /** 结算单↔申请挂单投影 */
    record SettleBillLinkRef(Long billId, Long applyId) {
    }

    /** 全量结算单挂单关系 */
    @Select("""
        select bill_id as billId, apply_id as applyId
        from settle_bill_apply
        order by id
        """)
    List<SettleBillLinkRef> settleBillLinks();

    /** 供应商付款流水投影 (ticket 10 累计超支核实实付: 与台账同口径要求有实际打款日) */
    record SettleBillPaymentRef(Long id, Long billId, LocalDate payDate, BigDecimal amount) {
    }

    /** 全量有效付款流水 (append-only 台账, 单表投影) */
    @Select("""
        select id as id, bill_id as billId, pay_date as payDate, amount as amount
        from settle_bill_payment
        order by id
        """)
    List<SettleBillPaymentRef> settleBillPayments();
}
