package com.jc.oa.hros.payroll.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.dto.PayrollIdRequest;
import com.jc.oa.hros.payroll.dto.PayrollItemSaveRequest;
import com.jc.oa.hros.payroll.dto.PayrollItemView;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.enums.PayrollOpActionEnum;
import com.jc.oa.hros.payroll.enums.PayrollOpModuleEnum;
import com.jc.oa.hros.payroll.factory.PayrollFactory;
import com.jc.oa.hros.payroll.mapper.PayrollItemMapper;
import com.jc.oa.hros.payroll.mapping.PayrollMapping;
import com.jc.oa.hros.payroll.service.support.PayrollItemCalcConfig;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工资项目写服务: 新增/编辑、启停 toggle、删除双守卫。
 * 组名/项目名未删行内唯一 (SAL-1002, 编辑排除自身; DB partial unique 兜底);
 * is_system 与 enabled 只经各自通道改 (save 保留原值, 启停只走 toggle —— 同招聘职位
 * recruiting 纪律); 删除守卫双链: 系统项目禁删 (SAL-1005, 差异②) + 仍被模板列定义引用拒删
 * (SAL-1004, JSONB 包含计数)。
 */
@Service
@RequiredArgsConstructor
public class PayrollItemWriteService {

    private final PayrollItemMapper itemMapper;
    private final PayrollQueryService queryService;
    private final PayrollFactory factory;
    private final PayrollOpLogWriteService opLog;
    private final PayrollItemValidator itemValidator;
    private final PayrollItemRateConfigValidator rateConfigValidator;
    private final PayrollItemHourWageConfigValidator hourWageConfigValidator;
    private final PayrollItemStatConfigValidator statConfigValidator;

    /** 新增/编辑合一: id 空 = 新增 (enabled 走 DB 默认启用); 回显项目行 */
    @Transactional
    public PayrollItemView save(PayrollItemSaveRequest req) {
        Long id = OrgIdUtils.parseOrNull(req.id());
        PayrollItemEntity current = id == null ? null
                : PayrollErrorCode.ITEM_NOT_FOUND.require(queryService.findItemOrNull(id));
        PayrollItemEntity entity = factory.item(req);
        assertNameUnique(entity.getName(), current);
        applyCalcKind(entity, req, current);
        if (current == null) {
            itemMapper.insert(entity);
            opLog.record(PayrollOpModuleEnum.ITEM, PayrollOpActionEnum.CREATE, entity.getName(), OaConstants.EMPTY);
        } else {
            entity.setId(current.getId());
            entity.setSystem(current.getSystem());
            entity.setEnabled(current.getEnabled());
            PayrollZoneSqlSupport.updateById(itemMapper, entity, PayrollItemEntity::getId, PayrollItemEntity::getZone);
            opLog.record(PayrollOpModuleEnum.ITEM, PayrollOpActionEnum.UPDATE, entity.getName(), OaConstants.EMPTY);
        }
        return PayrollMapping.itemView(requireItem(entity.getId()));
    }

    /** 启停翻转 (停用 = 展示位口径, 既有模板快照引用不强制清退; 第二刀算薪取数再收紧) */
    @Transactional
    public PayrollItemView toggle(PayrollIdRequest req) {
        PayrollItemEntity item = PayrollErrorCode.ITEM_NOT_FOUND.require(
                queryService.findItemOrNull(OrgIdUtils.parseOrNull(req.id())));
        item.setEnabled(!Boolean.TRUE.equals(item.getEnabled()));
        PayrollZoneSqlSupport.updateById(itemMapper, item, PayrollItemEntity::getId, PayrollItemEntity::getZone);
        opLog.record(PayrollOpModuleEnum.ITEM,
                Boolean.TRUE.equals(item.getEnabled()) ? PayrollOpActionEnum.ENABLE : PayrollOpActionEnum.DISABLE,
                OaTexts.text(item.getName()), OaConstants.EMPTY);
        return PayrollMapping.itemView(requireItem(item.getId()));
    }

