package com.jc.oa.demand.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.demand.DemandTexts;
import com.jc.oa.demand.entity.DemandMainEntity;
import com.jc.oa.demand.enums.DemandPriorityEnum;
import com.jc.oa.demand.enums.DemandStatusEnum;
import com.jc.oa.demand.enums.DemandWorkloadEnum;
import com.jc.oa.demand.mapper.DemandMainMapper;
import com.jc.oa.demand.service.support.DemandMonthSupport;
import com.jc.oa.demand.service.support.DemandXlsxSupport;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 需求明细 Excel 导出 (POST /api/demand/export, 写点 demand.manage): 单表 xlsx, 列序 =
 * {@link DemandTexts#EXPORT_HEADERS} (不含留言原文与内部 id/附件列)。
 *
 * <p>月份筛选按提交月 (submitted_at ∈ 月窗口); 空 = 不按月筛 (整表明细) —— 导出静默
 * 只出当月会丢数据, 所以缺省不等于当月; 非法月份 COMMON-0001。按受理人筛选不在本端点,
 * 导出与统计的筛选面各自独立 (统计页按钮只传当前月)。</p>
 */
@Service
@RequiredArgsConstructor
public class DemandExportService {

    private final DemandMainMapper mainMapper;

    /** 导出产物: xlsx 字节 + 建议文件名 (下载头同源) */
    public record ExportFile(byte[] bytes, String fileName) {
    }

    @Transactional(readOnly = true)
    public ExportFile export(String monthText) {
        String raw = OaTexts.blankToNull(OaTexts.trim(monthText));
        YearMonth month = raw == null ? null : DemandMonthSupport.of(raw);
        List<DemandMainEntity> rows = mainMapper.selectList(Wrappers.<DemandMainEntity>lambdaQuery()
                .ge(month != null, DemandMainEntity::getSubmittedAt,
                        month == null ? null : DemandMonthSupport.start(month))
                .lt(month != null, DemandMainEntity::getSubmittedAt,
                        month == null ? null : DemandMonthSupport.end(month))
                .orderByDesc(DemandMainEntity::getSubmittedAt)
                .orderByDesc(DemandMainEntity::getId));
        return new ExportFile(DemandXlsxSupport.build(DemandTexts.EXPORT_HEADERS, cells(rows)),
                fileName(month));
    }

    /** 文件名: 指定月份带月份段, 整表导出不带 */
    private static String fileName(YearMonth month) {
        return month == null ? DemandTexts.EXPORT_FILE
                : String.format(DemandTexts.FMT_EXPORT_FILE, month);
    }

    private static List<List<String>> cells(List<DemandMainEntity> rows) {
        List<List<String>> out = new ArrayList<>();
        for (DemandMainEntity e : rows) {
            out.add(row(e));
        }
        return out;
    }

    /** 行 → 列序串 (与 EXPORT_HEADERS 一一对齐; 可空文本归一 "") */
    private static List<String> row(DemandMainEntity e) {
        return List.of(
                OaTexts.text(e.getCode()),
                OaTexts.text(e.getTitle()),
                OaTexts.text(e.getCategory()),
                DemandPriorityEnum.textOf(e.getPriority()),
                DemandStatusEnum.textOf(e.getStatus()),
                OaTexts.text(e.getSubmitterName()),
                OaTexts.text(e.getHandlerName()),
                dateText(e.getDueDate()),
                dateTime(e.getSubmittedAt()),
                dateTime(e.getAcceptedAt()),
                dateTime(e.getFinishedAt()),
                dateTime(e.getVerifiedAt()),
                dateTime(e.getClosedAt()),
                DemandWorkloadEnum.textOf(e.getWorkload()),
                OaTexts.text(e.getHandleNote()),
                OaTexts.text(e.getAcceptNote()),
                numText(e.getRatingSpeed()),
                numText(e.getRatingProfessional()),
                numText(e.getRatingCommunication()),
                numText(e.getRatingOverall()),
                e.getRatingAvg() == null ? OaConstants.EMPTY : e.getRatingAvg().toPlainString(),
                Boolean.TRUE.equals(e.getProxy()) ? DemandTexts.EXPORT_PROXY_YES : OaConstants.EMPTY);
    }

    private static String dateText(LocalDate value) {
        return value == null ? OaConstants.EMPTY : OaTime.DATE.format(value);
    }

    private static String dateTime(LocalDateTime value) {
        return value == null ? OaConstants.EMPTY : OaTime.DATE_TIME.format(value);
    }

    private static String numText(Integer value) {
        return value == null ? OaConstants.EMPTY : String.valueOf(value);
    }
}