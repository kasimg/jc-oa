package com.jc.oa.system.config.dto;

import java.util.List;

/**
 * 字典行 (系统配置页「字典管理」表格一行): code=抓包 DICT 键名, name=dict_name, values=枚举值。
 * 值形状由 {@code DictService.serialize} 决定 (纯展示值 → 字符串数组; 带内部码 → {t,v} 对象数组),
 * 故此处 values 限定为「抽屉可编辑的展示值列表」, 仅用于写端点回灌。
 * rows = 覆写后全行回行 (keyed 先行刀 S2, {@link DictRowView}): 前端本地合并要真 id;
 * values 暂留 —— 现前端 saveDictValues 吃 {code,name,values} 合并, 待 W1 切到 rows 后再议退役。
 */
public record DictView(String code, String name, List<String> values, List<DictRowView> rows) {
}
