package com.jc.oa.hros.payroll.mapping;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.dto.PayrollArchiveReadResult;
import com.jc.oa.hros.payroll.dto.PayrollArchiveRowView;
import com.jc.oa.hros.payroll.dto.PayrollGroupOptionView;
import com.jc.oa.hros.payroll.dto.PayrollGroupView;
import com.jc.oa.hros.payroll.dto.PayrollItemView;
import com.jc.oa.hros.payroll.dto.PayrollMemberView;
import com.jc.oa.hros.payroll.dto.PayrollOpLogRowView;
import com.jc.oa.hros.payroll.dto.PayrollSettlementsReadResult;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyBreakdownView;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyColumnView;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyDetailView;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyRowView;
import com.jc.oa.hros.payroll.dto.PayrollSelfMonthlyColumnView;
import com.jc.oa.hros.payroll.dto.PayrollSelfMonthlyView;
import com.jc.oa.hros.payroll.dto.PayrollTemplateView;
import com.jc.oa.hros.payroll.entity.PayrollArchiveEntity;
import com.jc.oa.hros.payroll.entity.PayrollSettlementEntity;
import com.jc.oa.hros.payroll.entity.PayrollGroupEntity;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.entity.PayrollMonthlyEntity;
import com.jc.oa.hros.payroll.entity.PayrollOpLogEntity;
import com.jc.oa.hros.payroll.entity.PayrollTemplateEntity;
import com.jc.oa.hros.payroll.enums.PayrollArchiveSourceEnum;
import com.jc.oa.hros.payroll.enums.PayrollFormalAdjustModeEnum;
import com.jc.oa.hros.payroll.enums.PayrollItemCategoryEnum;
import com.jc.oa.hros.payroll.enums.PayrollItemFixedModeEnum;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.enums.PayrollMonthlyStatusEnum;
import com.jc.oa.hros.payroll.enums.PayrollOpActionEnum;
import com.jc.oa.hros.payroll.enums.PayrollOpModuleEnum;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.Column;
import com.jc.oa.hros.payroll.service.support.PayrollItemCalcConfig;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 薪酬域读映射单源 (红线 E20: 纯函数单向 entity→view, 跨表反查参数化传入)。
 * 模板名/人名/组名由调用方从维表映射带入, 缺失折空串 (同 AttendanceMapping 口径);
 * 视图列恒 string 词面口径 (createdAt 出 yyyy-MM-dd HH:mm:ss)。
 */
public final class PayrollMapping {

    private PayrollMapping() {
    }

    /** 工资项目行视图 (项目配置 JSONB 脏数据走 OaJsonb 严格口径抛程序性错误, 不吞) */
    public static PayrollItemView itemView(PayrollItemEntity item) {
        PayrollItemCalcConfig config = PayrollItemCalcConfig.read(item.getCalcConfig());
        return new PayrollItemView(item.getId(), OaTexts.text(item.getName()), item.getCategory(),
                PayrollItemCategoryEnum.textOf(item.getCategory()),
                Boolean.TRUE.equals(item.getSystem()), Boolean.TRUE.equals(item.getIncludeGross()),
                Boolean.TRUE.equals(item.getTaxable()), Boolean.TRUE.equals(item.getIncludeNet()),
                Boolean.TRUE.equals(item.getIncludeCost()), item.getSortOrder(),
                Boolean.TRUE.equals(item.getEnabled()), item.getDefaultAmount(),
                item.getValueKind(), PayrollItemValueKindEnum.textOf(item.getValueKind()),
                config.dayWageBaseItemIds(), config.fullAttendanceItemId(),
                config.projectCode(),
                config.unitPrices().stream().map(u -> new PayrollItemView.UnitPriceView(u.unit(), u.price())).toList(),
                config.unitFixed().stream().map(u -> new PayrollItemView.UnitFixedView(u.unit(), u.amount())).toList(),
                config.rateBaseItemId(), config.rate(),
                config.groupRates().stream()
                        .map(g -> new PayrollItemView.GroupRateView(g.groupId(), g.rate())).toList(),
                config.hourWageBaseItemId(), config.statSourceItemIds(), config.statOp(),
                item.getFixedValueMode(), PayrollItemFixedModeEnum.textOf(item.getFixedValueMode()));
    }

    /** 模板行视图 (itemIds 脏 JSON 由 OaJsonb 严格口径抛程序性错误, 展示位不吞) */
    public static PayrollTemplateView templateView(PayrollTemplateEntity t) {
        return new PayrollTemplateView(t.getId(), OaTexts.text(t.getName()),
                OaJsonb.readStrList(t.getItemIds()), dateTime(t.getCreatedAt()));
    }

