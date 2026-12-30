package com.jc.oa.hros.personnel.dto;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** HR 端读到的登记表提交结果 (state = submitted / none)。 */
public record EntrySubmissionView(
        String state,
        LocalDateTime submittedAt,
        Map<String, String> fields,
        Map<String, List<Map<String, String>>> blockRows) {
}
