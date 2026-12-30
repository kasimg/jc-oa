package com.jc.oa.hros.org.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.org.entity.OrgAgencyEntity;
import org.apache.ibatis.annotations.Mapper;

/** 管理机构 mapper (单表, 只走 BaseMapper; 逻辑删走 BaseEntity)。 */
@Mapper
public interface OrgAgencyMapper extends BaseMapper<OrgAgencyEntity> {
}
