package com.jc.oa.settle.service;

import com.jc.oa.settle.dto.SettleBizReturnBatchView;
import com.jc.oa.settle.dto.SettleBizReturnPreviewView;
import com.jc.oa.settle.dto.SettleBizReturnRequest;
import com.jc.oa.settle.service.SettleBizReturnSupport.Group;
import com.jc.oa.settle.service.SettleBizReturnSupport.Resolution;
import com.jc.oa.settle.service.SettleBizReturnValidator.Input;
import com.jc.oa.settle.service.SettleBizReturnWriteService.Outcome;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 商务退回核心服务 (OA 与 AI 网关共用单源): 预检零副作用; 批量执行按 BT 单元逐批独立事务、
 * 部分成功。权限点闸在控制器/AI 层, 项目商务负责人行级资格在本服务内判。
 */
@Service
@RequiredArgsConstructor
public class SettleBizReturnService {

    private final SettleBizReturnValidator validator;
    private final SettleBizReturnSupport support;
    private final SettleBizReturnWriteService writeService;
    private final SettleBizReturnViewSupport viewBuilder;

    /** 预检: 只读不落库不发通知; requireSnapshots=false (OA 可选快照) */
    @Transactional(readOnly = true)
    public SettleBizReturnPreviewView preview(SettleBizReturnRequest req) {
        Input input = validator.normalize(req, false);
        Resolution resolution = support.resolve(input);
        return viewBuilder.preview(resolution, input);
    }

    /** 批量执行: requireSnapshots=true 时每张须带状态版本快照 (AI 网关强制) */
    public SettleBizReturnBatchView execute(SettleBizReturnRequest req, boolean requireSnapshots) {
        Input input = validator.normalize(req, requireSnapshots);
        Resolution resolution = support.resolve(input);
        List<Outcome> outcomes = new ArrayList<>();
        for (Group group : resolution.groups()) {
            outcomes.add(writeService.executeUnit(group, input));
        }
        return viewBuilder.batch(outcomes, resolution.missing(), input);
    }
}
