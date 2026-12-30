package com.jc.oa.asset.service;

import static com.jc.oa.common.base.OaTexts.text;
import static com.jc.oa.common.base.OaTexts.hasText;

import com.jc.oa.asset.AssetConstants;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.asset.AssetErrorCode;
import com.jc.oa.asset.dto.AssetImportPreviewView;
import com.jc.oa.asset.dto.AssetImportRequest;
import com.jc.oa.asset.dto.AssetImportRowView;
import com.jc.oa.asset.dto.AssetImportView;
import com.jc.oa.asset.dto.AssetIssueView;
import com.jc.oa.asset.dto.AssetRemoveRequest;
import com.jc.oa.asset.dto.AssetSaveRequest;
import com.jc.oa.asset.dto.AssetWarnSaveRequest;
import com.jc.oa.asset.dto.AssetWarnSaveView;
import com.jc.oa.asset.dto.AssetWholeView;
import com.jc.oa.asset.entity.AssetWarnCfgEntity;
import com.jc.oa.asset.entity.AssetItemEntity;
import com.jc.oa.asset.enums.AssetKindEnum;
import com.jc.oa.asset.mapper.AssetLogMapper;
import com.jc.oa.asset.mapper.AssetItemMapper;
import com.jc.oa.asset.mapper.AssetWarnCfgMapper;
import com.jc.oa.common.security.LoginPrincipal;
import com.jc.oa.common.security.SecuritySessionService;
import com.jc.oa.common.web.DupKeyGuard;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.asset.util.AssetImportBindUtils;
import com.jc.oa.asset.mapping.AssetMapping;
import com.jc.oa.asset.factory.AssetFactory;

/**
 * 资产写服务 —— /assets 页写链:
 * 新增/编辑合一 (/api/asset/save)、删除 (/api/asset/remove, 有流转拦截)、
 * CSV 批量导入 (/api/asset/import, AS6 只建不覆盖; 文件轨 /import/file + /import/preview
 * 走 {@link AssetImportParser#parseFile} 分发)、库存预警配置 (/api/asset/warn, AS6);
 * 入库审核已下线 (AS5)。**手工登记流转端点 (/api/asset/flow) 已随 2026-10-20 收口退役** ——
 * 流转登记一律走申请单 (领用/租借/维修/报废/归还五单钩子落账)。
 * 受限手工直写两动作 (登记修复 /api/asset/repairClose + 手动分配 /api/asset/issue) 住
 * {@link AssetFlowWriteService} (2026-10-22 拆出, 类 ≤300 行)。
 *
 * <p>护栏与前端 {@code src/data/assets.ts} 逐字同句 (两轨同一句人话): 删除拦截照
 * assetCanDelete (N 条流转记录)、导入三口径照 parseImportCsv。编号人工化 (2026-10-20 定案):
 * 建档编号手输 (非空 / trim ≤32 / 判重含软删行), 建档后锁定不可改 —— 编辑分支不收 code。
 * 返回体一律「写后整键」{assetItems, assetLogs} (先例): 流转牵日志、导入牵两表, 整组换水最不易漂。</p>
 */
@Service
@RequiredArgsConstructor
public class AssetWriteService {

    private final AssetItemMapper itemMapper;
    private final AssetLogMapper logMapper;
    private final AssetWarnCfgMapper warnMapper;
    private final AssetQueryService query;
    private final AssetImportParser importParser;
    private final SecuritySessionService sessionService;
    private final AssetFactory factory;
    private final AssetValidator assetValidator;
    private final AssetScopeValidator scopeValidator;

    /** 新增/编辑合一: 必填/值域/编号三闸 + 数据范围覆盖闸全过才落库; 返回「写后整键」两段 */
    @Transactional
    public AssetWholeView save(AssetSaveRequest req) {
        AssetSaveInput in = requireValid(req);
        // 数据范围覆盖闸 (governance §12.2 写侧): 新增 org 须可见; 编辑新旧 org 都须可见 (越范围整单拒 AST-0036)
        if (in.exist() == null) {
            scopeValidator.checkVisible(in.orgId());
        } else {
            scopeValidator.checkVisible(text(in.exist().getOrg()));
            scopeValidator.checkVisible(in.orgId());
        }
        String who = operator();
        if (in.exist() == null) {
            AssetItemEntity row = factory.item(assetValidator.requireCode(req), who);
            factory.applyForm(row, in);
            insertFresh(row);
        } else {
            factory.applyForm(in.exist(), in);
            itemMapper.updateById(in.exist());
        }
        return wholeKey();
    }

