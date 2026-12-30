package com.jc.oa.demand.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * sys_dict_data 跨域只读投影 (需求分类 demandCat 值域闸判据; 照 PrjDictRefMapper
 * 消费域单表投影冻结先例 —— demand 域不引 system 域 mapper/entity, 禁写)。
 *
 * <p>读口径与 {@code DictService.snapshot} 的 enabledRows 一致: status=0 + deleted=false
 * (@TableLogic 逻辑删同样按列过滤)。分类筛选与后续写侧提交校验共用本投影。</p>
 */
@Mapper
public interface DemandDictRefMapper {

    /** 字典值集 (启用行, 顺序按 dict_sort/id) */
    @Select("""
        select dict_value from sys_dict_data
        where dict_type = #{dictType} and status = 0 and deleted = false
        order by dict_sort, id
        """)
    List<String> values(String dictType);
}