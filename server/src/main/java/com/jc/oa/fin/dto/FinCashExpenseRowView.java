package com.jc.oa.fin.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.jc.oa.common.permission.RowProjView;

/**
 * finCashExpense 读端点行 View (看板后台化 2026-11-07, D3②b 的消费承接): 实付支出两腿行
 * (src=流水核销/无单据补认, 与 web PaidExpRow.src 前两腿逐字) + 按单已核销合计行
 * (src=核销合计, doc=核销指向的单号; web 折成 docMatchedAmt map 喂单据挂载两腿去重)。
 * amount 走 outNum JSON number (整数 Integer/小数 Double), 与 bankFlows 行同律。
 * 算法与原前端 paidExpenseRows ①③ 腿逐项等价 (见 {@link com.jc.oa.fin.service.FinQueryService})。
 *
 * <p>行带 proj (核销 alloc 首项的项目 code, 无挂点/悬空回空串) 走 {@link RowProjView} 自报,
 * scope=mine 经 ③④ 既有行裁链连带 —— mine 档非项目行 (proj='') 天然不命中即不发 (拍板口径),
 * scope=all 档原样全发。无 @Masked 字段零 fieldAcl 格, 壳 hiddenColumns 恒空。</p>
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FinCashExpenseRowView(String date, Object amount, String proj, String src,
        String doc) implements RowProjView {

    /** ③④ mine 行裁 proj 读值 (RowProjView: 行直出记录形, 谓词不再吃 Map) */
    @Override
    public Object rowProj() {
        return proj;
    }
}
