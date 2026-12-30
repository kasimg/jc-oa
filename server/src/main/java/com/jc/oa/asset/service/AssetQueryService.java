package com.jc.oa.asset.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;
import static com.jc.oa.common.base.OaTexts.hasText;
import static com.jc.oa.common.base.OaTexts.text;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.asset.dto.AssetDeptScopeReadResult;
import com.jc.oa.asset.dto.AssetLogView;
import com.jc.oa.asset.dto.AssetLedgerView;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.asset.dto.AssetItemView;
import com.jc.oa.asset.dto.AssetRepairView;
import com.jc.oa.asset.dto.AssetWarnView;
import com.jc.oa.asset.entity.AssetLogEntity;
import com.jc.oa.asset.entity.AssetRepairEntity;
import com.jc.oa.asset.entity.AssetWarnCfgEntity;
import com.jc.oa.asset.entity.AssetItemEntity;
import com.jc.oa.asset.mapper.AssetDictRefMapper;
import com.jc.oa.asset.mapper.AssetLogMapper;
import com.jc.oa.asset.mapper.AssetItemMapper;
import com.jc.oa.asset.mapper.AssetRefMapper;
import com.jc.oa.asset.mapper.AssetRepairMapper;
import com.jc.oa.asset.mapper.AssetWarnCfgMapper;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.asset.AssetConstants;
import com.jc.oa.asset.mapping.AssetMapping;
import com.jc.oa.asset.util.AssetHolderUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.security.ActorUtils;

