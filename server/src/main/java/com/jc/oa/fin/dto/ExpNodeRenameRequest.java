package com.jc.oa.fin.dto;

/**
 * POST /api/exp/tree-rename 请求体 —— 前端「改名」; E 编码是前端消费键, 不参与改名。
 *
 * @param id 节点 E 编码 (exp_node.code)
 * @param name 新末级短名
 */
public record ExpNodeRenameRequest(String id, String name) {
}
