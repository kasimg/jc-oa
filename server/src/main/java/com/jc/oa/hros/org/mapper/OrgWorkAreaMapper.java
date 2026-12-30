package com.jc.oa.hros.org.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.org.entity.OrgWorkAreaEntity;
import org.apache.ibatis.annotations.Mapper;

/** 工作区域 mapper (单表树, 只走 BaseMapper)。 */
@Mapper
public interface OrgWorkAreaMapper extends BaseMapper<OrgWorkAreaEntity> {
}
