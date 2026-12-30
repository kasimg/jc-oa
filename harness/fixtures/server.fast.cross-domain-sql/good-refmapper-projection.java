package com.jc.oa.sample.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/** fixture 正例: 钦定投影形态三条件全达标 (*RefMapper + 全文件无跨域写 + 无聚合语句), 跨域读免登记 (期望 0 命中) */
@Mapper
public interface SampleRefMapper {

    record Row(long id, String empName, String nickname) {
    }

    @Select("""
        select e.id, e.emp_name, u.nickname
          from hros_employee e
          join sys_user u on u.id = e.sys_user_id and u.deleted = false
         where e.deleted = false
        """)
    List<Row> listNames();
}
