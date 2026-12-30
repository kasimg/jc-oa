package com.jc.oa.asset.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.asset.AssetConstants;
import com.jc.oa.asset.AssetErrorCode;
import com.jc.oa.asset.entity.AssetItemEntity;
import com.jc.oa.asset.mapper.AssetRefMapper;
import com.jc.oa.asset.util.AssetSheetUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import static com.jc.oa.common.base.OaTexts.hasText;
import static com.jc.oa.common.base.OaTexts.text;
import com.jc.oa.asset.util.AssetImportBindUtils;
import com.jc.oa.asset.util.AssetCsvUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.sheet.CsvUtils;

/**
 * 资产台账批量导入解析 (CSV 文本 / xlsx-xls 文件双轨, 文件分发见 {@link #parseFile})
 * —— 只建不覆盖 (AS6, oa-src 2792ce9 ④):
 * ①编号人工化后编号列必读: 缺号/超长/与库内重 (含软删占号)/批内自重都进 issues 跳行, 其余照导;
 * ②判重只用编号 (2026-10-22 编码化, 主动偏离 oa-src): 旧 SN/组合 (名称+型号+价格+购入日) 判重退役 ——
 * 组合键会把「真买了两张一样的桌子」误拦, 编号人工化后编号才是全系统唯一身份键
 * (DB uk_asset_item_code + 手建三闸 + 导入编号闸三处闭环); 同 SN 异编号放行是明面代价;
 * ③坏行整行不导。落库在 {@link AssetWriteService#importCsv};
 * ④2026-10-21 铁律改口径: 原持有人可导 (旧「导入不碰持有人与状态」只剩状态半句) ——
 * 持有人非空的行落库同事务补记一条领用日志 (who=原文本, at=起提日期), 状态现算即非闲置;
 * 持有人空 ⇒ 起提日期忽略; 「在库」按空收 (导出台账回导自洽); 状态列与持有人矛盾只进警示桶不拦。
 * CSV 原语: 通用切分见 common/sheet/CsvUtils (2026-11 收编), 资产域列定位见 {@link AssetCsvUtils};
 * 列映射见 {@link AssetExcelRow} 声明。
 */
@Service
@RequiredArgsConstructor
public class AssetImportParser {

    /** 一行解析结果: patch 只含非空单元格 (lease/consumable 两布尔恒出, 购买/否也显式落库;
     *  持有人/起提日期另走类型化字段 —— 无实体落点, 由写服务补记领用日志); 全部按新建落库 */
    public record ImportRow(long lineNo, String name, String code, Map<String, Object> patch,
            String holder, LocalDate firstOn) { }

    /** 有问题的行 (整行不导, 其余照常);
     *  warns = 文件自相矛盾警示行 (持有人非空 + 状态列「闲置」, 行照常导, 只提示) */
    public record Issue(long lineNo, String name, String why) { }
    public record Parsed(List<ImportRow> rows, List<Issue> issues,
            List<String> ignored, List<Issue> warns) { }
    private final AssetRefMapper refMapper;
    private final AssetQueryService query;
    /** 全量解析 (CSV 文本入口): 找不到「名称」列直接折 AST-0012 (前端同句) —— 模板必须用导出台账得到的表格 */
    public Parsed parse(String csv, List<AssetItemEntity> liveItems, Set<String> takenCodes) {
        return parse(CsvUtils.parseCsv(csv), liveItems, takenCodes);
    }