    /** 校验段外置 {@link AssetValidator#requireForm} (名称/公司/类别值域 + 编辑目标,
     *  S3 归一三认), 这里只把解析结果组成本服务的落库入参 */
    private AssetSaveInput requireValid(AssetSaveRequest req) {
        AssetValidator.Form form = assetValidator.requireForm(req);
        return new AssetSaveInput(form.name(), form.orgId(), form.catId(), form.exist(), req,
                OaTime.parseDate(req.buyOn()));
    }

    /** 删除: 数据范围覆盖闸 (越范围拒 AST-0036) → 流转拦截闸 (外置 {@link AssetValidator#checkDeletable}) → 软删 */
    @Transactional
    public AssetWholeView remove(AssetRemoveRequest req) {
        AssetItemEntity row = requireLive(req.id());
        scopeValidator.checkVisible(text(row.getOrg()));
        assetValidator.checkDeletable(row);
        itemMapper.deleteById(row.getId());
        return wholeKey();
    }

    /** CSV 批量导入 (AS6 只建不覆盖): 编号人工化必读必判重 —— 缺号/超长/库内重 (含软删)/批内重都进 issues
     *  跳行, 其余照导; 判重只用编号 (2026-10-22 编码化, SN/组合判重退役), 「按编号更新」路径已删 */
    @Transactional
    public AssetImportView importCsv(AssetImportRequest req) {
        return apply(importParser.parse(req.csv(), query.liveItems(), query.takenCodes()));
    }

    /** 文件轨导入 (xlsx/xls/csv): 解析分发见 {@link AssetImportParser#parseFile}, 落库与 CSV 轨同一段 {@link #apply} */
    @Transactional
    public AssetImportView importFile(MultipartFile file) {
        return apply(importParser.parseFile(file, query.liveItems(), query.takenCodes()));
    }

    /** 文件轨预览: 只解析不落库 —— xlsx 前端读不了, 预览必须后端算。
     *  rows/issues/ignored/warns 四段与 mock 轨 parseImportParsed 同形状 (一套渲染吃两轨);
     *  好行明细的人话串 (org/cat/project 解显示名) 交 AssetMapping.importRowView (静态纯函数, 索引参数化传入) */
    public AssetImportPreviewView previewFile(MultipartFile file) {
        AssetImportParser.Parsed parsed = importParser.parseFile(file, query.liveItems(), query.takenCodes());
        Map<String, String> orgLabels = query.orgLabels();
        Map<String, String> catLabels = query.dictLabels(AssetConstants.DICT_TYPE_CAT);
        Map<String, String> prjNames = query.prjNames();
        List<AssetImportRowView> rows = parsed.rows().stream()
                .map(r -> AssetMapping.importRowView(r.lineNo(), r.code(), r.name(), r.patch(),
                        orgLabels, catLabels, prjNames)).toList();
        return new AssetImportPreviewView(rows, issueViews(parsed.issues()),
                parsed.ignored(), issueViews(parsed.warns()));
    }

