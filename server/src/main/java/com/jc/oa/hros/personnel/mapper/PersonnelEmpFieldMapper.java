package com.jc.oa.hros.personnel.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.personnel.entity.PersonnelEmpFieldEntity;
import org.apache.ibatis.annotations.Mapper;

/** 自定义字段定义 mapper —— 单表 wrapper 链式, 无自定义 SQL。 */
@Mapper
public interface PersonnelEmpFieldMapper extends BaseMapper<PersonnelEmpFieldEntity> {
}
