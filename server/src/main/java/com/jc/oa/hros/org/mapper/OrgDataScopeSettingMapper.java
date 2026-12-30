package com.jc.oa.hros.org.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.org.entity.OrgDataScopeSettingEntity;
import org.apache.ibatis.annotations.Mapper;

/** 数据范围全选开关 mapper (四类各一行, 只走 BaseMapper)。 */
@Mapper
public interface OrgDataScopeSettingMapper extends BaseMapper<OrgDataScopeSettingEntity> {
}