    /** 删除: 系统项目禁删 SAL-1005 → 被模板引用拒删 SAL-1004 → 软删 */
    @Transactional
    public void delete(PayrollIdRequest req) {
        PayrollItemEntity item = PayrollErrorCode.ITEM_NOT_FOUND.require(
                queryService.findItemOrNull(OrgIdUtils.parseOrNull(req.id())));
        if (Boolean.TRUE.equals(item.getSystem())) {
            throw PayrollErrorCode.ITEM_SYSTEM_UNDELETABLE.of(OaTexts.text(item.getName()));
        }
        if (queryService.templatesReferencingItem(item.getId()) > 0) {
            throw PayrollErrorCode.ITEM_REFERENCED_BY_TEMPLATE.of(OaTexts.text(item.getName()));
        }
        PayrollZoneSqlSupport.deleteById(itemMapper, PayrollItemEntity::getId, PayrollItemEntity::getZone, item.getId());
        opLog.record(PayrollOpModuleEnum.ITEM, PayrollOpActionEnum.DELETE, OaTexts.text(item.getName()), OaConstants.EMPTY);
    }

    /** 计算类型 + 项目配置 (组件化刀, 规则闸外置 PayrollItemValidator: 类型可选/系统锁/方向锁/配置绑定;
     *  D 刀续接项目绑定价段 mergePrjConfig —— kind 9 必绑, kind 1 按项目带出成对;
     *  1c 刀 V250 续接计时时薪绑定 (kind 12), 闸在 PayrollItemHourWageConfigValidator (V283 老规则退役后
     *  考勤扣额段已删); V268 链尾续接统计列源项目 (kind 13), 闸在 PayrollItemStatConfigValidator) */
    private void applyCalcKind(PayrollItemEntity entity, PayrollItemSaveRequest req, PayrollItemEntity current) {
        PayrollItemValueKindEnum kind = itemValidator.resolveKind(req.valueKind(), current);
        itemValidator.checkCategory(kind, entity.getCategory());
        entity.setValueKind(kind.code());
        if (kind == PayrollItemValueKindEnum.STAT) {
            // 统计列纯展示, 四布尔恒 false 防双重计入 (结构性杜绝)
            entity.setIncludeGross(false);
            entity.setTaxable(false);
            entity.setIncludeNet(false);
            entity.setIncludeCost(false);
        }
        Long fullAttendanceItemId = OaTexts.hasText(req.fullAttendanceItemId())
                ? factory.requireId(req.fullAttendanceItemId()) : null;
        Long selfId = current == null ? null : current.getId();
        PayrollItemCalcConfig config = statConfigValidator.mergeStatConfig(kind,
                hourWageConfigValidator.merge(kind, rateConfigValidator.merge(kind,
                itemValidator.mergePrjConfig(kind,
                itemValidator.mergeV7Params(kind,
                        itemValidator.requireConfig(kind, selfId,
                                List.copyOf(factory.idSet(req.dayWageBaseItemIds())), fullAttendanceItemId),
                        req.sickPercent(), req.seniorityPerYear(), req.otHourlyWage()),
                        req.projectCode(), req.unitPrices(), req.unitFixed()),
                selfId, req.rateBaseItemId(), req.rate(), req.groupRates()),
                selfId, req.hourWageBaseItemId()),
                selfId, List.copyOf(factory.idSet(req.statSourceItemIds())), req.statOp());
        entity.setCalcConfig(config.write());
        entity.setFixedValueMode(itemValidator.resolveFixedValueMode(kind, req.fixedValueMode(), config, current));
    }

    /** 项目名未删行内唯一, 编辑排除自身 (SAL-1002) */
    private void assertNameUnique(String name, PayrollItemEntity self) {
        if (!OaTexts.hasText(name)) {
            return;
        }
        PayrollItemEntity hit = itemMapper.selectOne(PayrollZoneSqlSupport.query(Wrappers.<PayrollItemEntity>lambdaQuery()
                .eq(PayrollItemEntity::getName, name)
                .ne(self != null, PayrollItemEntity::getId, self == null ? null : self.getId())
                .last(OaConstants.SQL_LIMIT_ONE), PayrollItemEntity::getZone));
        if (hit != null) {
            throw PayrollErrorCode.ITEM_NAME_DUPLICATE.of(name);
        }
    }

    /** 回显取行 (刚写完必在; 查无兜 SAL-1001, 入口防御口径) */
    private PayrollItemEntity requireItem(Long id) {
        return PayrollErrorCode.ITEM_NOT_FOUND.require(queryService.findItemOrNull(id));
    }
}
