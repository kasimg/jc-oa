package com.jc.oa.base.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * hros_department 只读反查投影 (红线 D19b: 跨域只读走消费域 *RefMapper, 单表投影 +
 * 写死 deleted 过滤, 禁写; 禁注入 org 域 mapper/entity)。
 * 基地域消费: 边界节点校验 (category ∈ 5/6/7, 同 OrgConstants.BOUNDARY_CATEGORIES 口径);
 * V233 后员工挂靠基地判定随开支报表退役, 只剩档案挂接一用。
 */
@Mapper
public interface BaseOrgRefMapper {

    /** 组织节点投影行 (边界校验用) */
    record DeptRow(long id, Long parentId, String name, Integer category, Integer status) {
    }

    /** 全部未删组织节点 (沙箱演示量级全量单查内存折叠, 同 OrgDataScopeService 口径; 禁写) */
    @Select("""
        select id, parent_id, name, category, status
        from hros_department
        where deleted = false
        """)
    List<DeptRow> allDepartments();

    /** 全部边界类型节点 id (category 5/6/7; 基地候选下拉; 禁写) */
    @Select("""
        select id, parent_id, name, category, status
        from hros_department
        where deleted = false and category in (5, 6, 7)
        order by id
        """)
    List<DeptRow> boundaryDepartments();
}
