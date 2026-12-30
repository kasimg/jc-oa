package com.jc.oa.hros.contract.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.web.BizException;
import com.jc.oa.hros.contract.ContractErrorCode;
import com.jc.oa.hros.contract.ContractTexts;
import com.jc.oa.hros.contract.dto.ContractBatchEndRequest;
import com.jc.oa.hros.contract.dto.ContractBatchFinalizeRequest;
import com.jc.oa.hros.contract.dto.ContractBatchResultView;
import com.jc.oa.hros.contract.dto.ContractChangeTypeRequest;
import com.jc.oa.hros.contract.dto.ContractEndRequest;
import com.jc.oa.hros.contract.dto.ContractFinalizeRequest;
import com.jc.oa.hros.contract.dto.ContractRenewRequest;
import com.jc.oa.hros.contract.dto.ContractRowView;
import com.jc.oa.hros.contract.dto.ContractSignRequest;
import com.jc.oa.hros.contract.entity.ContractCompanyEntity;
import com.jc.oa.hros.contract.entity.ContractTypeEntity;
import com.jc.oa.hros.contract.entity.EmpContractEntity;
import com.jc.oa.hros.contract.enums.EmpContractStatusEnum;
import com.jc.oa.hros.contract.factory.ContractFactory;
import com.jc.oa.hros.contract.mapper.ContractCompanyMapper;
import com.jc.oa.hros.contract.mapper.ContractEmployeeRefMapper;
import com.jc.oa.hros.contract.mapper.ContractEmployeeRefMapper.EmployeeRow;
import com.jc.oa.hros.contract.mapper.ContractTypeMapper;
import com.jc.oa.hros.contract.mapper.EmpContractMapper;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 合同管理族写服务: 签订 / 批量续签 / 办结 (单+批) / 解除 (单+批) / 终止 (单+批) / 调整类型。
 * 状态机: 写侧只落 0 执行中 / 3 未执行 / 1 已解除 / 4 已终止; 「已到期」读时现算 (V139 头注)。
 * 批量动作逐条容错, 单行失败不毒化整批 (每行独立提交语义见 batch 辅助)。
 */
@Service
@RequiredArgsConstructor
public class PersonnelContractWriteService {

    private final EmpContractMapper contractMapper;
    private final ContractTypeMapper typeMapper;
    private final ContractCompanyMapper companyMapper;
    private final ContractEmployeeRefMapper refMapper;
    private final PersonnelContractQueryService queryService;
    private final ContractFactory factory;
    private final PersonnelContractValidator contractValidator;

    @Transactional
    public ContractRowView sign(ContractSignRequest req) {
        EmpContractEntity e = buildSign(req);
        contractMapper.insert(e);
        return queryService.row(e.getId());
    }

    @Transactional
    public ContractBatchResultView renew(ContractRenewRequest req) {
        LocalDate end = contractValidator.requireDate(req.endDate());
        LocalDate signDate = dateOrDefault(req.signDate(), OaTime.today());
        boolean keep = Boolean.TRUE.equals(req.keepContinue());
        return batch(req.contractIds(), ContractTexts.TIP_RENEW, raw -> {
            EmpContractEntity old = requireContract(contractValidator.requireId(raw));
            contractValidator.checkRenewable(old);
            LocalDate start = keep && old.getEndDate() != null ? old.getEndDate().plusDays(1) : signDate;
            String no = renewNo(old);
            contractValidator.checkNoUnique(no);
            contractMapper.insert(factory.renewal(old, start, end, signDate, no));
        });
    }

    @Transactional
    public ContractRowView finalize(ContractFinalizeRequest req) {
        EmpContractEntity c = requireContract(contractValidator.requireId(req.id()));
        contractValidator.checkOpen(c);
        c.setFinalizeDate(contractValidator.requireDate(req.finalizeDate()));
        contractMapper.updateById(c);
        return queryService.row(c.getId());
    }

    @Transactional
    public ContractBatchResultView batchFinalize(ContractBatchFinalizeRequest req) {
        LocalDate date = contractValidator.requireDate(req.finalizeDate());
        return batch(req.ids(), ContractTexts.TIP_BATCH_FINALIZE, raw -> {
            EmpContractEntity c = requireContract(contractValidator.requireId(raw));
            contractValidator.checkOpen(c);
            c.setFinalizeDate(date);
            contractMapper.updateById(c);
        });
    }

    @Transactional
    public ContractRowView remove(ContractEndRequest req) {
        return end(req, EmpContractStatusEnum.REMOVED, ContractTexts.ACTION_REMOVE);
    }

    public ContractBatchResultView batchRemove(ContractBatchEndRequest req) {
        return batchEnd(req, EmpContractStatusEnum.REMOVED, ContractTexts.ACTION_REMOVE,
                ContractTexts.TIP_BATCH_REMOVE);
    }

    @Transactional
    public ContractRowView terminate(ContractEndRequest req) {
        return end(req, EmpContractStatusEnum.TERMINATED, ContractTexts.ACTION_TERMINATE);
    }

    public ContractBatchResultView batchTerminate(ContractBatchEndRequest req) {
        return batchEnd(req, EmpContractStatusEnum.TERMINATED, ContractTexts.ACTION_TERMINATE,
                ContractTexts.TIP_BATCH_TERMINATE);
    }

