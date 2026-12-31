package com.jc.oa.project.service;

import com.jc.oa.common.base.OaTime;
import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.ProjectTabScopeRules;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.project.ProjectErrorCode;
import com.jc.oa.project.dto.ProjectDailyAddRequest;
import com.jc.oa.project.dto.ProjectDailyDelRequest;
import com.jc.oa.project.dto.ProjectRowView;
import com.jc.oa.project.entity.DailyReportEntity;
import com.jc.oa.project.entity.PrjProjectEntity;
import com.jc.oa.project.mapper.DailyReportMapper;
import com.jc.oa.project.mapper.PrjPricingMapper;
import com.jc.oa.project.mapper.PrjProjectMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.service.support.ProjectPricingSupport;
import com.jc.oa.project.mapping.ProjectMapping;
import com.jc.oa.project.factory.ProjectFactory;
import com.jc.oa.project.enums.ProjectCustomerLockTypeEnum;
import com.jc.oa.project.enums.ProjectLogActionEnum;

/**
 * 项目写服务 · 日报面 (契约 §2 daily-add): date ≤ 今天 (PRJ-0004); 汇总单轨 (2026-10-18 定案) ——
 * 新行恒 supplier_id=null, 同天重复填 = 覆盖 (删旧插新, 同日唯一由 V60 NULLS NOT DISTINCT 兜底);
 * 不动计价 done 列 —— 完成量 = base_done + Σ日报 读侧现算 (契约 §5-B, 日报即真相)。
 * quality/remark 无专列 (V25 缺), 嵌入 qty JSONB 存 {"quality":..,"remark":..,"items":[..]}, 读侧拆还原。
 */
@Service
@RequiredArgsConstructor
public class ProjectDailyService {

    private final PrjProjectMapper projectMapper;
    private final PrjPricingMapper pricingMapper;
    private final DailyReportMapper dailyMapper;
    private final ProjectLogWriter logs;
    private final ProjectQueryService queryService;
    private final ProjectFactory factory;
    private final RoleViewSource roleViews;
    private final PointGate pointGate;
    private final ProjectCustomerLockWriteService customerLock;

    /** 填写日报 (汇总单轨): daily_report + daily_report_log + change_log「填写日报」三条落库;
     * 同天已有汇总行 = 覆盖 (删旧插新, 照 mock 轨「保存即覆盖」既有语义) */
    @Transactional
    public ProjectRowView dailyAdd(ProjectDailyAddRequest req) {
        PrjProjectEntity current = require(req.id());
        if (!ProjectTabScopeRules.matchesProject(ProjectPersonnel.tabPeopleOf(current),
                roleViews.current().nickname(), pointGate.heldPoints(ProjectTabScopeRules.ALL_POINTS))) {
            throw ProjectErrorCode.NOT_FOUND.of();
        }
        // 日报单位闸 (PRJ-0038, 2026-11-01): app 侧已按计价收窄选项, server 对齐拦直调 (单位空放行)
        ProjectPricingSupport.assertUnitsInSelf(
                ProjectPricingSupport.requireSelfRows(pricingMapper, current.getId()), safeEntries(req));
        LocalDate date = ProjectMapping.parseDate(req.date());
        if (date == null || date.isAfter(OaTime.today())) {
            throw ProjectErrorCode.DAILY_FUTURE.of();
        }
        // 合格率范围闸 (PRJ-0035): Object 原样落 JSONB 前先归一校范围, 空 = 未填放行
        BigDecimal quality = ProjectMapping.num(req.quality());
        if (quality != null && (quality.signum() < 0 || quality.compareTo(BigDecimal.valueOf(100)) > 0)) {
            throw ProjectErrorCode.DAILY_QUALITY_RANGE.of();
        }
        customerLock.lockProjectRow(current.getId());
        // 汇总单轨: supId 恒 null; 可空列查询必须条件式成对 (.isNull)
        DailyReportEntity old = dailyMapper.selectOne(Wrappers.<DailyReportEntity>lambdaQuery()
                .eq(DailyReportEntity::getProjectId, current.getId())
                .isNull(DailyReportEntity::getSupplierId)
                .eq(DailyReportEntity::getReportDate, date));
        String detail = String.format(ProjectConstants.FMT_DAILY_DETAIL,
                old == null ? ProjectConstants.DAILY_SUMMARY_NAME : ProjectConstants.DAILY_MODIFY_NAME,
                date, dailyTotal(req));
        DailyReportEntity row = factory.dailyReport(current.getId(), null, date,
                ProjectMapping.toJson(dailyQty(req)),
                ProjectMapping.toJson(req.heads() == null ? Map.of() : req.heads()));
        if (old != null) {
            dailyMapper.deletePhysicalSummary(current.getId(), date);
        }
        dailyMapper.insert(row);
        customerLock.recordFact(current.getId(), ProjectCustomerLockTypeEnum.DAILY_REPORT, "daily_add");
        logs.daily(row.getId(), ProjectLogActionEnum.DAILY, detail, ProjectLogWriter.currentName());
        logs.change(current.getId(), ProjectLogActionEnum.DAILY, null, null, null, detail);
        return queryService.rowOf(current.getId());
    }

