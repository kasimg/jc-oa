package com.jc.oa.ai.dto;

import java.util.List;

/**
 * 员工批量解析汇总壳: 四项计数 + 逐项结果 (顺序与输入一致)。
 */
public record AiEmployeeResolveView(int total, int matched, int ambiguous, int notFound,
        List<AiEmployeeResolveItemView> items) {

    /** 全部唯一匹配: 外层出 SUCCESS, 否则 NEEDS_INPUT + AI-0009 */
    public boolean allMatched() {
        return ambiguous == 0 && notFound == 0;
    }
}
