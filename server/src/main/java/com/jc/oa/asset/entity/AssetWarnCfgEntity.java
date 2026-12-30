package com.jc.oa.asset.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 固定资产库存预警阈值 (V44, AS6 oa-src 2792ce9 ③): 一行一个资产类别 ↔ 最低值。
 * 配置表不是事实表: 字典里删掉的类别保存时由写端点按提交集清行 (物理删, 配置同步语义);
 * min_qty NULL = 不预警 (不是 0)。不接 BaseEntity: 主键是类别编码本身 (自然键, 无 identity),
 * 无软删语义 —— 独立成表不塞字典条目: 字典谁都能改、预警值归 asset.edit, 两套写权限挂同一行迟早互相踩。
 */
@Getter
@Setter
@TableName("asset_warn_cfg")
public class AssetWarnCfgEntity {

    /** 字典行 id (sys_dict_data.id 存文本; S3 起行 id 化, 字典页改英文标识/改名不断链) ——
     *  主键, 不存中文名 (名称随时能改)。写侧归一三认 (id/dict_code/中文名) 落行 id, 存量空表无刷轨负担 */
    @TableId(type = IdType.INPUT)
    private String assetCat;

    /** 最低值 (件); NULL = 不预警 */
    private Integer minQty;

    /** 最后保存时刻 */
    private LocalDateTime updatedAt;

    /** 最后保存人显示名 */
    private String updatedBy;
}
