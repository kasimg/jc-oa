package com.jc.oa.hros.org.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.org.entity.OrgPositionEntity;
import org.apache.ibatis.annotations.Mapper;

/** hros_position mapper —— 分页经 selectPage (PaginationInnerInterceptor 已在 common/config 装配)。 */
@Mapper
public interface OrgPositionMapper extends BaseMapper<OrgPositionEntity> {
}
