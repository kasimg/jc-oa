package com.jc.oa.flow.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.flow.entity.FlowInstanceEntity;
import org.apache.ibatis.annotations.Mapper;

/** flow_instance mapper (单表查走 wrapper; 发起人登录名跨域反查 2026-11-07 迁 {@link FlowUserRefMapper}) */
@Mapper
public interface FlowInstanceMapper extends BaseMapper<FlowInstanceEntity> {
}
