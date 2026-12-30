package com.jc.oa.common.trail.service;

import com.jc.oa.common.trail.dto.TrailActorInput;
import com.jc.oa.common.trail.dto.TrailChangesInput;
import com.jc.oa.common.trail.dto.TrailSnapshotInput;
import com.jc.oa.common.trail.dto.TrailSourceInput;
import com.jc.oa.common.trail.dto.TrailStatusInput;
import com.jc.oa.common.trail.entity.BizTrailRecordEntity;
import com.jc.oa.common.trail.factory.BizTrailFactory;
import com.jc.oa.common.trail.mapper.BizTrailRecordMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 统一业务留痕写入口 (ticket 02 扩展钩子): 供客户结算/发票/应收/回款/供应商结算/对账等业务域
 * 在各自写服务事务内调用。四类记录与业务变更同事务提交 (默认 REQUIRED 传播加入调用方事务),
 * 关键更正无原因时校验先抛错 → 调用方业务数据随事务回滚且不落成功留痕。
 * 历史只追加: 只 insert, 无 update/delete 入口。
 */
@Service
@RequiredArgsConstructor
@Transactional
public class BizTrailWriteService {

    private final BizTrailRecordMapper mapper;
    private final BizTrailValidator validator;
    private final BizTrailFactory factory;

    /** 原始凭证及识别结果 (一次上传/OCR) */
    public Long recordSource(TrailSourceInput input) {
        TrailActorInput actor = validator.validateSource(input);
        BizTrailRecordEntity row = factory.source(input, actor);
        mapper.insert(row);
        return row.getId();
    }

    /** 字段变更 (含备注; 金额/时间归属/项目归属更正无原因抛 TRL-0001) */
    public Long recordFieldChange(TrailChangesInput input) {
        TrailActorInput actor = validator.validateChanges(input);
        BizTrailRecordEntity row = factory.changes(input, actor);
        mapper.insert(row);
        return row.getId();
    }

    /** 状态流转 (前后状态 + 触发动作 + 来源) */
    public Long recordStatusChange(TrailStatusInput input) {
        TrailActorInput actor = validator.validateStatus(input);
        BizTrailRecordEntity row = factory.status(input, actor);
        mapper.insert(row);
        return row.getId();
    }

    /** 对账确认快照 (确认时单据及版本/关联/依据/金额/差额/结论) */
    public Long recordConfirmSnapshot(TrailSnapshotInput input) {
        TrailActorInput actor = validator.validateSnapshot(input);
        BizTrailRecordEntity row = factory.snapshot(input, actor);
        mapper.insert(row);
        return row.getId();
    }
}
