package com.jc.oa.hros.org.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.org.entity.OrgDepartmentEntity;
import org.apache.ibatis.annotations.Mapper;

/** hros_department mapper —— 单表条件查/CRUD 全走 wrapper 链式 (红线 D19), 无自定义 SQL。 */
@Mapper
public interface OrgDepartmentMapper extends BaseMapper<OrgDepartmentEntity> {
}
