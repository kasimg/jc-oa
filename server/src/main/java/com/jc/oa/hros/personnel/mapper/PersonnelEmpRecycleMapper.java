package com.jc.oa.hros.personnel.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.personnel.entity.PersonnelEmpRecycleEntity;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;

/** hros_emp_recycle mapper —— CRUD 走 wrapper; 到期清理一条物理删 (红线 D19 注解 SQL)。 */
@Mapper
public interface PersonnelEmpRecycleMapper extends BaseMapper<PersonnelEmpRecycleEntity> {

    /** 30 天到期物理删单行 (逻辑删字段不走 @TableLogic, 直接 DELETE) */
    @Delete("delete from hros_emp_recycle where employee_id = #{employeeId}")
    void purgeByEmployeeId(Long employeeId);
}
