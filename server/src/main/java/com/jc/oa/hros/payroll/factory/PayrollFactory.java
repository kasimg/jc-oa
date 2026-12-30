package com.jc.oa.hros.payroll.factory;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.PayrollProps;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.dto.PayrollArchiveSaveRequest;
import com.jc.oa.hros.payroll.dto.PayrollGroupSaveRequest;
import com.jc.oa.hros.payroll.dto.PayrollSettlementSaveRequest;
import com.jc.oa.hros.payroll.dto.PayrollItemSaveRequest;
import com.jc.oa.hros.payroll.dto.PayrollTemplateSaveRequest;
import com.jc.oa.hros.payroll.entity.PayrollArchiveEntity;
import com.jc.oa.hros.payroll.entity.PayrollSettlementEntity;
import com.jc.oa.hros.payroll.entity.PayrollGroupEntity;
import com.jc.oa.hros.payroll.entity.PayrollGroupMonthEntity;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.entity.PayrollMonthlyEntity;
import com.jc.oa.hros.payroll.entity.PayrollTemplateEntity;
import com.jc.oa.hros.payroll.enums.PayrollArchiveSourceEnum;
import com.jc.oa.hros.payroll.enums.PayrollFormalAdjustModeEnum;
import com.jc.oa.hros.payroll.enums.PayrollItemCategoryEnum;
import com.jc.oa.hros.payroll.enums.PayrollItemFixedModeEnum;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import com.jc.oa.hros.payroll.service.support.PayrollFormatGate;
import com.jc.oa.hros.payroll.enums.PayrollMonthlyStatusEnum;
import java.math.BigDecimal;
import lombok.RequiredArgsConstructor;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * 薪酬域写路径实体造行与格式闸单源 (红线 E20: new + set 住 factory/)。
 * 格式闸 (名称/类别枚举/排序与月号值域/id 数字) 在此收口;
 * 名称查重、引用存在性 (模板/员工/他组冲突) 等 DB 闸留在 WriteService (同 AttendanceFactory 分工)。
 * 布尔属性未传回落口径: 「参与应发/参与实发」默认真、「计税/参与成本」默认假 —— 与 V118 列默认一致。
 */
@Component
@RequiredArgsConstructor
public class PayrollFactory {

    private final PayrollProps props;

    /** 工资项目实体 (新增/编辑共用; is_system 恒 false〔差异②, 编辑保留原值由 WriteService 回填〕;
     *  计算类型/项目配置由 WriteService 经 PayrollItemValidator 定, 此处先落固定值占位) */
    public PayrollItemEntity item(PayrollItemSaveRequest req) {
        PayrollItemEntity item = new PayrollItemEntity();
        item.setZone(PayrollZoneHolder.current().code());
        item.setBaseId(PayrollZoneHolder.currentBaseIdOrNull());
        item.setName(requireName(req.name()));
        PayrollItemCategoryEnum category = PayrollErrorCode.ITEM_CATEGORY_INVALID
                .require(PayrollItemCategoryEnum.ofCode(req.category()));
        item.setCategory(category.code());
        item.setSystem(false);
        item.setIncludeGross(req.includeGross() == null || req.includeGross());
        item.setTaxable(Boolean.TRUE.equals(req.taxable()));
        item.setIncludeNet(req.includeNet() == null || req.includeNet());
        item.setIncludeCost(Boolean.TRUE.equals(req.includeCost()));
        item.setSortOrder(requireSort(req.sortOrder()));
        item.setEnabled(true);
        item.setDefaultAmount(requireDefaultAmount(req.defaultAmount()));
        item.setValueKind(PayrollItemValueKindEnum.FIXED_VALUE.code());
        item.setFixedValueMode(PayrollItemFixedModeEnum.BASE.code());
        return item;
    }

    /** 工资表模板实体 (itemIds 去重保序 → JSON 字符串数组; 存在性闸在 WriteService) */
    public PayrollTemplateEntity template(PayrollTemplateSaveRequest req) {
        PayrollTemplateEntity t = new PayrollTemplateEntity();
        t.setZone(PayrollZoneHolder.current().code());
        t.setBaseId(PayrollZoneHolder.currentBaseIdOrNull());
        t.setName(requireName(req.name()));
        List<String> snapshot = new ArrayList<>();
        for (Long id : idSet(req.itemIds())) {
            snapshot.add(String.valueOf(id));
        }
        t.setItemIds(OaJsonb.write(snapshot));
        return t;
    }

