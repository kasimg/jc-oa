package com.jc.oa.fin.dto;

/**
 * POST /api/exp/tree-add 请求体 —— 前端「新增一级分类 / 加子项」。
 *
 * <p>不设 Bean Validation: 必填与查重全在 service —— 框架层回的是 COMMON-0001 +「字段名 + 文案」,
 * 而这一页要的是与前端 mock 轨逐字同句的人话 (名称不能为空 / 同一层下已有同名节点)。</p>
 *
 * @param pid 上级 E 编码; 空串 = 一级节点 (V18 parent_id NULL)
 * @param name 末级短名, 同层不可重名 (库侧 uk_exp_node_sibling)
 */
public record ExpNodeAddRequest(String pid, String name) {
}
