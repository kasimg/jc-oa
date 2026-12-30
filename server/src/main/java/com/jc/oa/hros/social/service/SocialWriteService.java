package com.jc.oa.hros.social.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.social.SocialErrorCode;
import com.jc.oa.hros.social.dto.SocialRecordIdRequest;
import com.jc.oa.hros.social.dto.SocialRecordSaveRequest;
import com.jc.oa.hros.social.dto.SocialRecordView;
import com.jc.oa.hros.social.entity.SocialRecordEntity;
import com.jc.oa.hros.social.enums.SocialFundKindEnum;
import com.jc.oa.hros.social.enums.SocialRecordSourceEnum;
import com.jc.oa.hros.social.enums.SocialRecordStatusEnum;
import com.jc.oa.hros.social.factory.SocialFactory;
import com.jc.oa.hros.social.mapper.SocialRecordMapper;
import java.math.BigDecimal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 社保台账写服务 (台账桩; V227 起兼计薪联动落账窄口门面): 登记/编辑合一 + 停缴终态流转
 * + 计薪联动聚合落账 (upsertContribution 窄口, 消费域 payroll 生成计薪单同事务调用,
 * DomainFacadeTest.FACADE_ALLOWLIST 评审登记)。
 * 员工×年月×险种 未删行内唯一 (SOC-1002, 编辑排除自身; DB partial unique 兜底);
 * 员工存在性走本域 RefMapper 反查 (SOC-1006, 红线 D19b 禁注入 personnel 域 mapper);
 * 已停缴 = 终态, 编辑与重复停缴同拒 SOC-1007 (〔台账桩裁剪〕无恢复缴纳/补缴联动);
 * 停缴不经 save 落 status (请求口只收 1/2, SOC-1004) —— 3 只由 /stop 写。
 */
@Service
@RequiredArgsConstructor
public class SocialWriteService {

    private final SocialRecordMapper recordMapper;
    private final SocialQueryService queryService;
    private final SocialFactory factory;

    /** 登记/编辑合一: id 空 = 登记 (status 未传落 DB 默认正常); 回显详情 */
    @Transactional
    public SocialRecordView save(SocialRecordSaveRequest req) {
        Long id = OrgIdUtils.parseOrNull(req.id());
        SocialRecordEntity current = id == null ? null
                : SocialErrorCode.RECORD_NOT_FOUND.require(queryService.findRecordOrNull(id));
        if (current != null && isStopped(current)) {
            throw SocialErrorCode.STOPPED_FROZEN.of();
        }
        SocialRecordEntity entity = factory.record(req);
        assertEmployeeExists(entity.getEmployeeId());
        assertNoDuplicate(entity, current);
        if (current == null) {
            recordMapper.insert(entity);
        } else {
            entity.setId(current.getId());
            recordMapper.updateById(entity);   // status/金额 未传折 null = 不覆盖保留原值 (薪酬口径)
        }
        return queryService.recordDetail(entity.getId());
    }

    /** 停缴: 正常/欠缴 → 已停缴 (终态; 重复停缴拒 SOC-1007) */
    @Transactional
    public SocialRecordView stop(SocialRecordIdRequest req) {
        SocialRecordEntity current = SocialErrorCode.RECORD_NOT_FOUND.require(
                queryService.findRecordOrNull(OrgIdUtils.parseOrNull(req.id())));
        if (isStopped(current)) {
            throw SocialErrorCode.STOPPED_FROZEN.of();
        }
        recordMapper.update(null, Wrappers.<SocialRecordEntity>lambdaUpdate()
                .set(SocialRecordEntity::getStatus, SocialRecordStatusEnum.STOPPED.code())
                .eq(SocialRecordEntity::getId, current.getId()));
        return queryService.recordDetail(current.getId());
    }

