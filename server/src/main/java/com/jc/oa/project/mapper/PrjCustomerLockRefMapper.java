package com.jc.oa.project.mapper;

import com.jc.oa.pricinghistory.PricingHistoryConstants;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.project.ProjectCustomerLockEvidenceConstants;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 所属客户锁定判定跨域只读投影 (存量证据补查): 基地任务日报/量变日志/历史计价台账快照等.
 * *RefMapper 投影形态, 全文件禁写、无聚合; 查询按项目 id 集过滤, 单项目判定只查本项目.
 * 跨域词值统一走 ProjectCustomerLockEvidenceConstants / PricingHistoryConstants, 双源钉见 VocabularyTest.
 */
@Mapper
public interface PrjCustomerLockRefMapper {

    String PARAM_IDS = "projectIds";
    String IDS = "<foreach collection='projectIds' item='pid' open='(' separator=',' close=')'>#{pid}</foreach>";
    String AND_IDS = "<foreach collection='projectIds' item='pid' open=' and p.id in (' separator=',' close=')'>#{pid}</foreach>";
    String END = "</script>";
    String QUOTE_COMMA = "', '";

    @Select("<script>select distinct t.project_id from base_task_daily d "
            + "join base_task t on t.id = d.task_id where d.qty > 0 and t.project_id in "
            + IDS + END)
    List<Long> projectIdsWithBaseTaskDailyPositive(@Param(PARAM_IDS) List<Long> projectIds);

    @Select("<script>select distinct t.project_id from base_task_daily_log l "
            + "join base_task t on t.id = l.task_id where (l.new_qty > 0 or l.old_qty > 0) "
            + "and t.project_id in " + IDS + END)
    List<Long> projectIdsWithBaseTaskDailyLogPositive(@Param(PARAM_IDS) List<Long> projectIds);

    @Select("<script>select distinct project_id from reim_reimbursement where fee_type = "
            + ProjectCustomerLockEvidenceConstants.REIM_FEE_PROJECT + " and project_id in "
            + IDS + END)
    List<Long> projectIdsWithReimbursement(@Param(PARAM_IDS) List<Long> projectIds);

    @Select("<script>select distinct project_id from fin_expense where kind = '"
            + ProjectCustomerLockEvidenceConstants.EXPENSE_KIND_PROJECT + "' and project_id in "
            + IDS + END)
    List<Long> projectIdsWithProjectExpense(@Param(PARAM_IDS) List<Long> projectIds);

    @Select("<script>select distinct p.id from fin_expense_log l "
            + "cross join lateral (values (l.before_json), (l.after_json)) s(snap) "
            + "join prj_project p on p.code = s.snap ->> '" + ProjectCustomerLockEvidenceConstants.TRAIL_FIELD_PROJECT + "' "
            + "where s.snap ->> 'kind' = '" + ProjectCustomerLockEvidenceConstants.EXPENSE_KIND_PROJECT + "' "
            + "and coalesce(s.snap ->> '" + ProjectCustomerLockEvidenceConstants.TRAIL_FIELD_PROJECT + "', '') != ''"
            + AND_IDS + END)
    List<Long> projectIdsWithProjectExpenseHistory(@Param(PARAM_IDS) List<Long> projectIds);

    @Select("<script>select distinct project_id from fin_invoice where direction = "
            + ProjectCustomerLockEvidenceConstants.INVOICE_DIRECTION_OUT + " and project_id in "
            + IDS + END)
    List<Long> projectIdsWithInvoice(@Param(PARAM_IDS) List<Long> projectIds);

    @Select("<script>select distinct project_id from fin_receivable where project_id in "
            + IDS + END)
    List<Long> projectIdsWithReceivable(@Param(PARAM_IDS) List<Long> projectIds);

    @Select("<script>select distinct project_id from fin_receivable_receipt where project_id in "
            + IDS + END)
    List<Long> projectIdsWithReceipt(@Param(PARAM_IDS) List<Long> projectIds);

    @Select("<script>select distinct project_id from fin_receivable where project_id in "
            + IDS + " and (status = " + ProjectCustomerLockEvidenceConstants.RECEIVABLE_STATUS_PAID
            + " or received_on is not null)" + END)
    List<Long> projectIdsWithLegacyReceipt(@Param(PARAM_IDS) List<Long> projectIds);

    @Select("<script>select distinct p.id from biz_trail_record b join prj_project p on p.code = b.project_code "
            + "where b.doc_type = #{docType} and b.project_code != ''"
            + AND_IDS + END)
    List<Long> projectIdsWithTrailDoc(@Param("docType") String docType,
            @Param(PARAM_IDS) List<Long> projectIds);

