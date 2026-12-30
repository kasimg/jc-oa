package com.jc.oa.hros.personnel.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.personnel.entity.PersonnelEmpFormalTaskEntity;
import org.apache.ibatis.annotations.Mapper;

/** hros_emp_formal_task mapper —— CRUD 走 wrapper (台账/写服务单据查询)。 */
@Mapper
public interface PersonnelEmpFormalTaskMapper extends BaseMapper<PersonnelEmpFormalTaskEntity> {
}
