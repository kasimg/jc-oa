package com.jc.oa.hros.org.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.org.entity.OrgWorkPlaceEntity;
import org.apache.ibatis.annotations.Mapper;

/** 工作地点 mapper (扁平表, 只走 BaseMapper)。 */
@Mapper
public interface OrgWorkPlaceMapper extends BaseMapper<OrgWorkPlaceEntity> {
}