    /** 文件入口 (按文件名后缀分发): csv/txt 走文本路径, xlsx/xls 走 easyexcel
     *  ({@link AssetSheetUtils} 读出的表与 CsvUtils.parseCsv 同构); 其余后缀折 AST-0027 */
    public Parsed parseFile(MultipartFile file, List<AssetItemEntity> liveItems, Set<String> takenCodes) {
        String name = text(file.getOriginalFilename()).toLowerCase(Locale.ROOT);
        try {
            if (name.endsWith(AssetConstants.EXT_CSV) || name.endsWith(AssetConstants.EXT_TXT)) {
                return parse(new String(file.getBytes(), StandardCharsets.UTF_8), liveItems, takenCodes);
            }
            if (name.endsWith(AssetConstants.EXT_XLSX) || name.endsWith(AssetConstants.EXT_XLS)) {
                return parse(AssetSheetUtils.read(file.getBytes()), liveItems, takenCodes);
            }
        } catch (IOException e) {
            throw AssetErrorCode.XLSX_UNREADABLE.of();
        }
        throw AssetErrorCode.XLSX_TYPE.of();
    }

    /** 二维数组入口 (xlsx 轨同走: AssetSheetUtils 读出的表与 CsvUtils.parseCsv 同构) */
    public Parsed parse(List<List<String>> raw, List<AssetItemEntity> liveItems, Set<String> takenCodes) {
        Map<String, int[]> cols = AssetCsvUtils.findCols(raw);
        if (cols.get(AssetConstants.NAME)[0] < 0) {
            throw AssetErrorCode.CSV_NO_NAME.of();
        }
        // 编号每行必读 —— 列缺失逐行报等于慢速失败, 与名称同闸整表拒 (2026-10-21)
        if (cols.get(AssetConstants.ID)[0] < 0) {
            throw AssetErrorCode.CSV_NO_CODE.of();
        }
        int head = cols.get(AssetConstants.NAME)[1];
        // 状态列不导入 (由日志现算) —— 命中记 ignored 整表提示一次 + 留列号供逐行矛盾警示 (前端同语义)
        int statusCol = statusColOf(raw.get(head));
        List<String> ignored = statusCol < 0 ? List.of() : List.of(AssetConstants.LABEL_STATUS);
        List<ImportRow> rows = new ArrayList<>();
        List<Issue> issues = new ArrayList<>();
        List<Issue> warns = new ArrayList<>();
        // 批内已见编号 (编号人工化: 批内两行同号, 第二行跳 —— 与库内重同句, 都是「号被占了」)
        Set<String> seenCodes = new HashSet<>();
        for (int i = head + 1; i < raw.size(); i++) {
            acceptRow(raw.get(i), i + 1, cols, statusCol, takenCodes, seenCodes, rows, issues, warns);
        }
        return new Parsed(rows, issues, ignored, warns);
    }

    /** 表头行里「状态」列的列号 (去空白等值匹配, 首个命中; 没有则 -1) —— 派生列只导出不导入 */
    private static int statusColOf(List<String> header) {
        for (int c = 0; c < header.size(); c++) {
            if (AssetConstants.LABEL_STATUS.equals(header.get(c).replaceAll(AssetConstants.RE_WS, EMPTY))) {
                return c;
            }
        }
        return -1;
    }

