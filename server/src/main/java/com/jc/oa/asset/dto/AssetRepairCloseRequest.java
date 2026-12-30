package com.jc.oa.asset.dto;

/**
 * POST /api/asset/repairClose 请求体 —— 受限登记修复 (2026-10-20 手工流转收口, /api/asset/flow
 * 退役后维修闭环唯一手工入口)。
 *
 * <p>守卫 = 当前状态「维修中」才可修 (AST-0026); 同事务落 kind=5 修复流转一行 +
 * asset_repair 在修行置已完成 (done_on=登记日)。权限闸 {@code asset.repairClose}
 * (树点 act:asset.repairClose, V71; 授权先只 admin)。</p>
 *
 * @param assetCode 资产编号 (定位 live 行, 定位不到折 AST-0006)
 * @param note 备注 (选填, 落 asset_log.note)
 */
public record AssetRepairCloseRequest(String assetCode, String note) {
}
