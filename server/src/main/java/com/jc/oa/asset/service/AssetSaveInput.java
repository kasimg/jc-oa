package com.jc.oa.asset.service;

import com.jc.oa.asset.dto.AssetSaveRequest;
import com.jc.oa.asset.entity.AssetItemEntity;
import java.time.LocalDate;

/**
 * 归一化后的保存输入 (原 AssetWriteService 私有 record 提包级, 先例): 值域字典行 id
 * (S3 归一三认落定引用键) + 编号定位到的既有行 (null = 新增);
 * 消费方 AssetWriteService 校验段与 {@link AssetFactory#applyForm}。
 */
public record AssetSaveInput(String name, String orgId, String catId, AssetItemEntity exist,
        AssetSaveRequest req, LocalDate buyOn) {
}