    /**
     * 计薪联动聚合落账 (V227 门面窄口; payroll 生成计薪单同事务调用, 收原始参数不出本域形态):
     * 每险类一条 UPSERT —— 查无 → 插 (source=2 联动, status=1 正常); 有且 source=2 → 覆盖三金额;
     * source=1 手录行不碰 (人工事实优先; 计薪列值仍按项目比例算, 差异登记任务计划 §四)。
     * 删单不回滚台账 (台账 = 当期实际参保值); 重生成幂等。MANDATORY = 只在生成事务内落。
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void upsertContribution(long employeeId, int statYear, int statMonth, int fundKind,
            BigDecimal baseAmount, BigDecimal companyAmount, BigDecimal personalAmount) {
        SocialRecordEntity hit = recordMapper.selectOne(Wrappers.<SocialRecordEntity>lambdaQuery()
                .eq(SocialRecordEntity::getEmployeeId, employeeId)
                .eq(SocialRecordEntity::getStatYear, statYear)
                .eq(SocialRecordEntity::getStatMonth, statMonth)
                .eq(SocialRecordEntity::getFundKind, fundKind)
                .last(OaConstants.SQL_LIMIT_ONE));
        if (hit == null) {
            SocialRecordEntity row = new SocialRecordEntity();
            row.setEmployeeId(employeeId);
            row.setStatYear(statYear);
            row.setStatMonth(statMonth);
            row.setFundKind(fundKind);
            row.setBaseAmount(baseAmount);
            row.setCompanyAmount(companyAmount);
            row.setPersonalAmount(personalAmount);
            row.setStatus(SocialRecordStatusEnum.NORMAL.code());
            row.setSource(SocialRecordSourceEnum.PAYROLL.code());
            recordMapper.insert(row);
            return;
        }
        if (hit.getSource() != null && hit.getSource() == SocialRecordSourceEnum.PAYROLL.code()) {
            hit.setBaseAmount(baseAmount);
            hit.setCompanyAmount(companyAmount);
            hit.setPersonalAmount(personalAmount);
            recordMapper.updateById(hit);
        }
    }

    /**
     * 重算前清本组当月系统写入行 (基准表格刀 D42, 与 {@link #upsertContribution} 成对先清后写):
     * 只删 source=2 计薪联动行 —— 人事手录行绝不被碰; 员工集为空直接返回 (空 in 不发查询)。
     * MANDATORY = 只在调用方重算写事务内执行 (清掉的系统行随重算结果重写, 成一体)。
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void clearPayrollContributions(List<Long> employeeIds, int statYear, int statMonth) {
        if (employeeIds.isEmpty()) {
            return;
        }
        recordMapper.delete(Wrappers.<SocialRecordEntity>lambdaQuery()
                .in(SocialRecordEntity::getEmployeeId, employeeIds)
                .eq(SocialRecordEntity::getStatYear, statYear)
                .eq(SocialRecordEntity::getStatMonth, statMonth)
                .eq(SocialRecordEntity::getSource, SocialRecordSourceEnum.PAYROLL.code()));
    }

    /** 已停缴判定 */
    private static boolean isStopped(SocialRecordEntity r) {
        Integer status = r.getStatus();
        return status != null && status == SocialRecordStatusEnum.STOPPED.code();
    }

    /** 员工×年月×险种撞档闸 (SOC-1002, 编辑排除自身; 文案带人名维表反查) */
    private void assertNoDuplicate(SocialRecordEntity entity, SocialRecordEntity self) {
        SocialRecordEntity hit = queryService.findSamePeriod(entity.getEmployeeId(),
                entity.getStatYear(), entity.getStatMonth(), entity.getFundKind());
        if (hit == null || (self != null && hit.getId().equals(self.getId()))) {
            return;
        }
        String empName = OaTexts.text(queryService.employeeNameOrNull(hit.getEmployeeId()));
        throw SocialErrorCode.RECORD_DUPLICATE.of(empName, hit.getStatYear(), hit.getStatMonth(),
                SocialFundKindEnum.textOf(hit.getFundKind()));
    }

    /** 员工存在性闸 (SOC-1006; 本域 RefMapper 反查, 出原 id 词面) */
    private void assertEmployeeExists(Long employeeId) {
        if (queryService.employeeNameOrNull(employeeId) == null) {
            throw SocialErrorCode.EMPLOYEE_NOT_FOUND.of(OaTexts.text(employeeId));
        }
    }
}
