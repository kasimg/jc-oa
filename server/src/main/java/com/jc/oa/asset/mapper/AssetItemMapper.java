package com.jc.oa.asset.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.asset.AssetConstants;
import com.jc.oa.asset.entity.AssetItemEntity;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 固定资产台账 Mapper (V23 asset_item; 起有 Java 消费方) */
@Mapper
public interface AssetItemMapper extends BaseMapper<AssetItemEntity> {

    /** 编号占用计数 (含软删行 —— @TableLogic 挡 wrapper, uk_asset_item_code 全表唯一软删占号,
     *  人工编号预查须与索引同口径; 区分大小写交 PG 列排序规则, 应用层 trim 后精确传参) */
    @Select("select count(*) from asset_item where code = #{code}")
    long countCodeAny(@Param(AssetConstants.CODE) String code);

    /** 全表编号集 (含软删行, 同 {@link #countCodeAny(String)} 口径; 导入批判重一次装载) */
    @Select("select code from asset_item")
    List<String> allCodes();
}
