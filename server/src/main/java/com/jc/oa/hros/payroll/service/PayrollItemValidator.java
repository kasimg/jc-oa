package com.jc.oa.hros.payroll.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.PayrollEngineConstants;
import com.jc.oa.hros.payroll.PayrollEngineErrorCode;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.dto.PayrollItemSaveRequest;
import com.jc.oa.hros.payroll.enums.PayrollItemCategoryEnum;
import com.jc.oa.hros.payroll.enums.PayrollItemFixedModeEnum;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum.ConfigSlot;
import com.jc.oa.hros.payroll.mapper.PayrollTaskRefMapper;
import com.jc.oa.hros.payroll.service.support.PayrollItemCalcConfig;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

/**
 * 工资项目计算类型规则闸 (红线 I-24 多行规则外置; 2026-11-09 组件化刀, 仿审批控件服务端校验):
 * 类型可选 (SAL-1114) / 系统项目类型锁 (SAL-1115) / 方向锁 (SAL-1116) / 项目配置 (SAL-1117) /
 * 模板同一引擎类型至多一列 (SAL-1118)。错误出口全走 PayrollEngineErrorCode。
 * D 刀扩项目绑定价闸 (V234): kind 9 超量绩效必绑项目 + 单位单价表; kind 1 按项目带出 (可选,
 * 两件套成对) —— 编号反查内部序号、单位/金额逐行值域、同单位拒重。
 */
@Component
@RequiredArgsConstructor
public class PayrollItemValidator {

    private final PayrollQueryService queryService;
    private final PayrollTaskRefMapper taskRefMapper;

    /**
     * 解析保存后的计算类型: 未传 = 编辑保留原值 / 新增固定值; 系统项目只许原值;
     * 自建只许能力表 selfCreatable。
     */
    public PayrollItemValueKindEnum resolveKind(Integer raw, PayrollItemEntity current) {
        PayrollItemValueKindEnum currentKind = current == null ? null
                : PayrollItemValueKindEnum.ofCode(current.getValueKind());
        if (raw == null) {
            return currentKind == null ? PayrollItemValueKindEnum.FIXED_VALUE : currentKind;
        }
        PayrollItemValueKindEnum kind = PayrollItemValueKindEnum.ofCode(raw);
        if (current != null && Boolean.TRUE.equals(current.getSystem())) {
            if (kind != currentKind) {
                throw PayrollEngineErrorCode.ITEM_KIND_LOCKED.of(OaTexts.text(current.getName()));
            }
            return currentKind;
        }
        if (kind == null || !kind.selfCreatable()) {
            throw PayrollEngineErrorCode.ITEM_KIND_INVALID.of(OaTexts.text(raw));
        }
        return kind;
    }

    /** 解析固定值分类 (V281 D13/D32/D39): 非固定值恒基准值; 未传 = 编辑保留/新增基准值; 非码值 SAL-1127; prjFixed 不许每月手填 (SAL-1123) */
    public int resolveFixedValueMode(PayrollItemValueKindEnum kind, Integer rawMode, PayrollItemCalcConfig config, PayrollItemEntity current) {
        if (kind != PayrollItemValueKindEnum.FIXED_VALUE) {
            return PayrollItemFixedModeEnum.BASE.code();
        }
        if (rawMode == null) {
            return current != null && current.getFixedValueMode() != null
                    ? current.getFixedValueMode() : PayrollItemFixedModeEnum.BASE.code();
        }
        PayrollItemFixedModeEnum mode = PayrollItemFixedModeEnum.ofCode(rawMode);
        if (mode == null) {
            throw PayrollEngineErrorCode.ITEM_FIXED_MODE_CODE_INVALID.of(OaTexts.text(rawMode));
        }
        if (mode == PayrollItemFixedModeEnum.MONTHLY && config.hasPrjFixed()) {
            throw PayrollEngineErrorCode.ITEM_FIXED_MODE_INVALID.of(OaTexts.text(current == null ? null : current.getName()));
        }
        return mode.code();
    }

    /** 方向锁: 类型锁定了应发/扣项时, 项目类别须一致 */
    public void checkCategory(PayrollItemValueKindEnum kind, Integer category) {
        PayrollItemCategoryEnum locked = kind.lockedCategory();
        if (locked != null && (category == null || category != locked.code())) {
            throw PayrollEngineErrorCode.ITEM_CATEGORY_LOCKED.of(kind.text(), locked.text());
        }
    }

