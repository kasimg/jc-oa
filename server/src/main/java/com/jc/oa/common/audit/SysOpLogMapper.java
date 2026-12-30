package com.jc.oa.common.audit;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import com.jc.oa.common.audit.entity.SysOpLogEntity;

/** sys_op_log mapper (append-only 只 insert; 单表查走 wrapper, 零 XML) */
@Mapper
public interface SysOpLogMapper extends BaseMapper<SysOpLogEntity> {
}
