package com.jc.oa.sample.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/** fixture 反例: 跨域读 (hros_employee 归 personnel) + 跨域写 (sys_user 归 system), 期望命中 */
@Mapper
public interface SampleMapper {

    record Row(long id, String nickname) {
    }

    @Select("""
        select id, nickname
          from hros_employee
         where deleted = false
        """)
    List<Row> listEmployees();

    @Update("update sys_user set nickname = #{n} where id = #{id}")
    int rename(@Param("id") Long id, @Param("n") String nickname);
}
