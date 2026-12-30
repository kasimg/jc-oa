package com.jc.oa.settle.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.settle.mapper.SettleExpenseRefMapper;
import com.jc.oa.settle.mapper.SettleExpenseRefMapper.ProjectExpenseRef;
import com.jc.oa.settle.mapper.SettleProjectRefMapper.PrjCodeRef;
import com.jc.oa.settle.mapper.SettleReimRefMapper;
import com.jc.oa.settle.mapper.SettleReimRefMapper.OtherPayableRef;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 其他应付读模型 (ticket 02 + ticket 05): 已终审项目报销 (state 2/3) 按费用归属月计入,
 * 审批中/驳回不计; 财务已确认的项目专项费用按费用归属月计入, 待归属/公共费用不计.
 * 同一笔报销被有效费用记录关联后只按费用行计一次, 不再叠加报销金额。
 * 台账、项目/商务结算聚合与项目月报共用本件, 避免三处口径漂移。
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
class SettleOtherPayableQuery {

    private final SettleReimRefMapper reimRefMapper;
    private final SettleExpenseRefMapper expenseRefMapper;

    /** 项目 id × 归属月 累加键 */
    record ProjectMonth(Long projectId, String month) {
    }

    /** 项目 code × 归属月 累加键 */
    record CodeMonth(String proj, String month) {
    }

    /** 项目 id × 归属月 → 其他应付合计 (已终审报销 + 已确认项目专项费用, 关联报销只计一次) */
    Map<ProjectMonth, BigDecimal> totalsByProjectMonth() {
        Map<ProjectMonth, BigDecimal> out = new LinkedHashMap<>();
        Set<String> linkedReims = new HashSet<>(expenseRefMapper.linkedReimCodes());
        for (OtherPayableRef row : reimRefMapper.approvedProjectReims()) {
            String month = OaTexts.text(row.attributionMonth());
            if (OaTexts.hasText(month) && !linkedReims.contains(OaTexts.text(row.code()))) {
                out.merge(new ProjectMonth(row.projectId(), month), OaTexts.nvl(row.amount()),
                        BigDecimal::add);
            }
        }
        for (ProjectExpenseRef row : expenseRefMapper.projectExpenses()) {
            String month = OaTexts.text(row.attributionMonth());
            BigDecimal amount = OaTexts.nvl(row.amount());
            if (OaTexts.hasText(month) && amount.signum() != 0) {
                out.merge(new ProjectMonth(row.projectId(), month), amount, BigDecimal::add);
            }
        }
        return out;
    }

    /** 单项目单月其他应付 (项目汇总/商务聚合用) */
    BigDecimal total(Long projectId, String month) {
        return OaTexts.nvl(totalsByProjectMonth().get(new ProjectMonth(projectId, month)));
    }

    /** 可见范围内的项目 code × 归属月 其他应付 (月报用; 一次装载) */
    Map<CodeMonth, BigDecimal> totalsByCodeMonth(boolean all, Set<String> visible,
            List<PrjCodeRef> codes) {
        Map<Long, String> codeById = new LinkedHashMap<>();
        for (PrjCodeRef row : codes) {
            if (row.pid() != null && OaTexts.hasText(row.pcode())) {
                codeById.put(row.pid(), row.pcode());
            }
        }
        Map<CodeMonth, BigDecimal> out = new LinkedHashMap<>();
        for (Map.Entry<ProjectMonth, BigDecimal> e : totalsByProjectMonth().entrySet()) {
            String code = codeById.get(e.getKey().projectId());
            if (code == null || (!all && !visible.contains(code))) {
                continue;
            }
            out.merge(new CodeMonth(code, e.getKey().month()), e.getValue(), BigDecimal::add);
        }
        return out;
    }
}