    /** 薪资配置候选行 (V291 合组刀): id = 配置行 id, name = 绑定考勤组名, enabled = 考勤组启用位 */
    public static PayrollGroupOptionView groupOptionView(PayrollGroupEntity g, String attGroupName,
            boolean enabled) {
        return new PayrollGroupOptionView(g.getId(), OaTexts.text(attGroupName), enabled);
    }

    /** 配置行视图 (详情/写端点回显/员工反查共用; 组名/启用位取绑定考勤组, templateName/memberCount 由调用方带入) */
    public static PayrollGroupView groupView(PayrollGroupEntity g, String attGroupName, boolean enabled,
            String templateName, long memberCount) {
        String name = OaTexts.text(attGroupName);
        return new PayrollGroupView(g.getId(), name, g.getAttGroupId(), name, g.getPayDay(),
                g.getPeriodStartDay(), g.getPeriodEndDay(), g.getTemplateId(), OaTexts.text(templateName),
                enabled, memberCount, dateTime(g.getCreatedAt()), g.getCustomDays(),
                g.getFormalAdjustMode(), PayrollFormalAdjustModeEnum.textOf(g.getFormalAdjustMode()));
    }

    public static PayrollMemberView member(Long employeeId, String employeeName) {
        return new PayrollMemberView(employeeId, OaTexts.text(employeeName));
    }

    /** 计薪单列值明细视图 (基准值锁格版, D11/D20 读写同源): 基准值类固定值格 editable=false */
    public static PayrollMonthlyColumnView monthlyColumn(Column column, Set<Long> lockedBaseItemIds) {
        PayrollItemValueKindEnum kind = PayrollItemValueKindEnum.ofCode(column.valueKind());
        boolean editable = (kind == null || kind.monthlyEditable())
                && !lockedBaseItemIds.contains(column.itemId());
        return new PayrollMonthlyColumnView(column.itemId(), OaTexts.text(column.itemName()),
                column.valueKind(), PayrollItemValueKindEnum.textOf(column.valueKind()),
                column.amount(), editable, column.manual(), column.basis(), column.warning(),
                breakdownViews(column.breakdown()), Boolean.TRUE.equals(column.overridden()),
                column.origAmount());
    }

    /** 基准值锁集 (D11/D20): 计算类型 = 固定值 (kind 空视为固定值) 且 fixedValueMode 空/1 (基准值) 的项目 id */
    public static Set<Long> lockedBaseItemIds(List<PayrollItemEntity> items) {
        return items.stream()
                .filter(i -> {
                    PayrollItemValueKindEnum kind = PayrollItemValueKindEnum.ofCode(i.getValueKind());
                    return kind == null || kind == PayrollItemValueKindEnum.FIXED_VALUE;
                })
                .filter(i -> i.getFixedValueMode() == null
                        || i.getFixedValueMode() == PayrollItemFixedModeEnum.BASE.code())
                .map(PayrollItemEntity::getId)
                .collect(Collectors.toSet());
    }


    /** 依据明细 → 视图行 (无明细恒 null, 旧快照与新列同形状) */
    private static List<PayrollMonthlyBreakdownView> breakdownViews(List<PayrollCalcSupport.Breakdown> breakdown) {
        if (breakdown == null) {
            return null;
        }
        return breakdown.stream().map(b -> new PayrollMonthlyBreakdownView(b.refType(), b.refId(),
                b.refName(), b.dim(), b.qty(), b.price(), b.fixedAmount(), b.overQty(), b.overAmount(),
                b.amount())).toList();
    }

    /** 门户自助工资条列视图 (列名金额吃快照; 类别由调用方从项目主档带入, 项目已删折 null) */
    public static PayrollSelfMonthlyColumnView selfMonthlyColumn(Column column, Integer category) {
        return new PayrollSelfMonthlyColumnView(column.itemId(), OaTexts.text(column.itemName()),
                category, PayrollItemCategoryEnum.textOf(category), column.amount());
    }

    /** 门户自助月度工资条行 (已确认锁定单; columns 由调用方拼好带入) */
    public static PayrollSelfMonthlyView selfMonthly(PayrollMonthlyEntity m,
            List<PayrollSelfMonthlyColumnView> columns) {
        return new PayrollSelfMonthlyView(m.getId(), m.getStatYear(), m.getStatMonth(),
                m.getGrossAmount(), m.getTaxAmount(), m.getNetAmount(), columns);
    }