/**
 * 资产读服务 —— assetItems/assetLogs/assetWarn/assetRepairs 四键唯一生产者 (AS6/AB2), 兼供写服务
 * 「写后整键」回读、按 code 定位 live 行、日志分组与编号占用预查。
 * <p>行形状照前端 {@code src/data/assets.ts} AssetItem/AssetLog 逐键: id=编号本体 (一物一码)、org 空串=无归属、
 * price 出 number、日期出 'YYYY-MM-DD' (AS6 warrantyTo 停读)、日志 id 出 AL+主键; 排序均 id ASC。</p>
 * <p>编号人工化 (2026-10-20): 建档编号手输非空 ≤32、判重 trim 后区分大小写 (预查含软删行, {@link #codeTaken}),
 * DB 索引经 DupKeyGuard 兜底并发窗口。cat 归一行 id (主)/dict_code/中文名落 sys_dict_data 行 id (V62);
 * org 自 V325 改引 <b>hros_department.id 文本</b> (字典 assetOrg 退役), 部门 id(主)/精确中文名双认, 认不出回 ''。</p>
 * <p>域内读闸 (governance §12.2, BaseInfoQueryService 先例): itemViews/logViews/repairViews/ledgerRows 吃
 * {@link OrgDataScopeService#visibleDeptIdsOrNull()} (null=不受限, 空集=全拒; 台账按 org∈可见部门集,
 * 日志/维修经 asset_code 一跳)；selfItemViews/warnViews 不裁; policy scope 维持 all。</p>
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class AssetQueryService {

    private final AssetItemMapper itemMapper;
    private final AssetLogMapper logMapper;
    private final AssetWarnCfgMapper warnMapper;
    private final AssetRepairMapper repairMapper;
    private final AssetRefMapper refMapper;
    private final AssetDictRefMapper dictRefMapper;
    private final OrgDataScopeService dataScope;

    /** 日志按资产分组: asset_code → 组内 id ASC (现算状态/持有人的次序前提) */
    public Map<String, List<AssetLogEntity>> logsByAsset() {
        Map<String, List<AssetLogEntity>> out = new LinkedHashMap<>();
        for (AssetLogEntity log : logMapper.selectList(
                Wrappers.<AssetLogEntity>lambdaQuery().orderByAsc(AssetLogEntity::getId))) {
            out.computeIfAbsent(log.getAssetCode(), k -> new ArrayList<>()).add(log);
        }
        return out;
    }

    /** live 台账全量, 创建时间倒序 + id 倒序稳定 (批次6.5 裁决: 业务单据表统一创建时间倒序) */
    public List<AssetItemEntity> liveItems() {
        return itemMapper.selectList(Wrappers.<AssetItemEntity>lambdaQuery()
                .orderByDesc(AssetItemEntity::getCreatedAt).orderByDesc(AssetItemEntity::getId));
    }

    /** live 行按编号定位 (软删行 @TableLogic 自动挡掉); 定位不到 = null */
    public AssetItemEntity liveByCode(String code) {
        String trimmed = OaTexts.trim(code);
        return trimmed.isEmpty() ? null
                : itemMapper.selectOne(Wrappers.<AssetItemEntity>lambdaQuery().eq(AssetItemEntity::getCode, trimmed));
    }

    /** 写后整键 items 段 (装配收 AssetMapping; B8a: prjNames 一趟装载, projectName 为 Q-C 显示格; 吃域内读闸) */
    public List<AssetItemView> itemViews() {
        return AssetMapping.itemViews(visibleItems(), prjNameIndex());
    }

    /** 域内读闸行集 (governance §12.2): 可见部门集 null=不受限照发全量; 受限按 org∈可见集裁
     *  (归属谓词单源: NULL/空串=无归属不可见, 不设「自己的行恒可见」例外) */
    private List<AssetItemEntity> visibleItems() {
        Set<Long> visible = dataScope.visibleDeptIdsOrNull();
        List<AssetItemEntity> rows = liveItems();
        if (visible == null) {
            return rows;
        }
        Set<String> deptIds = visible.stream().map(String::valueOf).collect(Collectors.toSet());
        return rows.stream().filter(a -> deptIds.contains(text(a.getOrg()))).toList();
    }

    /** 可见资产编号集 (日志/维修经 asset_code 一跳的裁剪源; null=不受限, 空集=全拒) */
    private Set<String> visibleAssetCodesOrNull() {
        if (dataScope.visibleDeptIdsOrNull() == null) {
            return null;
        }
        return visibleItems().stream().map(a -> text(a.getCode())).collect(Collectors.toSet());
    }

    /** 会话人自有资产 (GET /api/asset/self, 2026-11-15): holder 由日志现算, 与会话显示名
     *  归一后精确比对 (AssetHolderUtils 同判据); N=0 回空列表 (不报错)。
     *  shortcut: holder 是文本人名快照非 user id, 同名会串号; 升级=holder→user id 迁移 */
    public List<AssetItemView> selfItemViews() {
        String me = AssetHolderUtils.normalize(ActorUtils.nicknameOrEmpty());
        if (me.isEmpty()) {
            return List.of();
        }
        Map<String, List<AssetLogEntity>> logs = logsByAsset();
        return AssetMapping.itemViews(liveItems().stream()
                .filter(a -> me.equals(AssetHolderUtils.normalize(
                        AssetMapping.holderOf(logs.getOrDefault(text(a.getCode()), List.of())))))
                .toList(), prjNameIndex());
    }

    /** 当前会话账号在资产域的可见使用部门 id 集 (GET /api/asset/dept-scope, 建档/筛选候选过滤):
     *  null = 不受限 (全部档/admin); 否则可见部门集同源 OrgDataScopeService.visibleDeptIdsOrNull
     *  (空集 = 全拒, 与读侧行裁/写侧覆盖闸同一判据单源) */
    public AssetDeptScopeReadResult deptScope() {
        Set<Long> visible = dataScope.visibleDeptIdsOrNull();
        if (visible == null) {
            return new AssetDeptScopeReadResult(null);
        }
        return new AssetDeptScopeReadResult(visible.stream()
                .map(String::valueOf).sorted().toList());
    }

    /** prj_project code→name 全量索引 (Q-C 项目显示格; RefMapper 只读投影, 悬空回空串) */
    private Map<String, String> prjNameIndex() {
        Map<String, String> out = new LinkedHashMap<>();
        for (AssetRefMapper.PrjNameRef r : refMapper.prjNames()) {
            out.putIfAbsent(r.pcode(), r.pname());
        }
        return out;
    }

    /** bootstrap 用: 写后整键的 logs 段, Map 桥 (record 源 = {@link #logViews}) */
    public List<Map<String, Object>> assetLogs() {
        return logViews().stream().map(AssetQueryService::toMap).collect(Collectors.toList());
    }

    /** 写后整键的 logs 段, record 源 (照前端 AssetLog 逐键; 装配收 {@link AssetMapping}); 创建时间倒序 (批次6.5 裁决);
     *  受限账号经 asset_code 一跳按可见资产集裁 (软删资产的日志不在可见 live 集, 同裁) */
    public List<AssetLogView> logViews() {
        List<AssetLogEntity> rows = logMapper.selectList(Wrappers.<AssetLogEntity>lambdaQuery()
                .orderByDesc(AssetLogEntity::getCreatedAt).orderByDesc(AssetLogEntity::getId));
        Set<String> codes = visibleAssetCodesOrNull();
        if (codes != null) {
            rows = rows.stream().filter(l -> codes.contains(text(l.getAssetCode()))).toList();
        }
        return AssetMapping.logViews(rows);
    }

    /** 库存预警配置全量 (AS6 bootstrap 第三键 assetWarn; asset_cat ASC 稳定序) */
    public List<AssetWarnView> warnViews() {
        return warnMapper.selectList(Wrappers.<AssetWarnCfgEntity>lambdaQuery()
                        .orderByAsc(AssetWarnCfgEntity::getAssetCat)).stream()
                .map(w -> new AssetWarnView(w.getAssetCat(), w.getMinQty())).toList();
    }

    /** 维修记录行集 (AB2 bootstrap 第四键 assetRepairs): 送修日倒序 + id 倒序稳定;
     *  受限账号经 asset_code 一跳按可见资产集裁 (同 logViews 口径) */
    public List<AssetRepairView> repairViews() {
        List<AssetRepairEntity> rows = repairMapper.selectList(Wrappers.<AssetRepairEntity>lambdaQuery()
                .orderByDesc(AssetRepairEntity::getSentAt).orderByDesc(AssetRepairEntity::getId));
        Set<String> codes = visibleAssetCodesOrNull();
        if (codes != null) {
            rows = rows.stream().filter(r -> codes.contains(text(r.getAssetCode()))).toList();
        }
        return AssetMapping.repairViews(rows);
    }

    /** 出参 record → 老 LinkedHashMap 形状 (logViews 批量链 ::toMap 引用在用; AssetLogView 无 @JsonFilter, 共享 mapper 可用) */
    static Map<String, Object> toMap(Object view) {
        return OaJsonb.toMap(view);
    }

    /** 编号是否已被占用 (含软删行, 与 uk_asset_item_code 同口径; 入参须已 trim) */
    public boolean codeTaken(String code) {
        return itemMapper.countCodeAny(code) > 0;
    }

    /** 全表编号集 (含软删行; 导入批判重一次装载, 逐行查会 N 次全表扫) */
    public Set<String> takenCodes() {
        return new HashSet<>(itemMapper.allCodes());
    }

    /** 类别归一: 行 id (主)/dict_code/中文名三认 → 行 id 文本落库 (S3 刷轨; 数字旧码
     *  dict_value 退役, D4 裁决; V56 存量已刷轨), 认不出返回 '' (前端 W2 换 id 面同判据) */
    public String catIdOf(String cat) {
        return dictIdOf(AssetConstants.DICT_TYPE_CAT, cat);
    }

    /** 类别字典中文名「 / 」拼接 (导入校验句「可选：」段用) */
    public String catNames() {
        return labelsOf(AssetConstants.DICT_TYPE_CAT);
    }

    /** 使用部门归一 (V325 改认组织树): 部门 id 文本 (主)/精确中文名双认 → 部门 id 文本落库;
     *  认不出返回 '' (表单闸/导入绑定同判据; 字典 assetOrg 三认退役, 旧码 ZGS/01 不再认) */
    public String orgIdOf(String org) {
        String trimmed = OaTexts.trim(org);
        if (trimmed.isEmpty()) {
            return EMPTY;
        }
        for (AssetRefMapper.DeptRef d : refMapper.departments()) {
            if (trimmed.equals(String.valueOf(d.id())) || trimmed.equals(d.name())) {
                return String.valueOf(d.id());
            }
        }
        return EMPTY;
    }

    /** 部门 id→中文名索引 (台账 xlsx / 预览明细解显示名共用; 悬空 id 由调用方回退原值) */
    Map<String, String> orgLabels() {
        Map<String, String> out = new LinkedHashMap<>();
        for (AssetRefMapper.DeptRef d : refMapper.departments()) {
            out.put(String.valueOf(d.id()), d.name());
        }
        return out;
    }

    /** 字典 id→中文名索引 (启用行, 台账 xlsx / 预览明细解显示名共用; 与前端 assetDictRows 同集合) */
    Map<String, String> dictLabels(String type) {
        Map<String, String> out = new LinkedHashMap<>();
        for (AssetDictRefMapper.DictRow d : enabledRows(type)) {
            out.put(String.valueOf(d.id()), d.dictLabel());
        }
        return out;
    }

    /** 台账 xlsx 数据行 (POST /api/asset/ledger-export): 与前端 exportLedgerCsv 18 列同构 ——
     *  状态/持有人由日志现算 (AssetMapping 单源), org/cat/project 解显示名, 口径注释见 ledgerRow;
     *  行集吃域内读闸 (导出与列表同一白名单) */
    public List<AssetLedgerView> ledgerRows() {
        Map<String, List<AssetLogEntity>> logs = logsByAsset();
        Map<String, String> orgLabels = orgLabels();
        Map<String, String> catLabels = dictLabels(AssetConstants.DICT_TYPE_CAT);
        Map<String, String> prjNames = prjNameIndex();
        List<AssetLedgerView> out = new ArrayList<>();
        for (AssetItemEntity a : visibleItems()) {
            out.add(AssetMapping.ledgerRow(a, logs.getOrDefault(text(a.getCode()), List.of()),
                    orgLabels, catLabels, prjNames));
        }
        return out;
    }

    /** prj_project code→name 全量索引改为对内可读 (台账 xlsx 行装配 + 预览明细共用一趟装载) */
    Map<String, String> prjNames() {
        return prjNameIndex();
    }

    /** 部门中文名「 / 」拼接 (导入校验句「可选：」段用, V325 起吃组织树全量未删部门) */
    public String orgNames() {
        return refMapper.departments().stream().map(AssetRefMapper.DeptRef::name)
                .collect(Collectors.joining(AssetConstants.SEP_SLASH));
    }

    /** 字典归一单源 (S3 三认, V325 起只服务 cat): 启用行 id (主)/dict_code/中文名 → 行 id 文本;
     *  认不出 ''。dict_value 两位旧码退役不认 (V56 已刷轨); 空 dict_code 的行按 id/中文名照认 */
    private String dictIdOf(String type, String raw) {
        String trimmed = OaTexts.trim(raw);
        if (trimmed.isEmpty()) {
            return EMPTY;
        }
        for (AssetDictRefMapper.DictRow d : enabledRows(type)) {
            boolean idHit = trimmed.equals(String.valueOf(d.id()));
            boolean codeHit = hasText(d.dictCode()) && trimmed.equals(d.dictCode());
            if (idHit || codeHit || trimmed.equals(d.dictLabel())) {
                return String.valueOf(d.id());
            }
        }
        return EMPTY;
    }

    /** 启用行中文名「 / 」拼接 (校验句可选段) */
    private String labelsOf(String type) {
        return enabledRows(type).stream().map(AssetDictRefMapper.DictRow::dictLabel)
                .collect(Collectors.joining(AssetConstants.SEP_SLASH));
    }

    /** 启用行 (停用行不再认; 口径与排序照 DictService enabledRows, 投影在 {@link AssetDictRefMapper}) */
    private List<AssetDictRefMapper.DictRow> enabledRows(String type) {
        return dictRefMapper.enabledRows(type);
    }
}
