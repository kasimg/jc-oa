package com.jc.oa.stats.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/** fixture 反例: stats 报表域只读, 跨域写即红且不可登记基线 (期望命中 W hros_employee) */
@Mapper
public interface StatsSampleMapper {

    @Update("update hros_employee set work_status = #{s} where id = #{id}")
    int touch(@Param("id") Long id, @Param("s") int status);
}
