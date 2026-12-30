package com.jc.oa.hros.personnel.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.personnel.entity.PersonnelEmpHistoryEntity;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;

/** hros_emp_history mapper —— CRUD 走 wrapper; 回收站到期随员工物理清。 */
@Mapper
public interface PersonnelEmpHistoryMapper extends BaseMapper<PersonnelEmpHistoryEntity> {

    @Delete("delete from hros_emp_history where employee_id = #{employeeId}")
    void purgeByEmployeeId(Long employeeId);
}