    @Select("<script>select distinct p.id from biz_trail_record b "
            + "cross join lateral jsonb_array_elements(b.payload -> 'changes') c "
            + "join prj_project p on p.code = c ->> 'before' "
            + "where b.doc_type = #{docType} and b.kind = '" + ProjectCustomerLockEvidenceConstants.TRAIL_KIND_FIELD_CHANGE + "' "
            + "and jsonb_typeof(b.payload -> 'changes') = 'array' "
            + "and c ->> 'field' = '" + ProjectCustomerLockEvidenceConstants.TRAIL_FIELD_PROJECT + "' "
            + "and coalesce(c ->> 'before', '') != ''"
            + AND_IDS + END)
    List<Long> projectIdsWithTrailProjectBefore(@Param("docType") String docType,
            @Param(PARAM_IDS) List<Long> projectIds);

    @Select("<script>select distinct h.project_id from pricing_history h "
            + "where h.deleted = false and h.side = '" + PricingHistoryConstants.SIDE_EXECUTION + "' "
            + "and h.project_id in " + IDS + " "
            + "and (coalesce(nullif(h.snapshot ->> '" + ProjectConstants.DONE_MANUAL + "', '')::numeric, 0) > 0 "
            + "or coalesce(nullif(h.snapshot ->> '" + ProjectConstants.BASE_DONE + "', '')::numeric, 0) > 0)"
            + END)
    List<Long> projectIdsWithManualDoneHistory(@Param(PARAM_IDS) List<Long> projectIds);

    /** 供应商结算曾正式提交: 当前/存量申请与流转步骤, 或已删申请遗留的项目留痕/统一留痕/计价台账 */
    @Select("<script>select distinct p.id from prj_project p where p.id in "
            + IDS + " and (exists ("
            + "select 1 from settle_apply a where a.project_id = p.id and (a.status != "
            + ProjectCustomerLockEvidenceConstants.SETTLE_APPLY_STATUS_DRAFT + " or exists (select 1 from settle_apply_step s "
            + "where s.apply_id = a.id and s.action between " + ProjectCustomerLockEvidenceConstants.SETTLE_STEP_ACTION_FIRST
            + " and " + ProjectCustomerLockEvidenceConstants.SETTLE_STEP_ACTION_LAST + "))) "
            + "or exists (select 1 from prj_change_log c where c.project_id = p.id and c.action = '"
            + ProjectCustomerLockEvidenceConstants.PROJECT_LOG_SETTLE_SUBMIT + "') "
            + "or exists (select 1 from biz_trail_record t "
            + "where (t.project_code = p.code or t.project_codes @> jsonb_build_array(p.code)) "
            + "and t.doc_type = '" + ProjectCustomerLockEvidenceConstants.TRAIL_DOC_SETTLE_APPLY + "' "
            + "and t.kind = '" + ProjectCustomerLockEvidenceConstants.TRAIL_KIND_STATUS_CHANGE + "' "
            + "and t.action = '" + ProjectCustomerLockEvidenceConstants.TRAIL_ACTION_SUBMIT + "') "
            + "or exists (select 1 from pricing_history h where h.project_id = p.id "
            + "and h.side = '" + PricingHistoryConstants.SIDE_EXECUTION + "' "
            + "and h.entry_kind = '" + PricingHistoryConstants.KIND_EXECUTION_SETTLEMENT + "' "
            + "and h.snapshot ->> 'event' in ('" + PricingHistoryConstants.EVENT_SUBMIT + QUOTE_COMMA
            + PricingHistoryConstants.EVENT_DRAFT_SUBMIT + QUOTE_COMMA + PricingHistoryConstants.EVENT_RESUBMIT
            + "')))" + END)
    List<Long> projectIdsWithSupplierSettleSubmitted(@Param(PARAM_IDS) List<Long> projectIds);

    /** 曾录入客户结算: 当前/软删客户结算头 (含无明细总额), 或历史计价台账/统一留痕 */
    @Select("<script>select distinct p.id from prj_project p where p.id in "
            + IDS + " and (exists ("
            + "select 1 from settle_customer c where c.project_id = p.id) "
            + "or exists (select 1 from pricing_history h where h.project_id = p.id "
            + "and h.side = '" + PricingHistoryConstants.SIDE_CUSTOMER + "' "
            + "and h.entry_kind in ('" + PricingHistoryConstants.KIND_CUSTOMER_SETTLEMENT + QUOTE_COMMA
            + PricingHistoryConstants.KIND_CUSTOMER_GROSS + "')) "
            + "or exists (select 1 from biz_trail_record t "
            + "where (t.project_code = p.code or t.project_codes @> jsonb_build_array(p.code)) "
            + "and t.doc_type = '" + ProjectCustomerLockEvidenceConstants.TRAIL_DOC_CUSTOMER_SETTLEMENT + "' "
            + "and t.action in ('" + ProjectCustomerLockEvidenceConstants.TRAIL_ACTION_CREATE + QUOTE_COMMA
            + ProjectCustomerLockEvidenceConstants.TRAIL_ACTION_CORRECT + "')))" + END)
    List<Long> projectIdsWithCustomerSettle(@Param(PARAM_IDS) List<Long> projectIds);
}
