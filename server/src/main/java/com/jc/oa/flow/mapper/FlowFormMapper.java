package com.jc.oa.flow.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.flow.entity.FlowFormEntity;
import org.apache.ibatis.annotations.Mapper;

/** flow_form mapper (单表查走 wrapper)。 */
@Mapper
public interface FlowFormMapper extends BaseMapper<FlowFormEntity> {
}
