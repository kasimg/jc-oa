package com.jc.oa.hros.adminass.service;

import com.jc.oa.common.web.tablefilter.TableFilterLabelSupport;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.hros.adminass.enums.AdminAssetCategoryEnum;
import com.jc.oa.hros.adminass.enums.AdminAssetStatusEnum;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * 行政资产台账表头列白名单注册表 (列键与 web/src/views/adminasset/index.vue 1:1 对齐)。
 */
@Component
public class AdminAssetFilterRegistry {

    private static final TableFilterRegistry REGISTRY = TableFilterRegistry.builder()
            .textCol("assetNo", "aa.asset_no", Set.of("assetNo"))
            .textCol("assetName", "aa.asset_name", Set.of("assetName"))
            .intDictCol("categoryText", "aa.category",
                    raw -> TableFilterLabelSupport.intLabel(raw, AdminAssetCategoryEnum::textOf),
                    kw -> TableFilterLabelSupport.matchIntEnum(AdminAssetCategoryEnum.values(),
                            AdminAssetCategoryEnum::code, AdminAssetCategoryEnum::text, kw),
                    Set.of("categoryText", "category"))
            .intDictCol("status", "aa.status",
                    raw -> TableFilterLabelSupport.intLabel(raw, AdminAssetStatusEnum::textOf),
                    kw -> TableFilterLabelSupport.matchIntEnum(AdminAssetStatusEnum.values(),
                            AdminAssetStatusEnum::code, AdminAssetStatusEnum::text, kw),
                    Set.of("status"))
            .textCol("holderName", "e.emp_name", Set.of("holderName"))
            .textCol("remark", "aa.remark", Set.of("remark"))
            .build();

    public TableFilterRegistry registry() {
        return REGISTRY;
    }
}
