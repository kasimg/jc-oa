package com.jc.oa.report.service;

import com.jc.oa.report.ReportErrorCode;
import com.jc.oa.report.mapper.ReportUserRefMapper;
import com.jc.oa.report.service.WorkReportQueryService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * 工作汇报域校验器 (红线 24: 多行规则判断外置, service 只留「取行 + 委托校验 + 业务动作」;
 * 查库经域内 QueryService, ArchUnit 分层 Validator 不直注 mapper —— AssetValidator 同款)。
 * 规则在此: 汇报对象可用性 (在册绑定 + 账号启用, 可用集单源 = ReportUserRefMapper.people,
 * 无档案/离职/停用同拒)。
 * 窗口规则不需要校验 —— 提交端点不收日期参数, 周期由服务端解析, 交错周期暗道不存在。
 */
@Component
@RequiredArgsConstructor
public class WorkReportValidator {

    private final WorkReportQueryService queryService;

    /**
     * 汇报对象可用性闸: 逐个校验在可用集内 (未删启用账号 + 绑定在册员工), 返回人员行列表
     * (快照与通知同源); 任一不可用整单拒 (REPORT-1005), 不发半批。
     */
    public List<ReportUserRefMapper.PersonRow> checkReceivers(List<Long> receiverIds) {
        List<ReportUserRefMapper.PersonRow> people = queryService.people(receiverIds);
        Map<Long, ReportUserRefMapper.PersonRow> byId = people.stream()
                .collect(Collectors.toMap(ReportUserRefMapper.PersonRow::userId, row -> row));
        for (Long id : receiverIds) {
            if (!byId.containsKey(id)) {
                throw ReportErrorCode.RECEIVER_UNAVAILABLE.of();
            }
        }
        return people;
    }
}
