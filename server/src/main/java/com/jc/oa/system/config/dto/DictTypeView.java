package com.jc.oa.system.config.dto;

/**
 * 字典类型一行 (bootstrap 顶层键 dictTypes, CT1): 前端 DICT_ROWS 常量只持有 seed 18 本,
 * 新建类型的行 (含中文名) 由本键下发补齐, 硬刷新后不丢行。
 */
public record DictTypeView(String code, String name) {
}
