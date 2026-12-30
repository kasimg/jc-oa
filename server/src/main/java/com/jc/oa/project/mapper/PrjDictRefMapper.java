package com.jc.oa.project.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * sys_dict_data 跨域只读投影 (PRJ-0030 计价行 type/unit 值域闸判据; 照 SettleProjectMapper
 * 消费域单表投影冻结先例 —— project 域不引 system 域 mapper/entity, 禁写)。
 * 特许直查口: 认 dict_value (keyed 双写是计价闸的活依赖), 前端 facade 管不到,
 * 新增同类直查 = 破封装评审拦 (职责表 docs/归档/任务计划-字典管理-2026-10-19.md 附录)。
 */
@Mapper
public interface PrjDictRefMapper {

    /**
     * 字典值集 (启用行; where 口径对齐 DictService.snapshot 的 enabledRows: status=0,
     * deleted=false 走 @TableLogic 逻辑删自动拼) —— 前端 select options 与 DICT snapshot 同源。
     */
    @Select("""
        select dict_value from sys_dict_data
        where dict_type = #{dictType} and status = 0 and deleted = false
        """)
    List<String> values(String dictType);
}
