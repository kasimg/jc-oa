package com.jc.oa.project.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.project.entity.PrjStatusLogEntity;
import org.apache.ibatis.annotations.Mapper;

/** prj_status_log mapper (append-only, 仅 insert/查询) */
@Mapper
public interface PrjStatusLogMapper extends BaseMapper<PrjStatusLogEntity> {
}
