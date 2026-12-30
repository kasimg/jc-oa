package com.jc.oa.ai.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * 项目业务选项只读投影 (单表无聚合, 钦定 *RefMapper 形态免登记): 客户环节 live 行 + 字典启用行。
 * 写死过滤 —— 已删环节/停用字典不进候选。禁写。
 */
@Mapper
public interface AiProjectOptionsRefMapper {

    /** 客户环节投影行 (stages 出 JSON 文本, 由 Mapping 解析) */
    record CustomerStageRow(Long id, String name, String stages, Integer sortNo) {
    }

    /** 字典选项投影行 (value/label = dict_value/dict_label) */
    record DictOptionRow(String value, String label) {
    }

    /** 客户环节 live 行, (sort_no, id) 升序; 禁写 */
    @Select("""
        select id, name, coalesce(stages::text, '[]') as stages, sort_no
          from prj_customer_stage where deleted = false order by sort_no asc, id asc
        """)
    List<CustomerStageRow> customerStages();

    /** 指定字典类型的启用行, (dict_sort, id) 升序; 禁写 */
    @Select("""
        select dict_value as value, dict_label as label from sys_dict_data
         where dict_type = #{dictType} and status = 0 and deleted = false
         order by dict_sort asc, id asc
        """)
    List<DictOptionRow> dictOptions(String dictType);
}
