package com.jc.oa.sample.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** fixture 反例: *RefMapper 里的聚合语句 (业务口径嫌疑) 照旧须登记 —— 按语句判,
 *  sys_user 只在投影语句里免登记, hros_employee 落在 count 语句里须登记 (期望命中) */
@Mapper
public interface SampleRefMapper {

    @Select("select nickname from sys_user where id = #{id} and deleted = false")
    String nickname(@Param("id") Long id);

    @Select("""
        select count(*)
          from hros_employee
         where deleted = false and work_status in (1, 2, 3)
        """)
    long countActive();
}
