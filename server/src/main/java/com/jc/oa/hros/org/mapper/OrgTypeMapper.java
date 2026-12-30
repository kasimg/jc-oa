package com.jc.oa.hros.org.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.org.entity.OrgTypeEntity;
import org.apache.ibatis.annotations.Mapper;

/** hros_org_type mapper —— 只读字典, 单表条件查走 wrapper 链式 (红线 D19), 无自定义 SQL、无写口。 */
@Mapper
public interface OrgTypeMapper extends BaseMapper<OrgTypeEntity> {
}
