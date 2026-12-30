package com.jc.oa.hros.org.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.org.entity.OrgPositionHistoryEntity;
import org.apache.ibatis.annotations.Mapper;

/** hros_position_history mapper —— 只插只查 (append-only), 单表查走 wrapper 链式 (红线 D19)。 */
@Mapper
public interface OrgPositionHistoryMapper extends BaseMapper<OrgPositionHistoryEntity> {
}
