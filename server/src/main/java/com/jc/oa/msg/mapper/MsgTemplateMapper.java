package com.jc.oa.msg.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.msg.entity.SysMsgTemplateEntity;
import org.apache.ibatis.annotations.Mapper;

/** 消息模板 (V6 sys_msg_template; 单表 CRUD 走 wrapper)。 */
@Mapper
public interface MsgTemplateMapper extends BaseMapper<SysMsgTemplateEntity> {
}
