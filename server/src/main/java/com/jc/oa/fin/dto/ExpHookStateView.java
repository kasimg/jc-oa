package com.jc.oa.fin.dto;

import java.util.List;

/** costHook 复合键出参 (两枚挂点恒出键, 缺行出空串; logs 倒序留痕)。 */
public record ExpHookStateView(String settle, String salary, List<ExpHookLogView> logs) {
}
