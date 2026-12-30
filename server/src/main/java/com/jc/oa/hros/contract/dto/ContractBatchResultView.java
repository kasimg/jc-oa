package com.jc.oa.hros.contract.dto;

import java.util.List;

/** 合同批量动作结果 (部分成功口径: 逐条错误一句)。 */
public record ContractBatchResultView(
        int successCount,
        int errorCount,
        List<String> errorList,
        String tips) {
}
