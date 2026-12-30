package com.jc.oa.demand.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.demand.entity.DemandCommentEntity;
import org.apache.ibatis.annotations.Mapper;

/** 需求留言 mapper (append-only; 只 insert 与 select, 禁 UPDATE/DELETE)。 */
@Mapper
public interface DemandCommentMapper extends BaseMapper<DemandCommentEntity> {
}