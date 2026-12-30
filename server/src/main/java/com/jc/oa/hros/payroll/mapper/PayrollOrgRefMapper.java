package com.jc.oa.hros.payroll.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * org 域岗位只读反查投影 (红线 D19b: 跨域只读走消费域 *RefMapper, 单表投影 + 写死 deleted
 * 过滤, 禁写; 照 PayrollEmployeeRefMapper 先例, 不改 org 域代码)。
 * 津补贴规则「按岗位适用」的岗位候选与名称拼列消费 (刀3), 刀5 生成按员工岗位匹配预填。
 */
@Mapper
public interface PayrollOrgRefMapper {

    /** 岗位投影行 (id/名称) */
    record PositionRow(long positionId, String positionName) {
    }

    /** 部门投影行 (id/名称; 报表部门成本拼列消费) */
    record DepartmentRow(long departmentId, String departmentName) {
    }

    /** 全部未删部门 (沙箱演示量级全量单查拼 Map, 同岗位投影口径; 禁写, 只读) */
    @Select("""
        select id as department_id, name as department_name
        from hros_department
        where deleted = false
        order by id
        """)
    List<DepartmentRow> allDepartments();

    /** 全部未删岗位 (沙箱演示量级全量单查拼 Map, 同员工投影口径; 禁写, 只读) */
    @Select("""
        select id as position_id, name as position_name
        from hros_position
        where deleted = false
        order by id
        """)
    List<PositionRow> allPositions();
}
