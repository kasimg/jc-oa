package com.jc.oa.asset.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * 资产类别值域跨域只读反查 (sys_dict_data; 禁写)。资产行 cat 引字典行 id (V62),
 * 导入归一三认 (行 id / dict_code / 中文名)、校验句「可选：」段与台账显示名解析都吃启用行
 * (2026-11-07 数据域清欠期②, 原 AssetQueryService 直注 system 域 SysDictDataMapper)。
 * org 自 V325 改引组织树部门 (AssetRefMapper.departments), 字典 assetOrg 退役, 本 mapper 只服务 assetCat。
 *
 * <p>启用行口径与 system 域 {@code DictService.enabledRows} 逐字同: status = 0 (停用行不认) + 逻辑删不进,
 * 排序 dict_sort ASC, id ASC (出处 system/config/service/DictService.java enabledRows; 那边改口径这里跟改)。</p>
 */
@Mapper
public interface AssetDictRefMapper {

    /** 字典启用行投影 (id = asset_item.cat 引用键; dictCode 可空 = 未补英文标识) */
    record DictRow(Long id, String dictLabel, String dictCode) {
    }

    /** 某字典类型的启用行 (assetCat) */
    @Select("""
        select id, dict_label as dictLabel, dict_code as dictCode from sys_dict_data
        where dict_type = #{dictType} and status = 0 and deleted = false
        order by dict_sort, id
        """)
    List<DictRow> enabledRows(String dictType);
}
