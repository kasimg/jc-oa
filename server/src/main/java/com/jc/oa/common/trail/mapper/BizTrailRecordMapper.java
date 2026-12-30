package com.jc.oa.common.trail.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.common.trail.entity.BizTrailRecordEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 统一业务留痕表 mapper (append-only): 只使用 BaseMapper 的 insert/select, 不提供 update/delete 调用。
 */
@Mapper
public interface BizTrailRecordMapper extends BaseMapper<BizTrailRecordEntity> {
}
