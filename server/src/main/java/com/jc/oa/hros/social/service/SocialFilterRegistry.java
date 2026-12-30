package com.jc.oa.hros.social.service;

import com.jc.oa.common.web.tablefilter.TableFilterLabelSupport;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.hros.social.enums.SocialFundKindEnum;
import com.jc.oa.hros.social.enums.SocialRecordStatusEnum;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * 社保公积金台账表头列白名单注册表 (列键与 web/src/views/social/index.vue 1:1 对齐)。
 */
@Component
public class SocialFilterRegistry {

    private static final TableFilterRegistry REGISTRY = TableFilterRegistry.builder()
            .textCol("employeeName", "e.emp_name", Set.of("employeeName"))
            .dateCol("ymText", "make_date(sr.stat_year, sr.stat_month, 1)", Set.of("ymText"))
            .intDictCol("fundKindText", "sr.fund_kind",
                    raw -> TableFilterLabelSupport.intLabel(raw, SocialFundKindEnum::textOf),
                    kw -> TableFilterLabelSupport.matchIntEnum(SocialFundKindEnum.values(),
                            SocialFundKindEnum::code, SocialFundKindEnum::text, kw),
                    Set.of("fundKindText", "fundKind"))
            .numberCol("baseAmount", "sr.base_amount", Set.of("baseAmount"))
            .numberCol("companyAmount", "sr.company_amount", Set.of("companyAmount"))
            .numberCol("personalAmount", "sr.personal_amount", Set.of("personalAmount"))
            .intDictCol("status", "sr.status",
                    raw -> TableFilterLabelSupport.intLabel(raw, SocialRecordStatusEnum::textOf),
                    kw -> TableFilterLabelSupport.matchIntEnum(SocialRecordStatusEnum.values(),
                            SocialRecordStatusEnum::code, SocialRecordStatusEnum::text, kw),
                    Set.of("status"))
            .build();

    public TableFilterRegistry registry() {
        return REGISTRY;
    }
}
