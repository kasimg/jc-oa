package com.jc.oa.hros.personnel.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.personnel.entity.PersonnelEmpFieldValueEntity;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;

/** 自定义字段值 mapper —— 单表 wrapper 链式; 回收站到期随员工物理清。 */
@Mapper
public interface PersonnelEmpFieldValueMapper extends BaseMapper<PersonnelEmpFieldValueEntity> {

    @Delete("delete from hros_emp_field_value where employee_id = #{employeeId}")
    void purgeByEmployeeId(Long employeeId);
}
