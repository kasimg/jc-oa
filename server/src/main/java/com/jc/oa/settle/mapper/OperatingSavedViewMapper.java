package com.jc.oa.settle.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.settle.entity.OperatingSavedViewEntity;
import org.apache.ibatis.annotations.Mapper;

/** 经营看板个人常用视图 Mapper (仅本域服务按会话用户读写) */
@Mapper
public interface OperatingSavedViewMapper extends BaseMapper<OperatingSavedViewEntity> {
}
