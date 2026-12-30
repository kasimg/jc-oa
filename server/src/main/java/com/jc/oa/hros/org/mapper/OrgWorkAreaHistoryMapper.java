package com.jc.oa.hros.org.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.org.entity.OrgWorkAreaHistoryEntity;
import org.apache.ibatis.annotations.Mapper;

/** 工作区域留痕 mapper —— 只插只查 (append-only), 单表查走 wrapper 链式。 */
@Mapper
public interface OrgWorkAreaHistoryMapper extends BaseMapper<OrgWorkAreaHistoryEntity> {
}
