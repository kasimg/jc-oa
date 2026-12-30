package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveTypeSaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveTypeView;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveTypeEntity;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveTypeMapper;
import com.jc.oa.hros.attendance.mapping.AttendanceLeaveMapping;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 假种字典写服务 (V146): 14 个码位固定 (对齐原站), 本服务只调词面/带薪/余额/单位/
 * 排序/默认/启用属性 —— upsert 语义 (码存在更新, 不存在且合法新增);
 * is_default 全局唯一 (置默认先清旧默认)。
 * 口径: has_balance=false→true 打开后余额从零起算 (流水派生), 不回填历史假单。
 * V200/V208 最小申请单位与规则参数: 传值即改, 空 = 保持原值 (updateById 空列不覆盖; 规则读侧容错解析)。
 */
@Service
@RequiredArgsConstructor
public class AttendanceLeaveTypeWriteService {

    private final AttendanceLeaveTypeMapper leaveTypeMapper;
    private final AttendanceLeaveTypeValidator validator;

    /** upsert: 码值闸 (ATT-1038 族) → 名称唯一 (ATT-1118) → 属性装配 → 默认唯一化 → 落库 → 回显 */
    @Transactional
    public AttendanceLeaveTypeView save(AttendanceLeaveTypeSaveRequest req) {
        Integer code = req.code();
        if (code == null || code < AttendanceConstants.LEAVE_TYPE_MIN
                || code > AttendanceConstants.LEAVE_TYPE_MAX) {
            throw AttendanceErrorCode.BALANCE_TYPE_INVALID.of(code);
        }
        AttendanceLeaveTypeEntity entity = leaveTypeMapper.selectOne(
                Wrappers.<AttendanceLeaveTypeEntity>lambdaQuery()
                        .eq(AttendanceLeaveTypeEntity::getCode, code)
                        .last(OaConstants.SQL_LIMIT_ONE));
        boolean isNew = entity == null;
        if (isNew) {
            entity = new AttendanceLeaveTypeEntity();
            entity.setCode(code);
        }
        entity.setName(OaTexts.text(OaTexts.trim(req.name())));
        validator.requireUniqueName(entity.getName(), code);
        entity.setHasSalary(req.hasSalary() == null || req.hasSalary());
        entity.setHasBalance(Boolean.TRUE.equals(req.hasBalance()));
        entity.setUnit(req.unit() == null ? AttendanceConstants.LEAVE_UNIT_DAY : req.unit());
        entity.setColor(OaTexts.blankToNull(OaTexts.trim(OaTexts.text(req.color()))));
        entity.setSortOrder(req.sortOrder() == null ? 100 : req.sortOrder());
        entity.setIsDefault(Boolean.TRUE.equals(req.isDefault()));
        entity.setEnabled(req.enabled() == null || req.enabled());
        if (req.minMinutes() != null) {
            entity.setMinMinutes(req.minMinutes());
        }
        if (OaTexts.hasText(req.ext())) {
            entity.setExt(OaTexts.trim(req.ext()));
        }
        if (Boolean.TRUE.equals(entity.getIsDefault())) {
            clearDefault(code);
        }
        if (isNew) {
            leaveTypeMapper.insert(entity);
        } else {
            leaveTypeMapper.updateById(entity);
        }
        return AttendanceLeaveMapping.leaveTypeView(entity);
    }

    /** 删除 (软删; 仅白名单码位 + 无引用可删; 码位可再生) */
    @Transactional
    public void delete(Integer code) {
        AttendanceLeaveTypeEntity row = AttendanceErrorCode.LEAVE_TYPE_ROW_NOT_FOUND.require(
                leaveTypeMapper.selectOne(Wrappers.<AttendanceLeaveTypeEntity>lambdaQuery()
                        .eq(AttendanceLeaveTypeEntity::getCode, code)
                        .last(OaConstants.SQL_LIMIT_ONE)));
        validator.requireDeletable(row);
        leaveTypeMapper.deleteById(row.getId());
    }

    /** 旧默认清位 (排除本次码) */
    private void clearDefault(Integer excludeCode) {
        leaveTypeMapper.selectList(Wrappers.<AttendanceLeaveTypeEntity>lambdaQuery()
                        .eq(AttendanceLeaveTypeEntity::getIsDefault, true)
                        .ne(AttendanceLeaveTypeEntity::getCode, excludeCode))
                .forEach(row -> {
                    row.setIsDefault(false);
                    leaveTypeMapper.updateById(row);
                });
    }
}
