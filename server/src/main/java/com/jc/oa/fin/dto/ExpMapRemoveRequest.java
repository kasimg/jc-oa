package com.jc.oa.fin.dto;

/**
 * POST /api/exp/map-remove 请求体 —— 前端「删除」映射行 (删了该前缀的流水在补认时不再有建议分类)。
 *
 * @param id 前端行编号 M1 形态
 */
public record ExpMapRemoveRequest(String id) {
}
