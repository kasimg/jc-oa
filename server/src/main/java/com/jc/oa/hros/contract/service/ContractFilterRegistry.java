package com.jc.oa.hros.contract.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.tablefilter.TableFilterLabelSupport;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.hros.contract.entity.ContractCompanyEntity;
import com.jc.oa.hros.contract.entity.ContractTypeEntity;
import com.jc.oa.hros.contract.enums.ContractWorkStatusEnum;
import com.jc.oa.hros.contract.enums.ContractWorkTypeEnum;
import com.jc.oa.hros.contract.enums.EmpContractStatusEnum;
import com.jc.oa.hros.contract.mapper.ContractCompanyMapper;
import com.jc.oa.hros.contract.mapper.ContractEmployeeRefMapper;
import com.jc.oa.hros.contract.mapper.ContractEmployeeRefMapper.NameRow;
import com.jc.oa.hros.contract.mapper.ContractTypeMapper;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 劳动合同管理族表头列白名单注册表 (已签台账 / 签订记录 / 未签员工 / 待解除员工)。
 */
@Component
@RequiredArgsConstructor
public class ContractFilterRegistry {

    private static final String TODAY_EAST8 = "CAST(timezone('Asia/Shanghai', now()) AS DATE)";
    private static final String DISPLAY_STATUS_EXPR = "CASE WHEN c.status IN (1, 4) THEN c.status"
            + " WHEN c.end_date IS NOT NULL AND c.end_date < " + TODAY_EAST8 + " THEN 2"
            + " WHEN c.status = 3 AND c.start_date > " + TODAY_EAST8 + " THEN 3"
            + " ELSE 0 END";
    private static final String SORT_DEPT = "NULLIF(BTRIM(d.name), '')";
    private static final String SORT_POS = "NULLIF(BTRIM(p.name), '')";
    private static final String COL_EMP_NO = "empNo";
    private static final String COL_EMP_NAME = "empName";
    private static final String COL_DEPT = "departmentName";
    private static final String COL_POS = "positionName";
    private static final String COL_STATUS = "status";

    private final ContractEmployeeRefMapper refMapper;
    private final ContractTypeMapper typeMapper;
    private final ContractCompanyMapper companyMapper;

    /** 已签台账 / 签订记录列白名单。 */
    public TableFilterRegistry ledgerRegistry(boolean includeFinalizeDate) {
        Map<String, String> deptLabels = nameLabels(refMapper.departments());
        Map<String, String> posLabels = nameLabels(refMapper.positions());
        Map<String, String> typeLabels = typeLabels();
        Map<String, String> companyLabels = companyLabels();
        TableFilterRegistry.Builder builder = TableFilterRegistry.builder()
                .textCol("contractNo", "c.contract_no", Set.of("contractNo"))
                .textCol(COL_EMP_NAME, "e.emp_name", Set.of(COL_EMP_NAME))
                .longDictCol(COL_DEPT, "e.department_id", SORT_DEPT,
                        deptLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(deptLabels, kw),
                        Set.of(COL_DEPT))
                .longDictCol(COL_POS, "e.position_id", SORT_POS,
                        posLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(posLabels, kw),
                        Set.of(COL_POS))
                .longDictCol("contractTypeTitle", "c.contract_type_id", "NULLIF(BTRIM(ct.title), '')",
                        typeLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(typeLabels, kw),
                        Set.of("contractTypeTitle", "contractTypeId"))
                .longDictCol("contractCompanyName", "c.contract_company_id",
                        "NULLIF(BTRIM(cc.name), '')",
                        companyLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(companyLabels, kw),
                        Set.of("contractCompanyName", "contractCompanyId"))
                .dateCol("startDate", "c.start_date", Set.of("startDate"))
                .dateCol("endDate", "c.end_date", Set.of("endDate"))
                .intDictCol(COL_STATUS, DISPLAY_STATUS_EXPR,
                        raw -> TableFilterLabelSupport.intLabel(raw, EmpContractStatusEnum::textOf),
                        kw -> TableFilterLabelSupport.matchIntEnum(EmpContractStatusEnum.values(),
                                EmpContractStatusEnum::code, EmpContractStatusEnum::text, kw),
                        Set.of(COL_STATUS))
                .numberCol("signNum", "c.sign_num", Set.of("signNum"));
        if (includeFinalizeDate) {
            builder.dateCol("finalizeDate", "COALESCE(c.finalize_date, c.end_date_actual)",
                    Set.of("finalizeDate"));
        }
        return builder.build();
    }

