package com.jc.oa.ai.dto;

/** AI 项目检索请求: keyword 模糊命中项目名/编号, code 精确命中项目编号, onlyMyBiz 仅我担任商务负责人。 */
public record AiProjectResolveRequest(String keyword, String code, Boolean onlyMyBiz) {
}
