package com.jc.oa.hros.adminass.factory;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.adminass.AdminAssetErrorCode;
import com.jc.oa.hros.adminass.dto.AdminAssetSaveRequest;
import com.jc.oa.hros.adminass.entity.AdminAssetEntity;
import com.jc.oa.hros.adminass.enums.AdminAssetCategoryEnum;
import com.jc.oa.hros.org.util.OrgIdUtils;
import org.springframework.stereotype.Component;

/**
 * 行政域写路径实体造行与格式闸单源 (红线 E20: new + set 住 factory/)。
 * 格式闸 (编号/名称 trim 归一、类别枚举、领用员工 id 数字) 在此收口;
 * 编号查重、员工存在性等 DB 闸留在 WriteService (同 PayrollFactory 分工)。
 * status/holderEmployeeId 不经 save 实体出现 = 新增走 DB 默认 (闲置/无领用人)、
 * 编辑 updateById 空列不覆盖保留原值 —— 状态只由 领用/归还/报废 动作口写 (V124 头注)。
 */
@Component
public class AdminAssetFactory {

    /** 资产实体 (登记/编辑共用; status/holder 留 null 走上述回落口径) */
    public AdminAssetEntity asset(AdminAssetSaveRequest req) {
        AdminAssetEntity a = new AdminAssetEntity();
        a.setAssetNo(requireText(req.assetNo()));
        a.setAssetName(requireText(req.assetName()));
        AdminAssetCategoryEnum category = AdminAssetErrorCode.CATEGORY_INVALID
                .require(AdminAssetCategoryEnum.ofCode(req.category()));
        a.setCategory(category.code());
        a.setRemark(OaTexts.text(OaTexts.trim(req.remark())));
        return a;
    }

    /**
     * 领用员工 id 归一 (可空语义参数: 空白 = 未指定 → ADM-1007; 非数字 → ADM-1008;
     * 存在性 DB 闸留 WriteService ADM-1004)。
     */
    public Long receiveHolder(String rawEmployeeId) {
        String trimmed = OaTexts.text(OaTexts.trim(rawEmployeeId));
        if (!OaTexts.hasText(trimmed)) {
            throw AdminAssetErrorCode.HOLDER_REQUIRED.of();
        }
        return AdminAssetErrorCode.ID_INVALID.require(OrgIdUtils.parseOrNull(trimmed));
    }

    /** 文本归一 (必填/列宽由请求 @NotBlank/@Size 契约闸承担, 此处只收口 trim 语义) */
    private String requireText(String raw) {
        return OaTexts.text(OaTexts.trim(raw));
    }
}
