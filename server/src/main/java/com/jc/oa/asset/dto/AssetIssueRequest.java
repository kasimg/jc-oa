package com.jc.oa.asset.dto;

/**
 * POST /api/asset/issue 请求体 —— 闲置资产手动分配 (2026-10-22 手工流转「分配」方向正规化复活)。
 *
 * <p>守卫 = 状态「闲置」(AST-0031, 与申请单领用钩子同判据) 且不在借 (AST-0032, loanOf 现算);
 * 同事务落 kind=1 领用流转一行, dueOn 恒空 = 长期配发 (落了日期会被 loanOf 现算成租借在外)。
 * 权限闸 {@code asset.issue} (树点 act:asset.issue, V80; 授权先只 admin)。</p>
 *
 * @param assetCode 资产编号 (定位 live 行, 定位不到折 AST-0006)
 * @param who 使用人 (手填文本, 不匹配 sys_user, 与导入「当前持有人」同轨; 必填超宽拦应用层)
 * @param issueOn 领用日期 (业务日期, 落 asset_log.created_at 当日零点; 空=今天)
 * @param note 备注 (选填, 落 asset_log.note)
 */
public record AssetIssueRequest(String assetCode, String who, String issueOn, String note) {
}
