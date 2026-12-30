package com.jc.oa.fin.dto;

/**
 * POST /api/exp/hook-save 请求体 —— 前端「调整挂点」弹窗整表单提交 (两枚挂点一次写)。
 *
 * <p>操作人取会话 nickname, 前端传的 who 不收 (V18 operator_name NOT NULL 属留痕事实, 不能让前端说了算);
 * 未变化的挂点不落留痕行 —— 空留痕会被后人当成真口径变更去追。</p>
 *
 * <p>两枚编码的「不存在 / 已停用 / 空值」三句人话由 {@code ExpConfigWriteService} 逐枚拼
 * (前端 checkHooks 的文案带挂点名, 挂在 DTO 上只能说中一枚)。</p>
 *
 * @param settle 结算挂点 E 编码
 * @param salary 工资挂点 E 编码
 */
public record ExpHookSaveRequest(String settle, String salary) {
}
