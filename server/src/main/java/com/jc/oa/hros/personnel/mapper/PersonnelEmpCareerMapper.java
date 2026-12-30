package com.jc.oa.hros.personnel.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.personnel.entity.PersonnelEmpCareerEntity;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;

/** hros_emp_career mapper —— CRUD 走 wrapper; 回收站到期随员工物理清。 */
@Mapper
public interface PersonnelEmpCareerMapper extends BaseMapper<PersonnelEmpCareerEntity> {

    @Delete("delete from hros_emp_career where employee_id = #{employeeId}")
    void purgeByEmployeeId(Long employeeId);
}
