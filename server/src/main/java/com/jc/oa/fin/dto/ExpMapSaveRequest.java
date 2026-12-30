package com.jc.oa.fin.dto;

/**
 * POST /api/exp/map-save 请求体 (新增/编辑合一, id 空 = 新增) —— 前端「新增映射 / 编辑」弹窗。
 *
 * <p>键名对齐本仓前端 {@code src/data/exptree.ts} 的 ExpMapRow (note 左匹配前缀 + node = 末级
 * 分类 E 编码)。行上的 at/by 两键属前端展示位, 库里是 audit 列, 本 DTO 不收。
 * 校验在 service (五句人话与前端 checkExpMap 逐字同)。</p>
 *
 * @param id 前端行编号 M1 形态 (尾段数字即 exp_note_map.id); 空 = 新增
 * @param note 流水备注前缀 → exp_note_map.note (uk_exp_note 全表唯一)
 * @param node 映射到的节点 E 编码 → 反查 exp_node.id
 */
public record ExpMapSaveRequest(String id, String note, String node) {
}
