package com.jc.oa.hros.personnel.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.personnel.entity.PersonnelEmpListHeaderEntity;
import org.apache.ibatis.annotations.Mapper;

/** 列头选择 mapper —— action 主键, 单表 wrapper 链式。 */
@Mapper
public interface PersonnelEmpListHeaderMapper extends BaseMapper<PersonnelEmpListHeaderEntity> {
}
