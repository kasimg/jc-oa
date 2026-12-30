package com.jc.oa.system.config.dto;

/**
 * 字典行回行 (keyed 先行刀 S2): 覆写保存后回读该字典全部行, 前端本地合并要真行 id
 * (id 经 Jackson 全局 Long→String 出 JSON 串); value 同带回显 (keyed 老行两位码保留态,
 * 前端合并进 DICT_ROWS 可直接拼 {t,v,id,c} 免二次推导); code 空出空串 (照 DICT 读侧 c 口径, 键序稳定)。
 */
public record DictRowView(Long id, String label, String value, String code) {
}