    /** 单行受理: 空行跳过 / 坏行记 issue 整行不导 / 编号重进 issues 跳行 / 其余进 rows (前端 parseImportCsv 主循环同构);
     *  持有人非空 + 状态列「闲置」= 文件自相矛盾 → warns 警示桶, 行照常导 (导入按持有人补记领用, 显示在用) */
    private void acceptRow(List<String> r, long lineNo, Map<String, int[]> cols, int statusCol,
            Set<String> takenCodes, Set<String> seenCodes,
            List<ImportRow> rows, List<Issue> issues, List<Issue> warns) {
        String name = AssetCsvUtils.cell(r, cols, AssetConstants.NAME);
        String id = AssetCsvUtils.cell(r, cols, AssetConstants.ID);
        if (name.isEmpty() && id.isEmpty()) {
            return; // 空行 / 合计行
        }
        if (name.isEmpty()) {
            issues.add(new Issue(lineNo, id, AssetConstants.ERR_NEW_NO_NAME));
            return;
        }
        AssetExcelRow cell = new AssetExcelRow();
        String bad = AssetImportBindUtils.bind(cell, r, cols, this::projectCodeOf,
                query::catIdOf, query::catNames, query::orgIdOf, query::orgNames);
        if (bad.isEmpty()) {
            bad = requireNewKeys(cell); // 编不出号就不能建 (编号是这张表的主键), 每行都是新建故全行要求
        }
        if (!bad.isEmpty()) {
            issues.add(new Issue(lineNo, name, bad));
            return;
        }
        // 判重只剩编号 (2026-10-22 编码化): 与库内重 (含软删占号) 或批内自重都进 issues 跳行, 其余照导
        String codeWhy = codeTakenWhy(cell.getCode(), takenCodes, seenCodes);
        if (!codeWhy.isEmpty()) {
            issues.add(new Issue(lineNo, name, codeWhy));
            return;
        }
        rows.add(new ImportRow(lineNo, name, cell.getCode(), AssetImportBindUtils.patchOf(cell),
                cell.getHolder(), cell.getFirstOn()));
        warnIdleConflict(r, lineNo, name, statusCol, cell, warns);
    }

    /** 文件自相矛盾警示 (只警不拦): 持有人非空 + 状态列「闲置」—— 补记领用后现算是在用, 行照常导 */
    private static void warnIdleConflict(List<String> r, long lineNo, String name, int statusCol,
            AssetExcelRow cell, List<Issue> warns) {
        if (statusCol >= 0 && hasText(cell.getHolder()) && AssetConstants.IDLE.equals(statusCell(r, statusCol))) {
            warns.add(new Issue(lineNo, name,
                    String.format(AssetConstants.FMT_IDLE_WITH_HOLDER, AssetConstants.IDLE)));
        }
    }

    /** 状态列直读 (不在 cols 映射里 —— 状态不导入, 只留来对照), 去空白 */
    private static String statusCell(List<String> r, int statusCol) {
        return statusCol < r.size() ? OaTexts.trim(r.get(statusCol)) : EMPTY;
    }

    /** 编号判重 (编号人工化): 与库内重 (含软删占号) 或批内自重 → 指名文案, 没撞返回空串;
     *  批内通过即记入 seenCodes (两行同号第二行跳) */
    private static String codeTakenWhy(String code, Set<String> takenCodes, Set<String> seenCodes) {
        if (takenCodes.contains(code) || !seenCodes.add(code)) {
            return String.format(AssetConstants.FMT_CODE_TAKEN, code);
        }
        return EMPTY;
    }

    /** 新建行必填编号/使用部门/类别 (编号人工化: 编号空或超列宽 32 拦; 认不出值域已在绑定层报) */
    private static String requireNewKeys(AssetExcelRow cell) {
        if (!hasText(cell.getCode())) {
            return AssetConstants.ERR_NEW_CODE_REQUIRED;
        }
        if (cell.getCode().length() > AssetConstants.CODE_MAX) {
            return String.format(AssetConstants.FMT_CODE_TOO_LONG, cell.getCode());
        }
        if (cell.getOrg() == null) {
            return AssetConstants.ERR_NEW_ORG_REQUIRED;
        }
        if (cell.getCat() == null) {
            return AssetConstants.ERR_NEW_CAT_REQUIRED;
        }
        return EMPTY;
    }

    /** 「使用项目」列归一: 按项目名精确匹配换 code (未软删项目, {@link AssetRefMapper#prjNames} 同表同列投影,
     *  原 PrjProjectMapper.selectList(null) 同过滤) */
    private String projectCodeOf(String raw) {
        String trimmed = OaTexts.trim(raw);
        for (AssetRefMapper.PrjNameRef p : refMapper.prjNames()) {
            if (trimmed.equals(text(p.pname()))) {
                return text(p.pcode());
            }
        }
        return trimmed; // 前端 PROJECTS.find 不到原样存 (写项目 code 也认)
    }
}
