package com.jc.oa.report.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.report.ReportConstants;
import com.jc.oa.report.dto.WorkReportWhitelistCandidateView;
import com.jc.oa.report.dto.WorkReportWhitelistRowView;
import com.jc.oa.report.entity.WorkReportWhitelistEntity;
import com.jc.oa.report.mapper.ReportEmployeeRefMapper;
import com.jc.oa.report.mapper.WorkReportWhitelistMapper;
import com.jc.oa.report.mapping.ReportMapping;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工作汇报管理面读服务: 白名单列表/候选员工。
 * 管理点闸在 {@link WorkReportAdminValidator} 内做 (读键只管键发不发)。
 * 部门汇报范围配置随角色权限 (system 域角色载体) 保存, 不在此域管理面.
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class WorkReportAdminQueryService {

    private final WorkReportAdminValidator validator;
    private final WorkReportWhitelistMapper whitelistMapper;
    private final ReportEmployeeRefMapper employeeRefMapper;

    /** 白名单列表 (最近加入在前) */
    public List<WorkReportWhitelistRowView> whitelistRows() {
        validator.assertWhitelistAllowed();
        return whitelistMapper.selectList(Wrappers.<WorkReportWhitelistEntity>lambdaQuery()
                        .orderByDesc(WorkReportWhitelistEntity::getCreatedAt)
                        .orderByDesc(WorkReportWhitelistEntity::getId))
                .stream().map(ReportMapping::whitelistRow).toList();
    }

    /** 白名单候选: 在职员工关键字搜索 (已在白名单者排除) */
    public List<WorkReportWhitelistCandidateView> whitelistCandidates(String keyword) {
        validator.assertWhitelistAllowed();
        Set<Long> existing = new HashSet<>();
        for (WorkReportWhitelistEntity row : whitelistMapper.selectList(
                Wrappers.<WorkReportWhitelistEntity>lambdaQuery())) {
            existing.add(row.getEmployeeId());
        }
        return employeeRefMapper.whitelistCandidates(likePattern(keyword),
                        ReportConstants.CANDIDATE_LIMIT)
                .stream().filter(row -> !existing.contains(row.employeeId()))
                .map(ReportMapping::whitelistCandidate).toList();
    }

    /** 关键字 → ilike 模式 (空关键字 = %% 匹配全部在职候选) */
    private static String likePattern(String keyword) {
        return "%" + OaTexts.trim(keyword) + "%";
    }
}