package com.jc.oa.hros.personnel.dto;

import java.time.LocalDateTime;

/** HR 端「登记链接」生成结果 (token 即链接凭证; path 由前端拼门户基址)。 */
public record EntryLinkView(
        String employeeId,
        String token,
        String path,
        LocalDateTime expiresAt,
        LocalDateTime submittedAt) {
}
