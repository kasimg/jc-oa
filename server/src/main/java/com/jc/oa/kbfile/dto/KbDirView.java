package com.jc.oa.kbfile.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.kbfile.KbFileConstants;
import java.util.List;

/**
 * GET /api/kbfiletree 目录行 View (任务计划 2026-12-16 S1; 2026-12-17 根目录密码追加):
 * 全量目录展平 (id asc), parentId 建树 (NULL = 根), files = 该目录直属文件行集 (无文件目录出空数组;
 * 锁定根目录子树对未解锁者服务端截断为空数组)。
 * createdBy/createdByName = 目录创建人 (展示供索取密码, 所有登录用户可见);
 * hasPassword = 所属根目录已设密码 (根自身/子目录同值); locked = 当前查看者对该目录被锁
 * (有密码 && 非 admin && 非根创建人 && 会话未解锁 — 判定单源 KbDirLockService)。
 * 写端点回读共用本行形状 —— 写后返整树与读键 rows 逐字一致 (照 ExpTree 先例, 前端整键覆写)。
 *
 * <p>本域无敏感字段, fieldAcl[kbfiletree] 零登记 —— @JsonFilter/@PolicyKey 仍双挂:
 * 「@PolicyKey × dto 包必带 filter」钉 + 读键归属声明 (ArchUnit), filter 回调恒放行。
 * id/parentId/createdBy 直用 Long (全局 JacksonConfig 序列化为字符串, 配方①形状纪律); 名归一 ""。</p>
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {KbFileConstants.KEY_KBFILETREE})
public record KbDirView(
        Long id,
        Long parentId,
        String name,
        Long createdBy,
        String createdByName,
        boolean hasPassword,
        boolean locked,
        List<KbDirFileView> files) {
}