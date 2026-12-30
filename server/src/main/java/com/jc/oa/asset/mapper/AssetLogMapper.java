package com.jc.oa.asset.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.asset.entity.AssetLogEntity;
import org.apache.ibatis.annotations.Mapper;

/** 资产流转记录 Mapper (V23 asset_log, append-only) */
@Mapper
public interface AssetLogMapper extends BaseMapper<AssetLogEntity> {
}
