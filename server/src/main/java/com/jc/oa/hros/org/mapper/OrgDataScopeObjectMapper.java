package com.jc.oa.hros.org.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.org.entity.OrgDataScopeObjectEntity;
import org.apache.ibatis.annotations.Mapper;

/** 数据范围勾选明细 mapper (整类覆盖保存时物理清行 + 批量插行)。 */
@Mapper
public interface OrgDataScopeObjectMapper extends BaseMapper<OrgDataScopeObjectEntity> {
}
