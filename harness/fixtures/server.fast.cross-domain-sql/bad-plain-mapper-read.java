package com.jc.oa.sample.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** fixture 反例: 纯投影读但不在 *RefMapper 里 (命名条件不达标) = 照旧须登记 (期望命中 R hros_employee) */
@Mapper
public interface SampleMapper {

    @Select("select emp_name from hros_employee where id = #{id} and deleted = false")
    String empName(@Param("id") Long id);
}
