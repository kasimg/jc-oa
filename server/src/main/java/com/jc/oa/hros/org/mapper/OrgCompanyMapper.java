package com.jc.oa.hros.org.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.org.entity.OrgCompanyEntity;
import org.apache.ibatis.annotations.Mapper;

/** 公司根单例 mapper (单表, 只走 BaseMapper; 固定 id=1 读写)。 */
@Mapper
public interface OrgCompanyMapper extends BaseMapper<OrgCompanyEntity> {
}