    /** 解析落库段 (CSV/文件两轨共用): 坏行跳过、其余按新建落库, 返回「写后整键」。
     *  数据范围覆盖闸 (governance §12.2 写侧): 好行使用部门任一越范围 → 整单拒 AST-0036 (预检在任何落库之前, 不半做)。
     *  持有人非空的行同事务补记一条领用 (2026-10-21): who=表内原文本 (不匹配 sys_user)、at=起提日期零点 ——
     *  状态/持有人在现算口径下自动成立, 回填 created_at 不影响 lastStateLog (id ASC, 补记行恒为该档首条) */
    private AssetImportView apply(AssetImportParser.Parsed parsed) {
        Set<Long> bad = new HashSet<>();
        for (AssetImportParser.Issue issue : parsed.issues()) {
            bad.add(issue.lineNo());
        }
        String who = operator();
        // 预建实体 + 覆盖闸预检 (整单拒): 好行全部使用部门在可见集内才继续落库 (不半做)
        List<AssetItemEntity> good = new ArrayList<>();
        List<AssetImportParser.ImportRow> goodRows = new ArrayList<>();
        for (AssetImportParser.ImportRow row : parsed.rows()) {
            if (bad.contains(row.lineNo())) {
                continue;
            }
            AssetItemEntity fresh = factory.item(row.code(), who);
            AssetImportBindUtils.apply(fresh, row.patch());
            good.add(fresh);
            goodRows.add(row);
        }
        scopeValidator.checkCoversAll(good, AssetItemEntity::getOrg);
        int created = 0;
        for (int i = 0; i < good.size(); i++) {
            AssetItemEntity fresh = good.get(i);
            AssetImportParser.ImportRow row = goodRows.get(i);
            insertFresh(fresh);
            if (hasText(row.holder())) {
                logMapper.insert(factory.log(fresh.getCode(), AssetKindEnum.ISSUE.code(),
                        row.holder(), AssetConstants.IMPORT_LOG_NOTE, who,
                        row.firstOn().atStartOfDay(), null, null));
            }
            created++;
        }
        AssetWholeView whole = wholeKey();
        return new AssetImportView(whole.assetItems(), whole.assetLogs(), created,
                parsed.issues().size(), issueViews(parsed.issues()));
    }

    private static List<AssetIssueView> issueViews(List<AssetImportParser.Issue> issues) {
        return issues.stream()
                .map(i -> new AssetIssueView(i.lineNo(), i.name(), i.why())).toList();
    }

    /** 库存预警配置保存 (AS6): 前端按字典现渲染后整组提交, 服务端按提交集同步 ——
     *  提交集外的行删 (字典删类保存时一并清行), 提交集内逐行 upsert (minQty null = 不预警)。
     *  S3 起主键语义 = 字典行 id: 提交值走归一三认 (id/dict_code/中文名) 落行 id,
     *  认不出照 WARN_BAD 拦 (与留空同句) */
    @Transactional
    public AssetWarnSaveView saveWarn(AssetWarnSaveRequest req) {
        List<AssetWarnSaveRequest.AssetWarnRow> rows = req.rows() == null ? List.of() : req.rows();
        assetValidator.checkWarnRows(rows);
        Set<String> live = new HashSet<>();
        for (AssetWarnSaveRequest.AssetWarnRow row : rows) {
            live.add(query.catIdOf(row.assetCat()));
        }
        for (AssetWarnCfgEntity exist : warnMapper.selectList(null)) {
            if (!live.contains(exist.getAssetCat())) {
                warnMapper.deleteById(exist.getAssetCat()); // 配置同步语义, 物理删 (表无软删列)
            }
        }
        String who = operator();
        for (AssetWarnSaveRequest.AssetWarnRow row : rows) {
            AssetWarnCfgEntity cfg = new AssetWarnCfgEntity();
            cfg.setAssetCat(query.catIdOf(row.assetCat()));
            cfg.setMinQty(row.minQty());
            cfg.setUpdatedAt(OaTime.now());
            cfg.setUpdatedBy(who);
            warnMapper.insertOrUpdate(cfg); // MP 按主键先 update 零行再 insert (行 id 主键)
        }
        return new AssetWarnSaveView(query.warnViews());
    }

    /** 新档落库: 软删行占号/并发窗口撞 uk_asset_item_code 折 AST-0014 人话 (save 与 import 共用) */
    private void insertFresh(AssetItemEntity row) {
        DupKeyGuard.guard(() -> itemMapper.insert(row), AssetErrorCode.DUP_UKS);
    }

    /** 编号定位 live 行, 定位不到折 AST-0006 (remove/repairClose 两动作共用) */
    private AssetItemEntity requireLive(String code) {
        return AssetErrorCode.NOT_FOUND.require(query.liveByCode(code));
    }

    /** 「写后整键」两段 (save/remove/repairClose 返回它; import 在此上加计数) */
    private AssetWholeView wholeKey() {
        return new AssetWholeView(query.itemViews(), query.logViews());
    }

    /** 操作人显示名 (会话 nickname, 无会话兜底「系统」保 NOT NULL; CoAcctWriteService 同款口径) */
    private String operator() {
        LoginPrincipal principal = sessionService.current();
        return principal == null ? OaConstants.SYSTEM_NAME : text(principal.nickname());
    }
}
