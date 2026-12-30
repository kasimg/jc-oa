package com.jc.oa.flow.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.flow.entity.FlowRecordEntity;
import org.apache.ibatis.annotations.Mapper;

/** flow_record mapper (append-only, 单表查走 wrapper; 审批账号 id→登录名跨域投影 2026-11-07 迁 {@link FlowUserRefMapper}) */
@Mapper
public interface FlowRecordMapper extends BaseMapper<FlowRecordEntity> {
}
