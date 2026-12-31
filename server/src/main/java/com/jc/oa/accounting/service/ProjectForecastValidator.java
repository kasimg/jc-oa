package com.jc.oa.accounting.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.accounting.ProjectAccountingErrorCode;
import com.jc.oa.accounting.dto.AccountingConfirmRequest;
import com.jc.oa.accounting.dto.ForecastOriginalRequest;
import com.jc.oa.accounting.dto.ForecastRemainingRequest;
import com.jc.oa.accounting.entity.ForecastOriginalEntity;
import com.jc.oa.accounting.mapper.AccountingProjectRefMapper;
import com.jc.oa.accounting.mapper.AccountingProjectRefMapper.ProjectRef;
import com.jc.oa.accounting.mapper.ForecastOriginalMapper;
import com.jc.oa.accounting.mapping.ProjectForecastMapping;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.ProjectTabScopeRules;
import com.jc.oa.common.permission.RoleViewSource;
import java.math.BigDecimal;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 预估/确认入参校验与项目范围闸 (外置出 Service): 原始预估每类只录一次, 金额/unknown 互斥,
 * 业务依据/确认依据必填, 写侧项目须在会话人数据范围内。
 */
@Component
@RequiredArgsConstructor
public class ProjectForecastValidator {

    private final AccountingProjectRefMapper projectRefMapper;
    private final ForecastOriginalMapper originalMapper;
    private final RoleViewSource roles;
    private final PointGate pointGate;

    /** 归一后的预估入参 (original/remaining 共用) */
    public record ForecastInput(String kind, BigDecimal amount, boolean unknown, String basis) {
    }

    /** 按项目编号定位并校验写侧范围 (不可见 = 不存在, ACC-0003) */
    public ProjectRef requireProject(String codeRaw) {
        String code = OaTexts.trim(codeRaw);
        if (code.isEmpty()) {
            throw ProjectAccountingErrorCode.NOT_FOUND.of();
        }
        ProjectRef project = projectRefMapper.byCode(code);
        if (project == null) {
            throw ProjectAccountingErrorCode.NOT_FOUND.of();
        }
        ProjectTabScopeRules.ProjectPeople people = new ProjectTabScopeRules.ProjectPeople(
                project.ppm(), project.ppms(), project.pbizOwner(), project.pbizOwners(),
                project.pmembers(), project.passistants());
        if (!ProjectTabScopeRules.matchesProject(people, roles.current().nickname(),
                pointGate.heldPoints(ProjectTabScopeRules.ALL_POINTS))) {
            throw ProjectAccountingErrorCode.NOT_FOUND.of();
        }
        return project;
    }

    /** 原始预估入参: 金额与 unknown 互斥; unknown=false 时金额必填; 业务依据必填 */
    public ForecastInput originalInput(ForecastOriginalRequest req) {
        if (req == null) {
            throw ProjectAccountingErrorCode.FORM_INVALID.of();
        }
        return forecastInput(ProjectForecastMapping.kindCode(req.kind()), req.amount(),
                Boolean.TRUE.equals(req.unknown()), req.basis());
    }

    /** 剩余预估调整入参: 金额或 unknown 二选一; 调整依据必填 */
    public ForecastInput remainingInput(ForecastRemainingRequest req) {
        if (req == null) {
            throw ProjectAccountingErrorCode.FORM_INVALID.of();
        }
        return forecastInput(ProjectForecastMapping.kindCode(req.kind()), req.amount(),
                Boolean.TRUE.equals(req.unknown()), req.basis());
    }

    /** 原始预估每项目每类仅可录入一次 (之后只调整剩余预估) */
    public void requireOriginalAbsent(Long projectId, String kind) {
        long count = originalMapper.selectCount(Wrappers.<ForecastOriginalEntity>lambdaQuery()
                .eq(ForecastOriginalEntity::getProjectId, projectId)
                .eq(ForecastOriginalEntity::getKind, kind));
        if (count > 0) {
            throw ProjectAccountingErrorCode.ORIGINAL_LOCKED.of();
        }
    }

    /** 人工确认项入参: item 合法且依据必填 */
    public String confirmItem(AccountingConfirmRequest req) {
        if (req == null) {
            throw ProjectAccountingErrorCode.FORM_INVALID.of();
        }
        String item = ProjectForecastMapping.itemCode(req.item());
        if (item.isEmpty()) {
            throw ProjectAccountingErrorCode.FORM_INVALID.of();
        }
        String basis = OaTexts.trim(req.basis());
        if (basis.isEmpty()) {
            throw ProjectAccountingErrorCode.BASIS_REQUIRED.of();
        }
        return item;
    }

    /** 确认依据文本 (trim 后必填) */
    public String confirmBasis(AccountingConfirmRequest req) {
        String basis = OaTexts.trim(req == null ? null : req.basis());
        if (basis.isEmpty()) {
            throw ProjectAccountingErrorCode.BASIS_REQUIRED.of();
        }
        return basis;
    }

    private ForecastInput forecastInput(String kind, String amountRaw, boolean unknown,
            String basisRaw) {
        if (kind.isEmpty()) {
            throw ProjectAccountingErrorCode.FORM_INVALID.of();
        }
        String basis = requireBasis(basisRaw);
        if (unknown) {
            if (OaTexts.hasText(amountRaw)) {
                throw ProjectAccountingErrorCode.FORM_INVALID.of();
            }
            return new ForecastInput(kind, null, true, basis);
        }
        BigDecimal amount = parseAmount(amountRaw);
        if (amount == null) {
            throw ProjectAccountingErrorCode.FORM_INVALID.of();
        }
        return new ForecastInput(kind, amount, false, basis);
    }

    private static String requireBasis(String raw) {
        String basis = OaTexts.trim(raw);
        if (basis.isEmpty()) {
            throw ProjectAccountingErrorCode.BASIS_REQUIRED.of();
        }
        return basis;
    }

    private static BigDecimal parseAmount(String raw) {
        if (!OaTexts.hasText(raw)) {
            return null;
        }
        BigDecimal value;
        try {
            value = OaTexts.num(OaTexts.trim(raw));
        } catch (NumberFormatException e) {
            // swallow-ok: 非法金额数字统一按入参不合法 (ACC-0001) 拒绝
            return null;
        }
        if (value == null || value.compareTo(BigDecimal.ZERO) < 0) {
            return null;
        }
        return OaMoneyUtils.cents(value);
    }

    /** 查询原预估行 (重算/写后回读辅助; 不存在返回 null) */
    public ForecastOriginalEntity originalOf(Long projectId, String kind) {
        return originalMapper.selectOne(Wrappers.<ForecastOriginalEntity>lambdaQuery()
                .eq(ForecastOriginalEntity::getProjectId, projectId)
                .eq(ForecastOriginalEntity::getKind, kind).last("limit 1"));
    }
}