    /**
     * 项目配置闸 (按类型配置位): 日工资基数项须至少一个、全勤奖项须选一个; 绑定的项目须为未删、
     * 启用、固定值的应发项目且不是本项目。无配置位的类型配置清空。返回落库配置。
     */
    public PayrollItemCalcConfig requireConfig(PayrollItemValueKindEnum kind, Long selfId,
            List<Long> baseItemIds, Long fullAttendanceItemId) {
        if (kind.config() == ConfigSlot.DAY_WAGE_BASE) {
            if (CollectionUtils.isEmpty(baseItemIds)) {
                throw PayrollEngineErrorCode.ITEM_CONFIG_INVALID.of(PayrollEngineConstants.CONFIG_NEED_BASE);
            }
            baseItemIds.forEach(id -> checkBindable(id, selfId));
            return new PayrollItemCalcConfig(baseItemIds, null);
        }
        if (kind.config() == ConfigSlot.FULL_ATTENDANCE) {
            if (fullAttendanceItemId == null) {
                throw PayrollEngineErrorCode.ITEM_CONFIG_INVALID.of(PayrollEngineConstants.CONFIG_NEED_FULL);
            }
            checkBindable(fullAttendanceItemId, selfId);
            return new PayrollItemCalcConfig(List.of(), fullAttendanceItemId);
        }
        return PayrollItemCalcConfig.EMPTY;
    }

    /**
     * v7 参数闸 (B 刀 V231 配置下沉, R4 参数随项目走): 按类型收对应参数填进 calc_config ——
     * 病假扣除收 sickPercent [0,1] / 工龄工资收 seniorityPerYear / 加班补助收 otHourlyWage
     * [0, 列宽] (原 V228 企业设置 DB CHECK 口径, 错误出口并 SAL-1117); 空 = 未配置, 引擎回落
     * V7 缺省 (PayrollItemCalcConfig *OrDefault 单源)。非本类型参数忽略 (类型不符传了不生效)。
     */
    public PayrollItemCalcConfig mergeV7Params(PayrollItemValueKindEnum kind, PayrollItemCalcConfig slotConfig,
            String sickPercent, String seniorityPerYear, String otHourlyWage) {
        BigDecimal sick = kind == PayrollItemValueKindEnum.SICK_LEAVE ? percentParam(sickPercent) : null;
        BigDecimal seniority = kind == PayrollItemValueKindEnum.SENIORITY
                ? moneyParam(seniorityPerYear, PayrollEngineConstants.CONFIG_LABEL_SENIORITY) : null;
        BigDecimal overtime = kind == PayrollItemValueKindEnum.OVERTIME
                ? moneyParam(otHourlyWage, PayrollEngineConstants.CONFIG_LABEL_OT_WAGE) : null;
        return new PayrollItemCalcConfig(slotConfig.dayWageBaseItemIds(), slotConfig.fullAttendanceItemId(),
                sick, seniority, overtime);
    }

    /** 病假比例串 → [0,1] 内 4 位小数 (空折 null; 脏串/越界 SAL-1117 人话) */
    private static BigDecimal percentParam(String raw) {
        BigDecimal value = parseParam(raw);
        if (value == null) {
            return null;
        }
        if (value.signum() < 0 || value.compareTo(BigDecimal.ONE) > 0) {
            throw PayrollEngineErrorCode.ITEM_CONFIG_INVALID.of(
                    String.format(PayrollEngineConstants.CONFIG_BAD_PERCENT, value.toPlainString()));
        }
        return value.setScale(4, RoundingMode.HALF_UP);
    }