    /** 计薪单分页行视图 (employeeName/groupName/attUnconfirmed 由调用方从维表带入) */
    public static PayrollMonthlyRowView monthlyRow(PayrollMonthlyEntity m, String employeeName,
            String groupName, Boolean attUnconfirmed) {
        return new PayrollMonthlyRowView(m.getId(), m.getEmployeeId(), OaTexts.text(employeeName),
                m.getStatYear(), m.getStatMonth(), m.getGroupId(), OaTexts.text(groupName),
                m.getStatus(), PayrollMonthlyStatusEnum.textOf(m.getStatus()),
                m.getGrossAmount(), m.getTaxAmount(), m.getNetAmount(),
                Boolean.TRUE.equals(attUnconfirmed));
    }

    /** 计薪单详情视图 (列明细 + 合计 + 现值口径标注; 维表名参数化传入同上) */
    public static PayrollMonthlyDetailView monthlyDetail(PayrollMonthlyEntity m, String employeeName,
            String groupName, List<PayrollMonthlyColumnView> columns, Boolean attUnconfirmed) {
        return new PayrollMonthlyDetailView(m.getId(), m.getEmployeeId(), OaTexts.text(employeeName),
                m.getStatYear(), m.getStatMonth(), m.getGroupId(), OaTexts.text(groupName),
                m.getStatus(), PayrollMonthlyStatusEnum.textOf(m.getStatus()),
                m.getGrossAmount(), m.getTaxAmount(), m.getNetAmount(),
                Boolean.TRUE.equals(attUnconfirmed), columns, dateTime(m.getCreatedAt()));
    }

    public static PayrollOpLogRowView opLogRow(PayrollOpLogEntity log) {
        return new PayrollOpLogRowView(log.getId(), log.getModule(),
                PayrollOpModuleEnum.textOf(log.getModule()), log.getAction(),
                PayrollOpActionEnum.textOf(log.getAction()), OaTexts.text(log.getTarget()),
                OaTexts.text(log.getDetail()), OaTexts.text(log.getOperatorName()), dateTime(log.getCreatedAt()));
    }

    /** 档案台账行视图 (current = 生效版本实体, 可空 = 无版本; latestEnableDate 取生效版本日) */
    public static PayrollArchiveRowView archiveRow(PayrollEmployeeRefMapper.EmployeeRow employee,
            BigDecimal currentTotal, int versionCount, PayrollArchiveEntity current) {
        return new PayrollArchiveRowView(employee.employeeId(), OaTexts.text(employee.empName()),
                currentTotal, versionCount,
                current == null ? OaConstants.EMPTY : dateText(current.getEnableDate()));
    }

    /** 档案详情视图 (员工信息列 + 版本历史; 日期 ISO 串) */
    public static PayrollArchiveReadResult.ArchiveDetailView archiveDetail(
            PayrollEmployeeRefMapper.EmployeeRow employee, List<PayrollArchiveReadResult.VersionRow> versions) {
        return new PayrollArchiveReadResult.ArchiveDetailView(employee.employeeId(),
                OaTexts.text(employee.empName()), dateText(employee.hireDate()), dateText(employee.formalDate()),
                employee.workStatus(), versions);
    }

    /** 版本行视图 (total 由调用方算好传入; createdAt ISO) */
    public static PayrollArchiveReadResult.VersionRow versionRow(PayrollArchiveEntity version,
            BigDecimal total, List<PayrollArchiveReadResult.ItemRow> items) {
        return new PayrollArchiveReadResult.VersionRow(version.getId(), dateText(version.getEnableDate()),
                version.getSource(), PayrollArchiveSourceEnum.textOf(version.getSource()), version.getTemplateId(),
                total, OaTexts.text(version.getReason()), OaTexts.text(version.getRemark()),
                items, dateTime(version.getCreatedAt()));
    }

    /** 结算行视图 (入职/转正列拼自员工投影; 员工已删折「已删除员工」占位) */
    public static PayrollSettlementsReadResult.SettlementRow settlementRow(PayrollSettlementEntity settlement,
            PayrollEmployeeRefMapper.EmployeeRow employee) {
        return new PayrollSettlementsReadResult.SettlementRow(settlement.getId(), settlement.getEmployeeId(),
                employee == null ? PayrollConstants.EMPLOYEE_DELETED_TEXT : OaTexts.text(employee.empName()),
                employee == null ? OaConstants.EMPTY : dateText(employee.hireDate()),
                employee == null ? OaConstants.EMPTY : dateText(employee.formalDate()),
                dateText(settlement.getLeaveDate()), dateText(settlement.getSettlementDate()),
                settlement.getTotalAmount(), OaTexts.text(settlement.getRemark()));
    }

    /** 日期 → ISO 串 (null 折空串) */
    private static String dateText(LocalDate value) {
        return value == null ? OaConstants.EMPTY : value.format(OaTime.DATE);
    }

    private static String dateTime(LocalDateTime value) {
        return value == null ? OaConstants.EMPTY : value.format(OaTime.DATE_TIME);
    }
}
