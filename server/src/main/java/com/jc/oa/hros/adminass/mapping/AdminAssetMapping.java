package com.jc.oa.hros.adminass.mapping;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.adminass.dto.AdminAssetView;
import com.jc.oa.hros.adminass.entity.AdminAssetEntity;
import com.jc.oa.hros.adminass.enums.AdminAssetCategoryEnum;
import com.jc.oa.hros.adminass.enums.AdminAssetStatusEnum;

/**
 * 行政域读映射单源 (红线 E20: 纯函数单向 entity→view, 跨表反查参数化传入)。
 * 领用人名由调用方从员工维表带入, 缺失折空串 (同 PayrollMapping 口径; 闲置/报废天然空)。
 */
public final class AdminAssetMapping {

    private AdminAssetMapping() {
    }

    /** 资产台账行视图 (分页/写端点回显共用) */
    public static AdminAssetView assetView(AdminAssetEntity a, String holderName) {
        return new AdminAssetView(a.getId(), a.getAssetNo(), a.getAssetName(),
                a.getCategory(), AdminAssetCategoryEnum.textOf(a.getCategory()),
                a.getStatus(), AdminAssetStatusEnum.textOf(a.getStatus()),
                a.getHolderEmployeeId(), OaTexts.text(holderName), OaTexts.text(a.getRemark()));
    }
}
