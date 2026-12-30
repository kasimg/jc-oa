package com.jc.oa.hros.contract.service;

import com.jc.oa.common.web.tablefilter.TableFilterLabelSupport;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.hros.contract.ContractProps;
import com.jc.oa.hros.contract.enums.EcontractStatusEnum;
import com.jc.oa.hros.contract.enums.EcontractTermTypeEnum;
import com.jc.oa.hros.contract.enums.EcontractTypeEnum;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 电子合同台账表头列白名单注册表 (列键与 web/src/views/econtract/index.vue 1:1 对齐)。
 */
@Component
@RequiredArgsConstructor
public class EcontractFilterRegistry {

    private static final String TODAY_EAST8 = "CAST(timezone('Asia/Shanghai', now()) AS DATE)";

    private final ContractProps contractProps;

    public TableFilterRegistry registry() {
        String statusExpr = "CASE WHEN ec.status = 4 THEN 4"
                + " WHEN ec.end_date IS NOT NULL AND ec.end_date < " + TODAY_EAST8 + " THEN 3"
                + " WHEN ec.end_date IS NOT NULL AND ec.end_date <= " + TODAY_EAST8
                + " + " + contractProps.expiringSoonDays() + " THEN 2"
                + " ELSE 1 END";
        return TableFilterRegistry.builder()
                .textCol("employeeName", "e.emp_name", Set.of("employeeName"))
                .textCol("contractNo", "ec.contract_no", Set.of("contractNo"))
                .intDictCol("contractTypeText", "ec.contract_type",
                        raw -> TableFilterLabelSupport.intLabel(raw, EcontractTypeEnum::textOf),
                        kw -> TableFilterLabelSupport.matchIntEnum(EcontractTypeEnum.values(),
                                EcontractTypeEnum::code, EcontractTypeEnum::text, kw),
                        Set.of("contractTypeText", "contractType"))
                .intDictCol("termTypeText", "ec.term_type",
                        raw -> TableFilterLabelSupport.intLabel(raw, EcontractTermTypeEnum::textOf),
                        kw -> TableFilterLabelSupport.matchIntEnum(EcontractTermTypeEnum.values(),
                                EcontractTermTypeEnum::code, EcontractTermTypeEnum::text, kw),
                        Set.of("termTypeText", "termType"))
                .dateCol("startDate", "ec.start_date", Set.of("startDate"))
                .dateCol("endDate", "ec.end_date", Set.of("endDate"))
                .intDictCol("status", statusExpr,
                        raw -> TableFilterLabelSupport.intLabel(raw, EcontractStatusEnum::textOf),
                        kw -> TableFilterLabelSupport.matchIntEnum(EcontractStatusEnum.values(),
                                EcontractStatusEnum::code, EcontractStatusEnum::text, kw),
                        Set.of("status"))
                .textCol("remark", "ec.remark", Set.of("remark"))
                .build();
    }
}