    /** 未签员工列白名单。 */
    public TableFilterRegistry notSignedRegistry() {
        Map<String, String> deptLabels = nameLabels(refMapper.departments());
        Map<String, String> posLabels = nameLabels(refMapper.positions());
        return TableFilterRegistry.builder()
                .textCol(COL_EMP_NO, "e.emp_no", Set.of(COL_EMP_NO))
                .textCol(COL_EMP_NAME, "e.emp_name", Set.of(COL_EMP_NAME))
                .longDictCol(COL_DEPT, "e.department_id", SORT_DEPT,
                        deptLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(deptLabels, kw),
                        Set.of(COL_DEPT))
                .longDictCol(COL_POS, "e.position_id", SORT_POS,
                        posLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(posLabels, kw),
                        Set.of(COL_POS))
                .dateCol("hireDate", "e.hire_date", Set.of("hireDate"))
                .intDictCol(COL_STATUS, "e.work_status",
                        raw -> TableFilterLabelSupport.intLabel(raw, ContractWorkStatusEnum::textOf),
                        kw -> TableFilterLabelSupport.matchIntEnum(ContractWorkStatusEnum.values(),
                                ContractWorkStatusEnum::code, ContractWorkStatusEnum::text, kw),
                        Set.of(COL_STATUS, "workStatus"))
                .intDictCol("workTypeText", "e.work_type",
                        raw -> TableFilterLabelSupport.intLabel(raw, ContractWorkTypeEnum::textOf),
                        kw -> TableFilterLabelSupport.matchIntEnum(ContractWorkTypeEnum.values(),
                                ContractWorkTypeEnum::code, ContractWorkTypeEnum::text, kw),
                        Set.of("workTypeText"))
                .dateCol("lastContractEndDate", "lc.last_end_date", Set.of("lastContractEndDate"))
                .build();
    }

    /** 待解除员工列白名单。 */
    public TableFilterRegistry needTerminateRegistry() {
        return TableFilterRegistry.builder()
                .textCol(COL_EMP_NO, "e.emp_no", Set.of(COL_EMP_NO))
                .textCol(COL_EMP_NAME, "e.emp_name", Set.of(COL_EMP_NAME))
                .dateCol("leaveDate", "l.leave_date", Set.of("leaveDate"))
                .numberCol("contractCount", "ca.contract_count", Set.of("contractCount"))
                .dateCol("minDate", "ca.min_end_date", Set.of("minDate", "minContractEndDate"))
                .dateCol("maxDate", "ca.max_end_date", Set.of("maxDate", "maxContractEndDate"))
                .build();
    }

    private static Map<String, String> nameLabels(List<NameRow> rows) {
        Map<String, String> out = new LinkedHashMap<>();
        for (NameRow row : rows) {
            out.put(String.valueOf(row.id()), OaTexts.text(row.name()));
        }
        return out;
    }

    private Map<String, String> typeLabels() {
        Map<String, String> out = new LinkedHashMap<>();
        for (ContractTypeEntity row : typeMapper.selectList(null)) {
            out.put(String.valueOf(row.getId()), OaTexts.text(row.getTitle()));
        }
        return out;
    }

    private Map<String, String> companyLabels() {
        Map<String, String> out = new LinkedHashMap<>();
        for (ContractCompanyEntity row : companyMapper.selectList(null)) {
            out.put(String.valueOf(row.getId()), OaTexts.text(row.getName()));
        }
        return out;
    }
}
