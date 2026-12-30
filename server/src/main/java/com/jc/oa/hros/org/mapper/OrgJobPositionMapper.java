package com.jc.oa.hros.org.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.org.entity.OrgJobPositionEntity;
import org.apache.ibatis.annotations.Mapper;

/** 职务字典 mapper (扁平表, 只走 BaseMapper)。 */
@Mapper
public interface OrgJobPositionMapper extends BaseMapper<OrgJobPositionEntity> {
}
