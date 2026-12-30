package com.jc.oa.hros.org.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.org.entity.OrgEmployeeLabelEntity;
import org.apache.ibatis.annotations.Mapper;

/** 员工标签 mapper (扁平表, 只走 BaseMapper)。 */
@Mapper
public interface OrgEmployeeLabelMapper extends BaseMapper<OrgEmployeeLabelEntity> {
}
