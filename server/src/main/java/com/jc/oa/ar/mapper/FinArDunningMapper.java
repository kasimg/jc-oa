package com.jc.oa.ar.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.ar.entity.FinArDunningEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * fin_ar_dunning mapper (单表查走 wrapper, 零 XML)。
 * dunLogs 组装 (id ASC = 时间正序, 与 seed 留痕序一致) 与 dunning 计数在 service 分组现算。
 */
@Mapper
public interface FinArDunningMapper extends BaseMapper<FinArDunningEntity> {
}
