package com.jc.oa.hros.personnel.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * 候选登录账号列表视图 (2026-11-01 缺陷 F8; 只出未关联的内部启用账号)。
 */
public record AccountCandidatesView(List<AccountOptionView> rows) {

    /** 候选账号行 (id + 登录名 + 显示名) */
    public record AccountOptionView(long id, String username, String nickname) {
    }

    @JsonCreator
    public AccountCandidatesView(
            @JsonProperty("rows") List<AccountOptionView> rows) {
        this.rows = rows;
    }
}
