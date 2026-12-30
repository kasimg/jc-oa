package com.jc.oa.hros.personnel.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.personnel.entity.PersonnelTransferEntity;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;

/** hros_employee_transfer mapper —— 单表 CRUD 走 wrapper 链式; 回收站到期随员工物理清。 */
@Mapper
public interface PersonnelTransferMapper extends BaseMapper<PersonnelTransferEntity> {

    @Delete("delete from hros_employee_transfer where employee_id = #{employeeId}")
    void purgeByEmployeeId(Long employeeId);
}
