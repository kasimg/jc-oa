package com.jc.oa.fin.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.fin.FinConstants;
import com.jc.oa.fin.dto.FinCashExpenseRowView;
import com.jc.oa.fin.entity.BankFlowEntity;
import com.jc.oa.fin.mapper.BankFlowMapper;
import com.jc.oa.fin.mapper.FinExpenseRefMapper;
import com.jc.oa.fin.mapper.FinRefMapper;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.jc.oa.common.base.OaTexts.text;
import static com.jc.oa.fin.mapping.FinMapping.dirText;
import static com.jc.oa.fin.mapping.FinMapping.parseList;
import static com.jc.oa.fin.mapping.FinMapping.outNum;

/**
 * finCashExpense 读服务 (看板后台化 2026-11-07, D3②b 消费承接) —— 实付支出两腿行 +
 * 费用实际收付行 (单据挂载, 只补流水未核销部分) + 按单已核销合计行的唯一生产者。
 * 自 {@link FinQueryService} 拆出 (checkstyle 300 行上限倒逼拆类, SettleTestSupport 同款纪律):
 * 原始 bankFlows 键已收五档名单 (GenPermissionPolicy READ_ROLES), 本键 readRoles=["*"] 照常可达,
 * mine 行裁在链上做 —— 看板现金流两腿与单据挂载去重的消费承接面。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class FinCashExpenseQuery {

    private static final BigDecimal EPS = new BigDecimal("0.005");

    private final BankFlowMapper flowMapper;
    private final FinRefMapper refMapper;
    private final FinExpenseRefMapper expenseRefMapper;
    private final FinQueryService finQuery;

    /**
     * 实付支出两腿行 + 费用实际收付行 + 按单已核销合计行 (web paidExpenseRows 的腿与 docMatchedAmt 后台版)。
     * 流水核销优先: 费用实付行只补流水未核销部分; 关联的已付款报销金额也从费用实付行扣除,
     * 避免同一笔费用在现金中重复计实付。待归属/公共费用实付行 proj 为空, 项目费用按项目归属。
     */
    public List<FinCashExpenseRowView> cashExpenseRows() {
        Map<Long, String> codes = finQuery.nodeCodes();
        Map<Long, FinRefMapper.LiveMatch> matches = liveMatches();
        Map<Long, String> prjCodes = prjCodes();
        Map<String, BigDecimal> docTotals = new LinkedHashMap<>();
        List<FinCashExpenseRowView> out = new ArrayList<>();
        collectFlowRows(codes, matches, prjCodes, docTotals, out);
        appendExpensePayRows(prjCodes, docTotals, out);
        appendDocTotals(docTotals, out);
        return out;
    }

    // ---------- 内部件 ----------

    /** 流水两腿 (① 流水核销 ③ 无单据补认) + 按单核销合计累加 */
    private void collectFlowRows(Map<Long, String> codes, Map<Long, FinRefMapper.LiveMatch> matches,
            Map<Long, String> prjCodes, Map<String, BigDecimal> docTotals,
            List<FinCashExpenseRowView> out) {
        for (BankFlowEntity f : flowMapper.selectList(Wrappers.<BankFlowEntity>lambdaQuery()
                .orderByDesc(BankFlowEntity::getTradeDate).orderByDesc(BankFlowEntity::getId))) {
            boolean excluded = f.getExcluded() != null && f.getExcluded() != 0;
            FinRefMapper.LiveMatch match = excluded ? null : matches.get(f.getId());
            if (match == null) {
                continue;
            }
            String doc = text(match.docCode());
            if (!doc.isEmpty()) {
                docTotals.merge(doc, f.getAmount() == null ? BigDecimal.ZERO : f.getAmount(),
                        BigDecimal::add);
            }
            if (!FinConstants.DIR_OUT.equals(dirText(f.getDirection()))) {
                continue;
            }
            String date = f.getTradeDate() == null ? EMPTY : f.getTradeDate().toString();
            String proj = projCodeOf(match, prjCodes);
            if (doc.isEmpty()) {
                // ③ 无单据补认: 工资类已由代付记录计入, 再计即重复 (isSalaryFlow 同判据)
                if (!isSalaryFlow(f, codes)) {
                    out.add(new FinCashExpenseRowView(date, outNum(f.getAmount()), proj,
                            FinConstants.CASH_SRC_UNDOC, null));
                }
                continue;
            }
            out.add(new FinCashExpenseRowView(date, outNum(f.getAmount()), proj,
                    FinConstants.CASH_SRC_WRITE_OFF, null));
        }
    }

    /** 费用实际收付行: 流水核销优先, 单据只补未核销部分; 待归属/公共 proj 为空 */
    // shortcut: 每条费用只记一笔 paid_on/paid_amount 实付, 暂不支持同一费用多笔分批实付; 分批付款时改费用实付明细表
    private void appendExpensePayRows(Map<Long, String> prjCodes, Map<String, BigDecimal> docTotals,
            List<FinCashExpenseRowView> out) {
        List<FinExpenseRefMapper.ExpensePayRef> paid = expenseRefMapper.paidExpenses();
        if (paid.isEmpty()) {
            return;
        }
        Map<String, BigDecimal> paidReims = new LinkedHashMap<>();
        for (FinExpenseRefMapper.PaidReimRef r : expenseRefMapper.paidReims()) {
            paidReims.put(text(r.code()), r.amount() == null ? BigDecimal.ZERO : r.amount());
        }
        Map<String, Set<String>> reimsByExpense = linkedPaidReims(paidReims, docTotals);
        for (FinExpenseRefMapper.ExpensePayRef e : paid) {
            BigDecimal matched = docTotals.getOrDefault(text(e.code()), BigDecimal.ZERO);
            BigDecimal left = e.paidAmount() == null ? BigDecimal.ZERO : e.paidAmount().subtract(matched);
            String proj = "project".equals(e.kind()) && e.projectId() != null
                    ? prjCodes.getOrDefault(e.projectId(), EMPTY) : EMPTY;
            for (String reimCode : reimsByExpense.getOrDefault(text(e.code()), Set.of())) {
                left = left.subtract(paidReims.getOrDefault(reimCode, BigDecimal.ZERO));
            }
            if (left.compareTo(EPS) <= 0) {
                continue;
            }
            out.add(new FinCashExpenseRowView(e.paidOn() == null ? EMPTY : e.paidOn().toString(),
                    outNum(left), proj, FinConstants.CASH_SRC_DOC_MOUNT, null));
        }
    }

    /**
     * 费用↔已付款报销单关联: 报销实付腿在前端按报销单号抵扣流水核销合计,
     * 这里把核销到费用单号的流水额并入对应报销单号, 保证同一笔实付只计一次。
     */
    private Map<String, Set<String>> linkedPaidReims(Map<String, BigDecimal> paidReims,
            Map<String, BigDecimal> docTotals) {
        Map<String, Set<String>> out = new LinkedHashMap<>();
        for (FinExpenseRefMapper.ExpenseReimLink link : expenseRefMapper.expenseReimLinks()) {
            String reim = text(link.reimCode());
            if (!paidReims.containsKey(reim)) {
                continue;
            }
            String expenseCode = text(link.expenseCode());
            out.computeIfAbsent(expenseCode, k -> new LinkedHashSet<>()).add(reim);
            BigDecimal matched = docTotals.getOrDefault(expenseCode, BigDecimal.ZERO);
            if (matched.signum() > 0) {
                docTotals.merge(reim, matched, BigDecimal::add);
            }
        }
        return out;
    }

    /** 按单已核销合计行 (web 折 map 喂单据挂载腿去重) */
    private void appendDocTotals(Map<String, BigDecimal> docTotals, List<FinCashExpenseRowView> out) {
        docTotals.forEach((doc, total) -> out.add(new FinCashExpenseRowView(EMPTY, outNum(total),
                EMPTY, FinConstants.CASH_SRC_DOC_TOTAL, doc)));
    }

    /** 核销关系 flow_id → 行 (一笔流水最多一条 live 关系, uk 兜底; 与 bankFlows 同源) */
    private Map<Long, FinRefMapper.LiveMatch> liveMatches() {
        return refMapper.liveMatches().stream().collect(Collectors.toMap(
                FinRefMapper.LiveMatch::flowId, m -> m, (a, b) -> a));
    }

    /** prj_project id→code 索引 (与 bankFlows 行 proj 同源) */
    private Map<Long, String> prjCodes() {
        return refMapper.prjCodes().stream().collect(Collectors.toMap(
                FinRefMapper.PrjCodeRef::pid, m -> text(m.code()), (a, b) -> a));
    }

    /** 核销 alloc 首项 projectId → 项目 code (空挂/悬空回空串) */
    private String projCodeOf(FinRefMapper.LiveMatch match, Map<Long, String> prjCodes) {
        List<Object> alloc = parseList(match.alloc());
        if (alloc.isEmpty() || !(alloc.get(0) instanceof Map<?, ?>)) {
            return EMPTY;
        }
        Object pid = ((Map<?, ?>) alloc.get(0)).get(FinConstants.PROJECT_ID);
        return pid instanceof Number number ? prjCodes.getOrDefault(number.longValue(), EMPTY) : EMPTY;
    }

    /** 工资类流水 (web biz/bank isSalaryFlow 同判据): summary 词面 或 挂点 E1-1 */
    private boolean isSalaryFlow(BankFlowEntity f, Map<Long, String> codes) {
        String summary = text(f.getSummary());
        return summary.contains(FinConstants.SALARY_SUMMARY_WORD)
                || summary.contains(FinConstants.SALARY_SUMMARY_WORD2)
                || (f.getNodeId() != null
                        && FinConstants.SALARY_NODE.equals(codes.getOrDefault(f.getNodeId(), EMPTY)));
    }
}
