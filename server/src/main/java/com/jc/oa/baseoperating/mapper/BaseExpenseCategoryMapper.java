package com.jc.oa.baseoperating.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.entity.BaseExpenseCategoryEntity;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 基地支出分类字典 Mapper（单表查走 wrapper/简单 @Select，不返回 Map）。
 */
@Mapper
public interface BaseExpenseCategoryMapper extends BaseMapper<BaseExpenseCategoryEntity> {

    @Select("""
        select id, name, sort_num as sortNum, enabled, preset
          from base_expense_category
         where deleted = false
         order by sort_num asc, id asc
        """)
    List<CategoryRow> listAllRows();

    @Select("""
        select exists(
            select 1 from base_operating_expense
             where deleted = false and category_id = #{categoryId}
        )
        """)
    boolean isReferencedByExpense(@Param(BaseOperatingConstants.PARAM_CATEGORY_ID) long categoryId);

    @Select("""
        select exists(
            select 1 from base_operating_adjustment
             where category_id = #{categoryId}
        )
        """)
    boolean isReferencedByAdjustment(@Param(BaseOperatingConstants.PARAM_CATEGORY_ID) long categoryId);

    /** 分类投影行 */
    record CategoryRow(Long id, String name, Integer sortNum, Boolean enabled, Boolean preset) {
    }
}
