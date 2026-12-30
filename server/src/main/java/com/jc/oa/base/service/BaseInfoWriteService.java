package com.jc.oa.base.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.base.BaseConstants;
import com.jc.oa.base.dto.BaseOperatingToggleRequest;
import com.jc.oa.base.dto.BaseSaveRequest;
import com.jc.oa.base.dto.BaseStatusRequest;
import com.jc.oa.base.entity.BaseInfoEntity;
import com.jc.oa.base.factory.BaseTaskFactory;
import com.jc.oa.base.mapper.BaseInfoMapper;
import com.jc.oa.base.BaseErrorCode;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.payroll.service.PayrollBaseOperatingWriteService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地档案写服务 (新建/编辑/启停/经营核算开关; 挂点 act:base.edit, V219 默认 admin)。
 *
 * <p>V221 建档简化: 名称必填自有列, 编码留空 = 服务端生成 (BASE-NNN 最大序 +1);
 * 基地优化 A 起挂接组织必填 (BASE-1041), 编辑同样可改挂接并过同一套边界/一对一/挂靠链闸;
 * 编辑不改码 (编码建档后稳定)。</p>
 */
@Service
@RequiredArgsConstructor
public class BaseInfoWriteService {

    private final BaseInfoMapper baseMapper;
    private final BaseInfoValidator validator;
    private final PayrollBaseOperatingWriteService payrollBaseOperatingWriteService;

    /** 新建 (id 空) / 编辑 (改 name/status/remark/dept; code 建档后稳定不随编辑变更) */
    @Transactional
    public long save(BaseSaveRequest req) {
        String name = validator.checkName(OaTexts.trim(req.name()));
        validator.checkStatusValue(req.status());
        if (req.id() == null) {
            return createBase(req, name);
        }
        BaseInfoEntity current = BaseErrorCode.BASE_NOT_FOUND.require(baseMapper.selectById(req.id()));
        Long deptId = req.deptId() == null ? current.getDeptId() : req.deptId();
        validator.checkSave(current.getId(), deptId, current.getCode());
        validator.checkRebind(current, deptId, req.confirmRebind());
        boolean nextOperating = req.operatingEnabled() == null
                ? Boolean.TRUE.equals(current.getOperatingEnabled())
                : req.operatingEnabled();
        if (nextOperating) {
            validator.checkOperatingMutualExclusion(current.getId(), deptId, current.getCode());
        }
        current.setDeptId(deptId);
        current.setName(name);
        current.setStatus(req.status());
        current.setRemark(OaTexts.blankToNull(OaTexts.trim(req.remark())));
        current.setOperatingEnabled(nextOperating);
        baseMapper.updateById(current);
        if (nextOperating) {
            payrollBaseOperatingWriteService.ensureBaseInitialized(current.getId());
        }
        return current.getId();
    }

    private long createBase(BaseSaveRequest req, String name) {
        String provided = OaTexts.blankToNull(OaTexts.trim(req.code()));
        String code = provided == null ? nextCode() : validator.checkCode(provided);
        boolean operatingEnabled = Boolean.TRUE.equals(req.operatingEnabled());
        if (operatingEnabled) {
            validator.checkOperatingMutualExclusion(null, req.deptId(), code);
        } else {
            validator.checkSave(null, req.deptId(), code);
        }
        BaseInfoEntity entity = BaseTaskFactory.base(req.deptId(), name, code, req.status(),
                req.remark(), operatingEnabled);
        baseMapper.insert(entity);
        if (operatingEnabled) {
            payrollBaseOperatingWriteService.ensureBaseInitialized(entity.getId());
        }
        return entity.getId();
    }

    /** 启停 (编辑口也带 status, 此口给列表行内快捷开关) */
    @Transactional
    public void status(BaseStatusRequest req) {
        validator.checkStatusValue(req.status());
        BaseInfoEntity current = BaseErrorCode.BASE_NOT_FOUND.require(baseMapper.selectById(req.id()));
        current.setStatus(req.status());
        baseMapper.updateById(current);
    }

    /** 独立切换「启用基地经营核算」开关（默认关闭；开启前校验一对一边界与三互斥） */
    @Transactional
    public void operatingToggle(BaseOperatingToggleRequest req) {
        BaseInfoEntity current = BaseErrorCode.BASE_NOT_FOUND.require(baseMapper.selectById(req.id()));
        if (Boolean.TRUE.equals(req.operatingEnabled())) {
            validator.checkOperatingMutualExclusion(current.getId(), current.getDeptId(), current.getCode());
        }
        current.setOperatingEnabled(req.operatingEnabled());
        baseMapper.updateById(current);
        if (Boolean.TRUE.equals(req.operatingEnabled())) {
            payrollBaseOperatingWriteService.ensureBaseInitialized(current.getId());
        }
    }

    /** 下一个自动编码: 既有 BASE-数字 编码最大序 +1 (无前驱 = 001; 非本前缀/超 6 位序号不参与) */
    private String nextCode() {
        int max = baseMapper.selectList(Wrappers.<BaseInfoEntity>lambdaQuery()
                        .likeRight(BaseInfoEntity::getCode, BaseConstants.CODE_AUTO_PREFIX)
                        .select(BaseInfoEntity::getCode)).stream()
                .map(BaseInfoEntity::getCode)
                .map(c -> c.substring(BaseConstants.CODE_AUTO_PREFIX.length()))
                .filter(s -> !s.isEmpty() && s.length() <= 6 && s.chars().allMatch(Character::isDigit))
                .mapToInt(Integer::parseInt)
                .max().orElse(0);
        return String.format(BaseConstants.FMT_AUTO_CODE, max + 1);
    }
}
