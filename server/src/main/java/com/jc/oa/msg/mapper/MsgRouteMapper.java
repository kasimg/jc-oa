package com.jc.oa.msg.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.msg.entity.SysMsgRouteEntity;
import org.apache.ibatis.annotations.Mapper;

/** 消息路由 (V75 sys_msg_route; 单表 CRUD 走 wrapper)。 */
@Mapper
public interface MsgRouteMapper extends BaseMapper<SysMsgRouteEntity> {
}