    @Transactional
    public ContractRowView changeType(ContractChangeTypeRequest req) {
        EmpContractEntity c = requireContract(contractValidator.requireId(req.id()));
        contractValidator.checkOpen(c);
        ContractTypeEntity type = requireType(contractValidator.requireId(req.contractTypeId()));
        contractValidator.checkApplicable(type, requireEmployee(c.getEmployeeId()));
        factory.assertWindow(type.getTypeNumber(), c.getStartDate(), c.getEndDate());
        c.setContractTypeId(type.getId());
        c.setContractTypeNumber(type.getTypeNumber());
        contractMapper.updateById(c);
        return queryService.row(c.getId());
    }

    // ==== 装配与校验 ====

    private EmpContractEntity buildSign(ContractSignRequest req) {
        EmployeeRow employee = requireEmployee(contractValidator.requireId(req.employeeId()));
        contractValidator.checkInService(employee);
        ContractTypeEntity type = requireType(contractValidator.requireId(req.contractTypeId()));
        contractValidator.checkApplicable(type, employee);
        requireCompany(contractValidator.requireId(req.contractCompanyId()));
        LocalDate start = contractValidator.requireDate(req.startDate());
        LocalDate end = optionalDate(req.endDate());
        LocalDate signDate = dateOrDefault(req.signDate(), OaTime.today());
        String no = OaTexts.trim(req.contractNo());
        contractValidator.checkNoUnique(no);
        return factory.contract(employee, type, OrgIdUtils.parseOrNull(req.contractCompanyId()), no,
                start, end, req.termYear(), signDate, nextSignNum(employee.id()), req.remark());
    }

    private ContractRowView end(ContractEndRequest req, EmpContractStatusEnum target, String action) {
        EmpContractEntity c = requireContract(contractValidator.requireId(req.id()));
        LocalDate date = contractValidator.requireDate(req.date());
        contractValidator.checkEndable(c, date, action);
        c.setStatus(target.code());
        c.setEndDateActual(date);
        c.setEndReason(OaTexts.blankToNull(req.remark()));
        contractMapper.updateById(c);
        return queryService.row(c.getId());
    }

    private ContractBatchResultView batchEnd(ContractBatchEndRequest req,
            EmpContractStatusEnum target, String action, String tips) {
        LocalDate date = contractValidator.requireDate(req.date());
        String remark = OaTexts.blankToNull(req.remark());
        return batch(req.ids(), tips, raw -> {
            EmpContractEntity c = requireContract(contractValidator.requireId(raw));
            contractValidator.checkEndable(c, date, action);
            c.setStatus(target.code());
            c.setEndDateActual(date);
            c.setEndReason(remark);
            contractMapper.updateById(c);
        });
    }

    /** 逐条容错: 每行独立提交 (本类批量方法不加事务注解, mapper 调用各自提交), 单行失败不毒化整批 */
    private ContractBatchResultView batch(List<String> ids, String tips, Consumer<String> rowAction) {
        List<String> errors = new ArrayList<>();
        int success = 0;
        for (String raw : ids) {
            try {
                rowAction.accept(raw);
                success++;
            } catch (BizException ex) {
                errors.add(String.format(ContractTexts.BATCH_ROW_FAILED, label(raw), ex.getMessage()));
            }
        }
        return new ContractBatchResultView(success, errors.size(), errors, tips);
    }

    private int nextSignNum(Long employeeId) {
        long count = contractMapper.selectCount(Wrappers.<EmpContractEntity>lambdaQuery()
                .eq(EmpContractEntity::getEmployeeId, employeeId));
        return (int) count + 1;
    }

    private String renewNo(EmpContractEntity old) {
        return String.format(ContractTexts.RENEW_NO_TEMPLATE, old.getContractNo(),
                (old.getSignNum() == null ? 0 : old.getSignNum()) + 1);
    }

    // ==== 实体门面 ====

    private EmpContractEntity requireContract(Long id) {
        return ContractErrorCode.CONTRACT_NOT_FOUND.require(queryService.findOrNull(id));
    }

    private EmployeeRow requireEmployee(Long id) {
        return ContractErrorCode.EMPLOYEE_NOT_FOUND.require(refMapper.findEmployee(id));
    }

    private ContractTypeEntity requireType(Long id) {
        ContractTypeEntity type = ContractErrorCode.TYPE_NOT_FOUND.require(typeMapper.selectById(id));
        contractValidator.checkTypeUsable(type);
        return type;
    }

    private ContractCompanyEntity requireCompany(Long id) {
        return ContractErrorCode.COMPANY_NOT_FOUND.require(companyMapper.selectById(id));
    }

    private LocalDate optionalDate(String raw) {
        if (!OaTexts.hasText(raw)) {
            return null;
        }
        return contractValidator.requireDate(raw);
    }

    private LocalDate dateOrDefault(String raw, LocalDate fallback) {
        LocalDate date = optionalDate(raw);
        return date == null ? fallback : date;
    }

    private String label(String raw) {
        EmpContractEntity c = queryService.findOrNull(OrgIdUtils.parseOrNull(raw));
        return c == null ? OaTexts.text(raw) : OaTexts.text(c.getContractNo());
    }
}
