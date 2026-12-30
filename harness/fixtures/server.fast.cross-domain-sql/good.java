package com.jc.oa.sample.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/** fixture 正例: 引用表不在 @TableName 域映射内 (本域私有表/CTE 名) = 0 跨域引用 (期望 0 命中) */
@Mapper
public interface SampleMapper {

    record Row(long id, String name) {
    }

    @Select("""
        select id, name
          from sample_thing
         where deleted = false
        """)
    List<Row> listAll();
}
