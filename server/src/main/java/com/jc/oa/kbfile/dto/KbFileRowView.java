package com.jc.oa.kbfile.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.kbfile.KbFileConstants;
import java.util.List;

/**
 * GET /api/kbfiles 行 View (任务计划 2026-10-19 刀③): 扁平列表行 (无文件夹树), 上传时间
 * 新在前由查询侧 order by id desc 保证 (identity 主键单调 = createdAt 同序)。
 *
 * <p>本域无敏感字段, fieldAcl[kbfiles] 零登记 —— @JsonFilter/@PolicyKey 仍双挂:
 * 「@PolicyKey × dto 包必带 filter」钉 + 读键归属声明 (ArchUnit), filter 回调恒放行。
 * id/createdBy 直用 Long (全局 JacksonConfig 序列化为字符串, 配方①形状纪律: 不为
 * 「前端要字符串」提前转 String); 可空文本归一 "" (全局口径, OaTexts.text)。</p>
 *
 * <p>assign/canDownload (任务计划 2026-12-15 下载分配): 列表只出可见行 (QueryService 后端裁行),
 * canDownload 恒 true 保留展示字段; 权威闸在 FileController → KbFileAssignGate, 前端禁自算。
 * createdByName/createdByDeptId/createdByDeptName (2026-12-22 规章制度权限改造): 上传人显示名与
 * 当前所属部门 (服务端按 created_by 反查, 无部门 deptId=null、deptName="")。</p>
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {KbFileConstants.KEY_KBFILES})
public record KbFileRowView(
        Long id,
        String title,
        String cat,
        String note,
        List<KbFileItemView> files,
        KbFileAssignView assign,
        boolean canDownload,
        Long createdBy,
        String createdByName,
        Long createdByDeptId,
        String createdByDeptName,
        String createdAt,
        String updatedAt) {
}
