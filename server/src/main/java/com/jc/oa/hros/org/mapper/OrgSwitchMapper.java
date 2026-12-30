package com.jc.oa.hros.org.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.org.entity.OrgSwitchEntity;
import org.apache.ibatis.annotations.Mapper;

/** 租户开关 mapper (7 键只读配置, 只走 BaseMapper)。 */
@Mapper
public interface OrgSwitchMapper extends BaseMapper<OrgSwitchEntity> {
}
