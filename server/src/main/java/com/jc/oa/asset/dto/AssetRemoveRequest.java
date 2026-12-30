package com.jc.oa.asset.dto;

/**
 * POST /api/asset/remove 请求体 —— 前端 removeAsset(id)。
 *
 * @param id 资产编号 (一物一码定位 live 行)
 */
public record AssetRemoveRequest(String id) {
}