    /** 金额串 → [0, 列宽] 内 2 位小数 (空折 null; 脏串/越界 SAL-1117 人话) */
    private static BigDecimal moneyParam(String raw, String label) {
        BigDecimal value = parseParam(raw);
        if (value == null) {
            return null;
        }
        if (value.signum() < 0 || value.compareTo(PayrollConstants.AMOUNT_MAX) > 0) {
            throw PayrollEngineErrorCode.ITEM_CONFIG_INVALID.of(String.format(
                    PayrollEngineConstants.CONFIG_BAD_PARAM, label, value.toPlainString(),
                    PayrollConstants.AMOUNT_MAX.toPlainString()));
        }
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    /** 参数串解析 (空白折 null; 脏串 SAL-1117 人话, 不裸抛 NumberFormatException) */
    private static BigDecimal parseParam(String raw) {
        if (!OaTexts.hasText(raw)) {
            return null;
        }
        try {
            return new BigDecimal(OaTexts.trim(raw));
        } catch (NumberFormatException e) {
            throw PayrollEngineErrorCode.ITEM_CONFIG_INVALID.of(raw);
        }
    }

    /**
     * 项目绑定价闸 (D 刀 V234, R4 参数随项目走): 按类型收对应绑定价段填进 calc_config ——
     * kind 9 超量绩效: projectCode + unitPrices 必填 (单位清单 = 该项目计价配置, 前端动态带出,
     * 服务端只闸行完整性); kind 1: projectCode 与 unitFixed 两件套成对才按「按项目带出」生效。
     * 非本类型的段忽略 (传了不生效, 同 mergeV7Params 口径)。编号反查内部序号 (BaseTaskSaveRequest
     * 先例), 查无 SAL-1117。
     */
    public PayrollItemCalcConfig mergePrjConfig(PayrollItemValueKindEnum kind, PayrollItemCalcConfig slotConfig,
            String projectCode, List<PayrollItemSaveRequest.UnitPriceParam> unitPrices,
            List<PayrollItemSaveRequest.UnitFixedParam> unitFixed) {
        if (kind == PayrollItemValueKindEnum.OVER_QTY) {
            return overQtyConfig(slotConfig, projectCode, unitPrices);
        }
        if (kind == PayrollItemValueKindEnum.FIXED_VALUE
                && (OaTexts.hasText(projectCode) || !CollectionUtils.isEmpty(unitFixed))) {
            return prjFixedConfig(slotConfig, projectCode, unitFixed);
        }
        return slotConfig;
    }

    /** kind 9 绑定价: 项目必选 + 单价表逐行闸 → 落 projectId(内部序号)/projectCode(回显快照) */
    private PayrollItemCalcConfig overQtyConfig(PayrollItemCalcConfig slotConfig, String projectCode,
            List<PayrollItemSaveRequest.UnitPriceParam> unitPrices) {
        if (!OaTexts.hasText(projectCode)) {
            throw PayrollEngineErrorCode.ITEM_CONFIG_INVALID.of(PayrollEngineConstants.CONFIG_OVER_NEED_PROJECT);
        }
        if (CollectionUtils.isEmpty(unitPrices)) {
            throw PayrollEngineErrorCode.ITEM_CONFIG_INVALID.of(PayrollEngineConstants.CONFIG_OVER_NEED_PRICE);
        }
        Long projectId = resolveProject(projectCode);
        List<PayrollItemCalcConfig.UnitPrice> prices = new ArrayList<>();
        Set<String> units = new LinkedHashSet<>();
        for (PayrollItemSaveRequest.UnitPriceParam row : unitPrices) {
            prices.add(new PayrollItemCalcConfig.UnitPrice(requireUnit(row, units),
                    moneyParam(row.price(), unitLabel(row, PayrollEngineConstants.CONFIG_LABEL_UNIT_PRICE))));
        }
        return withPrj(slotConfig, projectId, projectCode, prices, List.of());
    }

    /** kind 1 按项目带出: 两件套成对闸 (缺一件 = SAL-1117) → 落 unitFixed */
    private PayrollItemCalcConfig prjFixedConfig(PayrollItemCalcConfig slotConfig, String projectCode,
            List<PayrollItemSaveRequest.UnitFixedParam> unitFixed) {
        if (!OaTexts.hasText(projectCode) || CollectionUtils.isEmpty(unitFixed)) {
            throw PayrollEngineErrorCode.ITEM_CONFIG_INVALID.of(PayrollEngineConstants.CONFIG_FIXED_NEED_BOTH);
        }
        Long projectId = resolveProject(projectCode);
        List<PayrollItemCalcConfig.UnitFixed> amounts = new ArrayList<>();
        Set<String> units = new LinkedHashSet<>();
        for (PayrollItemSaveRequest.UnitFixedParam row : unitFixed) {
            amounts.add(new PayrollItemCalcConfig.UnitFixed(requireUnit(row, units),
                    moneyParam(row.amount(), unitLabel(row, PayrollEngineConstants.CONFIG_LABEL_UNIT_FIXED))));
        }
        return withPrj(slotConfig, projectId, projectCode, List.of(), amounts);
    }

    /** 行单位闸 (空白拒 + 同单位拒重) */
    private static String requireUnit(Object row, Set<String> units) {
        String unit = row instanceof PayrollItemSaveRequest.UnitPriceParam p
                ? OaTexts.trim(OaTexts.text(p.unit()))
                : OaTexts.trim(OaTexts.text(((PayrollItemSaveRequest.UnitFixedParam) row).unit()));
        if (!OaTexts.hasText(unit)) {
            throw PayrollEngineErrorCode.ITEM_CONFIG_INVALID.of(PayrollEngineConstants.CONFIG_BLANK_UNIT);
        }
        if (!units.add(unit)) {
            throw PayrollEngineErrorCode.ITEM_CONFIG_INVALID.of(
                    String.format(PayrollEngineConstants.CONFIG_DUP_UNIT, unit));
        }
        return unit;
    }

    /** 行金额串词面 (单位名进 label, 越界 SAL-1117 带单位名) */
    private static String unitLabel(Object row, String pattern) {
        String unit = row instanceof PayrollItemSaveRequest.UnitPriceParam p
                ? OaTexts.text(p.unit()) : OaTexts.text(((PayrollItemSaveRequest.UnitFixedParam) row).unit());
        return String.format(pattern, OaTexts.text(unit));
    }

    /** 编号 → 内部序号 (查无 SAL-1117; 跨域只读走消费域 RefMapper, 19b) */
    private Long resolveProject(String projectCode) {
        Long projectId = taskRefMapper.findProjectIdByCode(OaTexts.trim(OaTexts.text(projectCode)));
        if (projectId == null) {
            throw PayrollEngineErrorCode.ITEM_CONFIG_INVALID.of(
                    String.format(PayrollEngineConstants.CONFIG_BAD_PROJECT, OaTexts.text(projectCode)));
        }
        return projectId;
    }

    private static PayrollItemCalcConfig withPrj(PayrollItemCalcConfig slot, Long projectId, String projectCode,
            List<PayrollItemCalcConfig.UnitPrice> unitPrices, List<PayrollItemCalcConfig.UnitFixed> unitFixed) {
        return new PayrollItemCalcConfig(slot.dayWageBaseItemIds(), slot.fullAttendanceItemId(),
                slot.sickPercent(), slot.seniorityPerYear(), slot.otHourlyWage(),
                projectId, projectCode, unitPrices, unitFixed);
    }

    /** 模板同一引擎类型至多一列 (固定值不限; 防同算法重复记账) —— 模板保存 + 生成展开两处共用。
     *  比例×基数 (RATE_BASE) 例外: 一险种一列, 模板里天然多列; 统计(合计) (STAT) 同理:
     *  补贴合计/扣款合计天然多列。 */
    public void checkUniqueEngineKinds(List<PayrollItemEntity> items) {
        Map<PayrollItemValueKindEnum, List<String>> byKind = new LinkedHashMap<>();
        for (PayrollItemEntity item : items) {
            PayrollItemValueKindEnum kind = PayrollItemValueKindEnum.ofCode(item.getValueKind());
            if (kind != null && kind.computed() && kind != PayrollItemValueKindEnum.RATE_BASE
                    && kind != PayrollItemValueKindEnum.STAT) {
                byKind.computeIfAbsent(kind, k -> new ArrayList<>()).add(OaTexts.text(item.getName()));
            }
        }
        for (Map.Entry<PayrollItemValueKindEnum, List<String>> entry : byKind.entrySet()) {
            if (entry.getValue().size() > 1) {
                throw PayrollEngineErrorCode.TEMPLATE_KIND_DUPLICATE.of(entry.getKey().text(),
                        String.join(PayrollEngineConstants.LIST_JOIN, entry.getValue()));
            }
        }
    }

    /** 可绑定项目: 未删 + 启用 + 固定值 + 应发 + 非本项目 (同域校验件共用) */
    void checkBindable(Long itemId, Long selfId) {
        PayrollItemEntity bound = itemId == null ? null : queryService.findItemOrNull(itemId);
        boolean ok = bound != null && !bound.getId().equals(selfId)
                && Boolean.TRUE.equals(bound.getEnabled())
                && PayrollItemValueKindEnum.FIXED_VALUE.code() == kindCode(bound)
                && bound.getCategory() != null && bound.getCategory() == PayrollItemCategoryEnum.GROSS.code();
        if (!ok) {
            throw PayrollEngineErrorCode.ITEM_CONFIG_INVALID.of(String.format(
                    PayrollEngineConstants.CONFIG_BAD_BIND, bound == null ? OaTexts.text(itemId) : bound.getName()));
        }
    }

    private static int kindCode(PayrollItemEntity item) {
        return item.getValueKind() == null ? PayrollItemValueKindEnum.FIXED_VALUE.code() : item.getValueKind();
    }
}
