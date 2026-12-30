package com.jc.oa.msg.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.msg.entity.SysMessageEntity;
import org.apache.ibatis.annotations.Mapper;

/** 站内消息 mapper (零 XML, MP 条件组装; 排序 created_at DESC, id DESC 照 rewrite BR-MSG-11) */
@Mapper
public interface SysMessageMapper extends BaseMapper<SysMessageEntity> {
}