    /** 删除日报 (物理删按天, 多选; 每删一天一条 change_log 留痕, 行已删故不走 daily_report_log
     *  —— 其视图按 live 行出, 写了永不可见): 无行日期幂等空过 */
    @Transactional
    public ProjectRowView dailyDel(ProjectDailyDelRequest req) {
        PrjProjectEntity current = require(req.id());
        ProjectDailyDelValidator.checkTouchable(current, roleViews.current(),
                pointGate.heldPoints(ProjectTabScopeRules.ALL_POINTS));
        List<LocalDate> dates = ProjectDailyDelValidator.checkDates(req.dates());
        for (LocalDate date : dates) {
            List<DailyReportEntity> rows = dailyMapper.selectList(Wrappers.<DailyReportEntity>lambdaQuery()
                    .eq(DailyReportEntity::getProjectId, current.getId())
                    .eq(DailyReportEntity::getReportDate, date)
                    .orderByAsc(DailyReportEntity::getId));
            if (rows.isEmpty()) {
                continue;
            }
            String detail = String.format(ProjectConstants.FMT_DAILY_DETAIL,
                    ProjectLogActionEnum.DAILY_DEL.code(), date, deletedTotal(rows));
            dailyMapper.deletePhysicalDay(current.getId(), date);
            logs.change(current.getId(), ProjectLogActionEnum.DAILY_DEL, null, null, null, detail);
        }
        return queryService.rowOf(current.getId());
    }

    /** 被删行日产量合计 (留痕 detail 快照; qty JSONB items[].qty 求和, legacy 供应商行并账) */
    private static Object deletedTotal(List<DailyReportEntity> rows) {
        BigDecimal total = BigDecimal.ZERO;
        for (DailyReportEntity row : rows) {
            Object items = ProjectMapping.parseMap(row.getQty()).get(ProjectConstants.ITEMS);
            if (!(items instanceof List<?> list)) {
                continue;
            }
            for (Object o : list) {
                if (!(o instanceof Map<?, ?> m)) {
                    continue;
                }
                BigDecimal qty = ProjectMapping.num(m.get(ProjectConstants.QTY));
                if (qty != null) {
                    total = total.add(qty);
                }
            }
        }
        return ProjectMapping.outNum(total);
    }

    /** 日报产量合计 (留痕 detail 用, 如「日产量 3000」/「日产量 3.5」) */
    private static Object dailyTotal(ProjectDailyAddRequest req) {
        BigDecimal total = BigDecimal.ZERO;
        for (ProjectDailyAddRequest.Entry e : safeEntries(req)) {
            BigDecimal qty = ProjectMapping.num(e.qty());
            if (qty != null) {
                total = total.add(qty);
            }
        }
        return ProjectMapping.outNum(total);
    }

    /** 日报 qty JSONB: {"quality":<合格率|''>,"remark":<备注|''>,"items":[{type,unit,qty}]}
     * (quality/remark 无专列的绕行; remark = 供应商信息进备注, 汇总单轨定案2, 不强制) */
    private static Map<String, Object> dailyQty(ProjectDailyAddRequest req) {
        List<Map<String, Object>> items = new ArrayList<>();
        for (ProjectDailyAddRequest.Entry e : safeEntries(req)) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put(ProjectConstants.TYPE, OaTexts.text(e.type()));
            item.put(ProjectConstants.UNIT, OaTexts.text(e.unit()));
            // stage 可选键 (2026-10-29 刀): 空值不写键 —— 老前端不传/老数据无键同形, 读侧透传天然兼容
            if (OaTexts.hasText(e.stage())) {
                item.put(ProjectConstants.STAGE, OaTexts.text(e.stage()));
            }
            item.put(ProjectConstants.QTY, e.qty());
            items.add(item);
        }
        Map<String, Object> qty = new LinkedHashMap<>();
        qty.put(ProjectConstants.QUALITY, req.quality() == null ? EMPTY : req.quality());
        qty.put(ProjectConstants.REMARK, req.remark() == null ? EMPTY : req.remark());
        qty.put(ProjectConstants.ITEMS, items);
        return qty;
    }

    private static List<ProjectDailyAddRequest.Entry> safeEntries(ProjectDailyAddRequest req) {
        return req.items() == null ? List.of() : req.items();
    }

    /** 项目 id = code (契约 §1), 按 code 查; 不存在 → PRJ-0001 */
    private PrjProjectEntity require(String id) {
        return ProjectPricingSupport.require(projectMapper, id);
    }
}
