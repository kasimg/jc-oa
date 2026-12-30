package com.jc.oa.hros.payroll.service;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.dto.PayrollGroupDetailView;
import com.jc.oa.hros.payroll.dto.PayrollGroupSaveRequest;
import com.jc.oa.hros.payroll.entity.PayrollGroupEntity;
import com.jc.oa.hros.payroll.enums.PayrollOpActionEnum;
import com.jc.oa.hros.payroll.enums.PayrollOpModuleEnum;
import com.jc.oa.hros.payroll.factory.PayrollFactory;
import com.jc.oa.hros.payroll.mapper.PayrollGroupMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 考勤组薪资配置写服务 (V291 合组刀 D1/D2/D4): 只留 save, 按 attendanceGroupId upsert
 * —— 该考勤组还没有配置则新增, 已有则编辑; 无改绑、无启停、无删除 (考勤组删除规则归考勤侧)。
 * 闸: 考勤组未删存在 (SAL-1026) + 模板未删 (SAL-1022) 外置 {@link PayrollGroupSaveValidator};
 * 组名/启用位取绑定考勤组, 配置行不再自持。
 */
@Service
@RequiredArgsConstructor
public class PayrollGroupWriteService {

    private final PayrollGroupMapper groupMapper;
    private final PayrollQueryService queryService;
    private final PayrollFactory factory;
    private final PayrollGroupSaveValidator saveValidator;
    private final PayrollOpLogWriteService opLog;

    /** 按考勤组 upsert 薪资配置; 回显配置详情 (含绑定考勤组成员) */
    @Transactional
    public PayrollGroupDetailView save(PayrollGroupSaveRequest req) {
        PayrollGroupEntity entity = factory.group(req);
        PayrollGroupEntity current = queryService.findGroupByAttendanceGroupId(entity.getAttGroupId());
        saveValidator.assertAttendanceGroupExists(entity.getAttGroupId());
        saveValidator.assertTemplateUsable(entity.getTemplateId());
        if (current == null) {
            groupMapper.insert(entity);
            recordOp(PayrollOpActionEnum.CREATE, entity.getId());
        } else {
            entity.setId(current.getId());
            PayrollZoneSqlSupport.updateById(groupMapper, entity, PayrollGroupEntity::getId, PayrollGroupEntity::getZone);
            recordOp(PayrollOpActionEnum.UPDATE, entity.getId());
        }
        return queryService.groupDetail(entity.getId(), null);
    }

    /** 操作记录对象名 = 绑定考勤组名 (配置行 id 对位投影, 缺失折空串) */
    private void recordOp(PayrollOpActionEnum action, Long id) {
        opLog.record(PayrollOpModuleEnum.GROUP, action,
                OaTexts.text(queryService.attGroupNameOf(id)), OaConstants.EMPTY);
    }
}
