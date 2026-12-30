package com.jc.oa.hros.personnel.dto;

import java.util.List;

/** 批量动作结果 (部分成功口径: 逐条错误一句)。 */
public record FlowBatchResultView(
        int successCount,
        int errorCount,
        List<String> errorList,
        String tips) {
}
