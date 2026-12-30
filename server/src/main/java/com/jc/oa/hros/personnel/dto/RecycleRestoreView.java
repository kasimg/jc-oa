package com.jc.oa.hros.personnel.dto;

import java.util.List;

/** 回收站还原结果 (原站 error_count/error_list/error_msg/success_count/tips 口径)。 */
public record RecycleRestoreView(
        int successCount,
        int errorCount,
        List<String> errorList,
        String errorMsg,
        String tips) {
}
