package com.jc.oa.ar.mapper;

import com.jc.oa.ar.ArConstants;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 客户/供应商/项目/载体跨域只读反查 (cus_customer / sup_supplier / prj_project /
 * sys_field_data, 禁写; 钦定投影形态 —— 全文件无跨域写, 别域表只出现在无聚合语句, 读免登记)。
 * 客户 id 输出口径 = String.valueOf(id) (D-cust 契约 §5-B「id 类型」, mock 'C101' 与后端
 * "101" 的差异是既定预期); 供应商 = "S-" + 4 位零填充 (D-sup 口径, 前端进项票 customer)。
 */
@Mapper
public interface ArRefMapper {

    /** 单客户定位 (写侧校验+名快照; 查无返回 null → AR-0005) */
    record CustRef(Long cid, String cname) {
    }

    /** 客户 id 全量索引 (读侧 customer 键 = String.valueOf(id), D-cust §5-B 口径; 量级小) */
    @Select("select id as cid from cus_customer where deleted = false")
    List<Long> customers();

    /** 全量客户显示名投影 (B5, Q-C 跨域显示铁律: receivables/invoices/custMap 行内 customerShort
     *  服务端解析进行, 前端禁拉客户主档拼显示); 软删行不进, 悬空 id → 行字段空串 (B3 同律) */
    @Select("select id, short_name from cus_customer where deleted = false")
    List<CustShortRef> customerShorts();

    record CustShortRef(Long id, String shortName) {
    }

    /** 单客户定位 (写侧校验+名快照; 查无返回 null → AR-0005) */
    @Select("select id as cid, name as cname from cus_customer where id = #{id} and deleted = false limit 1")
    CustRef customerById(@Param(ArConstants.ID) Long id);

    /** id→供应商名快照 (进项票/映射校验; 编号读侧按 "S-" + %04d 现算, 不装载) */
    @Select("select id as sid from sup_supplier where deleted = false")
    List<Long> suppliers();

    /** 项目投影行 (pid/pcode/pname/pstatus/customerId, 具名化 2026-10-11 + 客户归属校验) */
    record PrjRef(Long pid, String pcode, String pname, Integer pstatus, Long customerId) {
    }

    /** id→code 索引行 */
    record PrjCodeRef(Long pid, String pcode) {
    }

    /** 按项目编号定位 (写侧校验+推进用; 查无返回 null → 视为不推, 不报错) */
    @Select("""
        select id as pid, code as pcode, name as pname, status as pstatus,
        customer_id as customerId from prj_project
        where code = #{code} and deleted = false limit 1
        """)
    PrjRef byCode(String code);

    /** 按项目 id 定位 (应收行只存 project_id, confirm-pay 反查推进用) */
    @Select("""
        select id as pid, code as pcode, name as pname, status as pstatus,
        customer_id as customerId from prj_project
        where id = #{id} and deleted = false limit 1
        """)
    PrjRef byId(Long id);

    /** id→code 全量索引 (读侧 proj 反查; 项目量级小, 一次装载) */
    @Select("select id as pid, code as pcode from prj_project where deleted = false")
    List<PrjCodeRef> codeIndex();

    /** 载体行 (bid + data JSONB 文本, service 解析) */
    record CarrierRef(Long bid, String data) {
    }

    /** 读单笔应收的附件 JSON (无行/null → 空; data::text 交 service 解析) */
    @Select("""
        select data::text as data from sys_field_data
        where biz_object = 'fin_receivable' and biz_id = #{bizId} and deleted = false limit 1
        """)
    String dataOf(@Param(ArConstants.BIZ_ID) Long bizId);

    /** 全量装载 (读聚合跑批; 该 biz_object 行数 = 有附件的应收数, 量级小) */
    @Select("""
        select biz_id as bid, data::text as data from sys_field_data
        where biz_object = 'fin_receivable' and deleted = false
        """)
    List<CarrierRef> loadAll();

    /** 客户结算期关联校验投影 (ticket 04: 结算期归属项目/客户/金额; 跨域只读投影) */
    record SettlePeriodRef(Long sid, Long projectId, Long customerId, String period, LocalDate startOn,
            LocalDate endOn, BigDecimal amountTotal, String snapshotCustomerName) {
    }

    /** 按 id 取客户结算期 (查无返回 null → AR-0009); 客户归属优先历史快照, 存量缺快照回落项目当前客户 */
    @Select("""
        select sc.id as sid, sc.project_id as projectId,
        coalesce(sc.snapshot_customer_id, p.customer_id) as customerId,
        sc.period, sc.start_on as startOn, sc.end_on as endOn,
        sc.amount_total as amountTotal, sc.snapshot_customer_name as snapshotCustomerName
        from settle_customer sc
        join prj_project p on p.id = sc.project_id and p.deleted = false
        where sc.id = #{id} and sc.deleted = false limit 1
        """)
    SettlePeriodRef settlePeriodById(@Param(ArConstants.ID) Long id);

    /** 关联写前对目标客户结算行加数据库行锁 (按 id 升序调用, 与客户结算更正串行) */
    @Select("""
        select sc.id from settle_customer sc
        where sc.id = #{id} and sc.deleted = false
        for update
        """)
    Long lockSettlePeriod(@Param(ArConstants.ID) Long id);

    /** 发票关联结算期投影行 (发票读侧下钻: 关联金额快照 + 结算期当前金额) */
    record InvoiceLinkRef(Long invoiceId, Long settleId, BigDecimal linkAmount, String period,
            LocalDate startOn, LocalDate endOn, BigDecimal settleAmount) {
    }

    /** 按发票 id 集批量取关联结算期 (一次查禁 N+1; 跨域只读投影) */
    @Select("""
        <script>
        select l.invoice_id as invoiceId, l.settle_customer_id as settleId, l.link_amount as linkAmount,
        s.period as period, s.start_on as startOn, s.end_on as endOn, s.amount_total as settleAmount
        from fin_invoice_settle_link l
        left join settle_customer s on s.id = l.settle_customer_id and s.deleted = false
        where l.deleted = false
          and l.invoice_id in <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>
        order by l.id
        </script>
        """)
    List<InvoiceLinkRef> linksForInvoices(@Param(ArConstants.IDS) List<Long> ids);
}
