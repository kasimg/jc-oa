package com.jc.oa.flow.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.flow.entity.FlowDefEntity;
import org.apache.ibatis.annotations.Mapper;

/** flow_def mapper (单表查走 wrapper; 最新版 = version desc limit 1)。 */
@Mapper
public interface FlowDefMapper extends BaseMapper<FlowDefEntity> {
}