    /** 考勤组薪资配置实体 (周期起止未传回落自然月 1..31; 自定义月计薪天数供计时工资月工时) */
    public PayrollGroupEntity group(PayrollGroupSaveRequest req) {
        PayrollGroupEntity g = new PayrollGroupEntity();
        g.setZone(PayrollZoneHolder.current().code());
        g.setBaseId(PayrollZoneHolder.currentBaseIdOrNull());
        g.setAttGroupId(requireId(req.attendanceGroupId()));
        g.setPayDay(requirePeriodDay(req.payDay()));
        g.setPeriodStartDay(req.periodStartDay() == null
                ? PayrollConstants.PERIOD_DAY_MIN : requirePeriodDay(req.periodStartDay()));
        g.setPeriodEndDay(req.periodEndDay() == null
                ? PayrollConstants.PERIOD_DAY_MAX : requirePeriodDay(req.periodEndDay()));
        g.setTemplateId(requireTemplateId(req.templateId()));
        g.setCustomDays(PayrollFormatGate.customDays(req.customDays(), props));
        g.setFormalAdjustMode(PayrollFormatGate.modeGate(req.formalAdjustMode(),
                PayrollFormalAdjustModeEnum.ofCode(req.formalAdjustMode()), 1));
        return g;
    }

    /**
     * 月度计薪单壳行 (生成态: status=待计算; group/template 快照 + 逐列初值快照 JSON 由
     * {@link PayrollCalcSupport#initialItemValues} 生产, 本方法只装配不计算)。
     * 审计列由 MetaObjectHandler 填 (同 member 口径); 合计三列留 DB 默认 0 (未计算态)。
     */
    public PayrollMonthlyEntity monthly(Long employeeId, int statYear, int statMonth,
            Long groupId, Long templateId, String itemValues) {
        PayrollMonthlyEntity m = new PayrollMonthlyEntity();
        m.setZone(PayrollZoneHolder.current().code());
        m.setBaseId(PayrollZoneHolder.currentBaseIdOrNull());
        m.setEmployeeId(employeeId);
        m.setStatYear(statYear);
        m.setStatMonth(statMonth);
        m.setGroupId(groupId);
        m.setTemplateId(templateId);
        m.setStatus(PayrollMonthlyStatusEnum.PENDING.code());
        m.setItemValues(itemValues);
        m.setTaxableAmount(BigDecimal.ZERO);
        m.setGrossAmount(BigDecimal.ZERO);
        m.setTaxAmount(BigDecimal.ZERO);
        m.setNetAmount(BigDecimal.ZERO);
        return m;
    }

    /** 考勤组×月计薪批记录实体 (D20; last_calc_at 只在整批计算成功落库时刷新) */
    public PayrollGroupMonthEntity groupMonth(Long groupId, int statYear, int statMonth,
            LocalDateTime lastCalcAt) {
        PayrollGroupMonthEntity m = new PayrollGroupMonthEntity();
        m.setZone(PayrollZoneHolder.current().code());
        m.setBaseId(PayrollZoneHolder.currentBaseIdOrNull());
        m.setGroupId(groupId);
        m.setStatYear(statYear);
        m.setStatMonth(statMonth);
        m.setLastCalcAt(lastCalcAt);
        m.setSealVersion(0);
        return m;
    }

    /** 档案版本实体 (明细项目存在性/金额闸与唯一性在 WriteService; 明细折 ArchiveItem 形状单源) */
    public PayrollArchiveEntity archive(PayrollArchiveSaveRequest req, Long employeeId, Long templateId,
            List<PayrollCalcSupport.ArchiveItem> items) {
        PayrollArchiveSourceEnum source = PayrollErrorCode.ARCHIVE_SOURCE_INVALID
                .require(PayrollArchiveSourceEnum.ofCode(req.source()));
        PayrollArchiveEntity a = new PayrollArchiveEntity();
        a.setZone(PayrollZoneHolder.current().code());
        a.setBaseId(PayrollZoneHolder.currentBaseIdOrNull());
        a.setEmployeeId(employeeId);
        a.setEnableDate(PayrollFormatGate.requireDate(req.enableDate()));
        a.setTemplateId(templateId);
        a.setItemValues(PayrollCalcSupport.writeArchiveItems(items));
        a.setSource(source.code());
        a.setReason(OaTexts.text(OaTexts.trim(req.reason())));
        a.setRemark(OaTexts.text(OaTexts.trim(req.remark())));
        return a;
    }

    /**
     * 基准表格改格落版实体 (2026-11-27 基准表格刀; 同日覆盖由 WriteService 先删旧版再调本方法):
     * 明细折 {@link PayrollCalcSupport.ArchiveItem} 单源 (允许空明细 —— 清到一格不剩的版本),
     * source/reason 由调用方按「有无既有版本」「改格留痕」给出; remark 恒空 (表格写口不填备注)。
     */
    public PayrollArchiveEntity archiveVersion(Long employeeId, LocalDate enableDate, Long templateId,
            List<PayrollCalcSupport.ArchiveItem> items, int source, String reason) {
        PayrollArchiveEntity a = new PayrollArchiveEntity();
        a.setZone(PayrollZoneHolder.current().code());
        a.setBaseId(PayrollZoneHolder.currentBaseIdOrNull());
        a.setEmployeeId(employeeId);
        a.setEnableDate(enableDate);
        a.setTemplateId(templateId);
        a.setItemValues(PayrollCalcSupport.writeArchiveItems(items));
        a.setSource(source);
        a.setReason(OaTexts.text(OaTexts.trim(reason)));
        a.setRemark(null);
        return a;
    }

