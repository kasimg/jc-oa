package com.jc.oa.fin.dto;

/**
 * POST /api/exp/tree-remove 请求体 —— 物理删除空叶 (V18 exp_node 无 deleted 列, 与前端「只有空叶子
 * 才能删」同语义); 引用闸口在服务端重算一遍, 不信前端。
 *
 * @param id 节点 E 编码
 */
public record ExpNodeRemoveRequest(String id) {
}
