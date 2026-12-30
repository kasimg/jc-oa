package com.jc.oa.asset.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.asset.entity.AssetRepairEntity;
import org.apache.ibatis.annotations.Mapper;

/** 资产维修记录 Mapper (V50 asset_repair; AB2 只读面 + 完成闭环回写, 写入口见实体头注) */
@Mapper
public interface AssetRepairMapper extends BaseMapper<AssetRepairEntity> {
}