    /** 离职结算实体 (结算日≥入职日与唯一性闸在 WriteService) */
    public PayrollSettlementEntity settlement(PayrollSettlementSaveRequest req, Long employeeId) {
        PayrollSettlementEntity e = new PayrollSettlementEntity();
        e.setZone(PayrollZoneHolder.current().code());
        e.setBaseId(PayrollZoneHolder.currentBaseIdOrNull());
        e.setEmployeeId(employeeId);
        e.setSettlementDate(PayrollFormatGate.requireDate(req.settlementDate()));
        e.setLeaveDate(OaTexts.hasText(req.leaveDate()) ? PayrollFormatGate.requireDate(req.leaveDate()) : null);
        // 词面用 MONTHLY_AMOUNT_INVALID 的通用「金额 {} 不合法」句 (枚举名历史遗留, 词面按型分立)
        e.setTotalAmount(PayrollFormatGate.requireMoney(req.totalAmount(), PayrollErrorCode.MONTHLY_AMOUNT_INVALID));
        e.setRemark(OaTexts.text(OaTexts.trim(req.remark())));
        return e;
    }

    /** 项目配置值闸 (V120 补列; 未传折 null —— 新增落 DB 默认 0、编辑 updateById 空列不覆盖
     *  保留原值, 同 enabled 口径; 负数/超列宽 SAL-1007) */
    private BigDecimal requireDefaultAmount(BigDecimal raw) {
        if (raw == null) {
            return null;
        }
        if (raw.signum() < 0 || raw.compareTo(PayrollConstants.AMOUNT_MAX) > 0) {
            throw PayrollErrorCode.ITEM_AMOUNT_INVALID.of(raw.toPlainString(),
                    PayrollConstants.AMOUNT_MAX.toPlainString());
        }
        return raw.setScale(PayrollConstants.MONEY_SCALE, RoundingMode.HALF_UP);
    }

    /** 圈定 id 列表 → 数值集 (去重保序; 非数字 SAL-1010, 存在性由 WriteService 现查) */
    public Set<Long> idSet(List<String> rawIds) {
        Set<Long> ids = new LinkedHashSet<>();
        for (String raw : (rawIds == null ? List.<String>of() : rawIds)) {
            Long id = OrgIdUtils.parseOrNull(raw);
            if (id == null) {
                throw PayrollErrorCode.ID_INVALID.of(OaTexts.text(raw));
            }
            ids.add(id);
        }
        return ids;
    }

    /** 单 id 数字闸 (写侧入口; 非数字/空折 SAL-1010) */
    public Long requireId(String raw) {
        Long id = OrgIdUtils.parseOrNull(raw);
        if (id == null) {
            throw PayrollErrorCode.ID_INVALID.of(OaTexts.text(raw));
        }
        return id;
    }

    /** 项目/模板名归一 (trim; 必填/≤50 字入口防御由请求 @NotBlank/@Size 契约承担 ——
     *  同 AttendanceFactory 组名口径, 此处只收口 trim 语义) */
    private String requireName(String raw) {
        return OaTexts.text(OaTexts.trim(raw));
    }

    private int requireSort(Integer sortOrder) {
        int value = sortOrder == null ? PayrollConstants.SORT_MIN : sortOrder;
        if (value < PayrollConstants.SORT_MIN || value > PayrollConstants.SORT_MAX) {
            throw PayrollErrorCode.ITEM_SORT_INVALID.of(value);
        }
        return value;
    }

    private int requirePeriodDay(Integer day) {
        if (day == null || day < PayrollConstants.PERIOD_DAY_MIN || day > PayrollConstants.PERIOD_DAY_MAX) {
            throw PayrollErrorCode.GROUP_PERIOD_DAY_INVALID.of(OaTexts.text(day));
        }
        return day;
    }

    /** 组挂模板 id: 空/非数字统一 SAL-1022 词面 (存在性 DB 闸在 WriteService) */
    private Long requireTemplateId(String raw) {
        Long id = OrgIdUtils.parseOrNull(raw);
        if (id == null) {
            throw PayrollErrorCode.GROUP_TEMPLATE_UNAVAILABLE.of(OaTexts.text(raw));
        }
        return id;
    }
}
