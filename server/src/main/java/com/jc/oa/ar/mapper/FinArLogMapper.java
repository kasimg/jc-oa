package com.jc.oa.ar.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.ar.entity.FinArLogEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * fin_ar_log mapper (单表查走 wrapper, 零 XML)。
 * logs 读侧时间正序 (契约 §1, ORDER BY id ASC) 在 service 组装。
 */
@Mapper
public interface FinArLogMapper extends BaseMapper<FinArLogEntity> {
}
