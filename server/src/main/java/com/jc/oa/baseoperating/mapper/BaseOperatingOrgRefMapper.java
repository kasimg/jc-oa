package com.jc.oa.baseoperating.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * hros_department 只读投影（红线 19b 跨域只读走消费域 *RefMapper）。
 */
@Mapper
public interface BaseOperatingOrgRefMapper {

    /** 组织节点投影行 */
    record DeptRow(long id, Long parentId, String name, Integer category, Integer status) {
    }

    /** 全部未删组织节点 */
    @Select("""
        select id, parent_id, name, category, status
          from hros_department
         where deleted = false
        """)
    List<DeptRow> allDepartments();
}
