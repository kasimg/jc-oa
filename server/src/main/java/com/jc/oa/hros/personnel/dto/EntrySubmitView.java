package com.jc.oa.hros.personnel.dto;

import java.time.LocalDateTime;

/** 门户提交成功回面。 */
public record EntrySubmitView(LocalDateTime submittedAt, String employeeName) {
}
