package com.jc.oa.fin.dto;

import java.util.List;

/**
 * GET /api/acct/subjects 响应形状 (队列) —— 逐键照前端 {@code src/data/acct.ts} 的
 * AcctSubjectSeed / AcctExpMapSeed 与 SRC 抓包形状 ({@code api.get('acct/subjects')} 回
 * {@code {subjects, expMaps}}); 键序 = record 组件序。
 *
 * <p>两个刻意的形状选择:
 * ① leaf 是<b>服务端按编码树推导</b>的值 (照 SRC AcctPolicy.deriveLeaf, 种子声明值不可信);
 * ② aux 恒出数组 (无辅助核算出空数组)、credit/note 汇总节点出 null —— 前端换水 normalize
 * 两处都按缺省键宽容处理。</p>
 */
public final class AcctReadView {

    private AcctReadView() {
    }

    /** 科目行 (渲染侧 leaf 仍由前端 acctSubjectRows 二次推导, 两端同判据互为校验) */
    public record SubjectLine(String code, String name, String cat, String dir, boolean leaf,
            List<String> aux, String note) {
    }

    /** 细目映射行 (warn 不出: 前端展示字段, 前端种子快照按 node 合并, 见 AcctMapEntity 头注) */
    public record ExpMapLine(String node, String debit, String credit, String note) {
    }

    /** 响应体 (SRC 端点同名两键; events 分录模板无消费方, 照 裁决不搬) */
    public record SubjectsResponse(List<SubjectLine> subjects, List<ExpMapLine> expMaps) {
    }
}
