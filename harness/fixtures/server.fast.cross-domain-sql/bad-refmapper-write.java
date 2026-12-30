package com.jc.oa.sample.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/** fixture 反例: *RefMapper 文件藏跨域写 = 失去钦定投影身份 (全文件判), 写即红、
 *  同文件的投影读也须登记 (期望命中 W sys_user + R hros_employee) */
@Mapper
public interface SampleRefMapper {

    @Select("select emp_name from hros_employee where id = #{id} and deleted = false")
    String empName(@Param("id") Long id);

    @Update("update sys_user set nickname = #{n} where id = #{id}")
    int rename(@Param("id") Long id, @Param("n") String nickname);
}
