package com.jc.oa.accounting.factory;

import com.jc.oa.accounting.entity.AccountingConfirmEntity;
import com.jc.oa.accounting.entity.AccountingSnapshotEntity;
import com.jc.oa.accounting.entity.ForecastAdjustmentEntity;
import com.jc.oa.accounting.entity.ForecastOriginalEntity;
import com.jc.oa.accounting.service.ProjectForecastValidator;
import com.jc.oa.common.security.ActorUtils;
import org.springframework.stereotype.Component;

/** 预估/确认/重算快照实体造行单点 (操作人显示名快照取会话昵称; 审计列由 MP 填充). */
@Component
public class ProjectForecastFactory {

    public ForecastOriginalEntity original(Long projectId, ProjectForecastValidator.ForecastInput in) {
        ForecastOriginalEntity row = new ForecastOriginalEntity();
        row.setProjectId(projectId);
        row.setKind(in.kind());
        row.setAmount(in.amount());
        row.setUnknown(in.unknown());
        row.setBasis(in.basis());
        row.setOperatorName(ActorUtils.nicknameOrSystem());
        return row;
    }

    public ForecastAdjustmentEntity adjustment(Long projectId, ProjectForecastValidator.ForecastInput in) {
        ForecastAdjustmentEntity row = new ForecastAdjustmentEntity();
        row.setProjectId(projectId);
        row.setKind(in.kind());
        row.setAmount(in.amount());
        row.setUnknown(in.unknown());
        row.setBasis(in.basis());
        row.setOperatorName(ActorUtils.nicknameOrSystem());
        return row;
    }

    public AccountingConfirmEntity confirm(Long projectId, String item, String basis) {
        AccountingConfirmEntity row = new AccountingConfirmEntity();
        row.setProjectId(projectId);
        row.setItem(item);
        row.setBasis(basis);
        row.setOperatorName(ActorUtils.nicknameOrSystem());
        return row;
    }

    public AccountingSnapshotEntity snapshot(Long projectId, String resultJson, String state) {
        AccountingSnapshotEntity row = new AccountingSnapshotEntity();
        row.setProjectId(projectId);
        row.setResultJson(resultJson);
        row.setAccountingState(state);
        return row;
    }
}
