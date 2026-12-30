package com.jc.oa.stats.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/** fixture 正例: stats 报表域豁免段 —— 法定跨域只读消费域, 聚合统计读免登记 (期望 0 命中) */
@Mapper
public interface StatsSampleMapper {

    record Row(String deptName, long headcount) {
    }

    @Select("""
        select d.dept_name, count(*) as headcount
          from hros_employee e
          join hros_department d on d.id = e.department_id and d.deleted = false
         where e.deleted = false
         group by d.dept_name
        """)
    List<Row> headcountByDept();
}
