package com.jc.oa.kbfile.service;

import static com.jc.oa.common.base.OaTexts.hasText;
import static com.jc.oa.common.base.OaTexts.text;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.file.FileStore;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.web.CommonErrorCode;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.kbfile.KbFileConstants;
import com.jc.oa.kbfile.KbFileErrorCode;
import com.jc.oa.kbfile.dto.KbFileAssignBatchRequest;
import com.jc.oa.kbfile.dto.KbFileAssignBatchView;
import com.jc.oa.kbfile.dto.KbFileAssignRequest;
import com.jc.oa.kbfile.dto.KbFileAssignView;
import com.jc.oa.kbfile.dto.KbFileDeleteView;
import com.jc.oa.kbfile.dto.KbFileItemView;
import com.jc.oa.kbfile.dto.KbFileSaveRequest;
import com.jc.oa.kbfile.dto.KbFileSaveView;
import com.jc.oa.kbfile.entity.KbFileEntity;
import com.jc.oa.kbfile.mapping.KbFileMapping;
import com.jc.oa.kbfile.mapper.KbFileMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 公司资料写服务 (KB4, 任务计划 2026-10-19 刀④): 新增/编辑合一 (save)、分配 (assign/assignBatch)
 * 与删除 (remove 双语义)。
 *
 * <p>删除双语义: 当前用户 = 该行 created_by → 删自己的无需权限点; 否则要求
 * {@code kbfile.deleteAny} —— 动态判走 {@link PointGate#holds}, 与写闸同源;
 * 双语义都不满足 → AUTH-403。端点因此不挂 @RequiresPoint, 走 NO_GATE_PATHS 生成器登记 +
 * ArchUnit WRITE_ENDPOINT_ALLOWLIST 双登记, 方法内动态判。</p>
 *
 * <p>物理删: 删行 + files 数组逐 path 调 {@link FileStore#delete}; 先删库后删盘,
 * 盘删不到记 log 不回滚 (孤儿文件可容忍)。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KbFileWriteService {

    private final KbFileMapper mapper;
    private final PointGate gate;
    private final FileStore store;
    private final KbFileQueryService queryService;

    /** 新增/编辑合一: 必填/长度全过才落库; 编辑不改 created_by/created_at (updateById 不带即不动) */
    @Transactional
    public KbFileSaveView save(KbFileSaveRequest req) {
        String title = OaTexts.trim(req.title());
        if (title.isEmpty()) {
            throw KbFileErrorCode.TITLE_EMPTY.of();
        }
        if (title.length() > KbFileConstants.TITLE_MAX) {
            throw KbFileErrorCode.TITLE_TOO_LONG.of(KbFileConstants.TITLE_MAX);
        }
        String cat = OaTexts.trim(req.cat());
        if (cat.isEmpty()) {
            throw KbFileErrorCode.CAT_EMPTY.of();
        }
        String filesJson = toJson(filesOf(req.files()));
        KbFileEntity row;
        if (!hasText(req.id())) {
            row = new KbFileEntity();
            row.setTitle(title);
            row.setCat(cat);
            row.setNote(text(req.note()));
            row.setFiles(filesJson);
            mapper.insert(row);
        } else {
            row = requireLive(Long.parseLong(OaTexts.trim(req.id())));
            row.setTitle(title);
            row.setCat(cat);
            row.setNote(text(req.note()));
            row.setFiles(filesJson);
            mapper.updateById(row);
        }
        return new KbFileSaveView(queryService.views(List.of(row)).get(0));
    }

    /**
     * 行级下载分配 (任务计划 2026-12-15; 2026-12-22 加 roleIds): 三维已配维度 AND 判定在闸侧
     * (KbFileAssignGate), 本方法只规整落库。save 不动 assign 列 (updateById null 跳过)。
     */
    @Transactional
    public KbFileSaveView assign(KbFileAssignRequest req) {
        // 空 id 折 0 → requireLive 查无抛 KBF-0003 (取行 require 单行式, 免 if+throw 规则块 —— 红线 I-24)
        long id = hasText(req.id()) ? Long.parseLong(OaTexts.trim(req.id())) : 0L;
        KbFileEntity row = requireLive(id);
        applyAssign(row, req.deptIds(), req.userIds(), req.roleIds());
        mapper.updateById(row);
        return new KbFileSaveView(queryService.views(List.of(row)).get(0));
    }

    /** 批量下载分配: 所选行统一覆盖为同一份分配; 任一行查无 → KBF-0003 整批回滚 (单事务) */
    @Transactional
    public KbFileAssignBatchView assignBatch(KbFileAssignBatchRequest req) {
        List<Long> ids = KbFileErrorCode.NOT_FOUND.requireNonEmpty(batchIdsOf(req.ids()));
        List<KbFileEntity> rows = new ArrayList<>(ids.size());
        for (long id : ids) {
            KbFileEntity row = requireLive(id);
            applyAssign(row, req.deptIds(), req.userIds(), req.roleIds());
            rows.add(row);
        }
        rows.forEach(mapper::updateById);
        return new KbFileAssignBatchView(queryService.views(rows));
    }

    /** 分配列写库 (JSONB 三维: 部门/员工/角色; null 规整空去重) */
    private static void applyAssign(KbFileEntity row, List<Long> deptIds, List<Long> userIds,
            List<Long> roleIds) {
        row.setAssign(OaJsonb.write(new KbFileAssignView(idsOf(deptIds), idsOf(userIds),
                idsOf(roleIds))));
    }

    /** 批量 id 列表规整: null → 空, 去空白项, 去重保序 (空串/非法由查无折 KBF-0003) */
    private static List<Long> batchIdsOf(List<String> raw) {
        if (raw == null) {
            return List.of();
        }
        return raw.stream().filter(OaTexts::hasText).map(OaTexts::trim)
                .map(Long::parseLong).distinct().toList();
    }

    /** id 列表规整: null → 空, 去 null 去重 (字段级规整非多行规则; 不存在 id 容忍 —— 闸侧永不命中) */
    private static List<Long> idsOf(List<Long> raw) {
        return raw == null ? List.of() : raw.stream().filter(Objects::nonNull).distinct().toList();
    }

    /**
     * 删除双语义 (见类注释): 删自己的 / 持 deleteAny 删任意人; 双语义都不满足 → AUTH-403。
     * 行必须 live (KBF-0003 白名单方向); 物理删行 + 逐附件删盘 (盘失败 log 不阻断)。
     */
    @Transactional
    public KbFileDeleteView remove(long id) {
        KbFileEntity row = requireLive(id);
        boolean owner = row.getCreatedBy() != null && row.getCreatedBy().equals(ActorUtils.idOrNull());
        if (!owner && !gate.holds(KbFileConstants.DELETE_ANY_POINT)) {
            throw CommonErrorCode.FORBIDDEN.of();
        }
        List<KbFileItemView> files = KbFileMapping.files(row.getFiles());
        if (mapper.deletePhysically(id) <= 0) {
            throw KbFileErrorCode.NOT_FOUND.of();
        }
        files.forEach(f -> store.delete(f.path()));
        return new KbFileDeleteView(id);
    }

    /** live 行定位 (deleted=false 由 @TableLogic 语义在物理删 SQL 手写; selectById 自带) */
    private KbFileEntity requireLive(long id) {
        return KbFileErrorCode.NOT_FOUND.require(mapper.selectById(id));
    }

    /** 入参数组规整 (compact 折 null 默认); null → 空数组 (新增可不带附件, 可后补) */
    private static List<KbFileItemView> filesOf(List<KbFileItemView> raw) {
        return raw == null ? List.of() : raw.stream().map(KbFileItemView::compact).toList();
    }

    /** files 数组 → JSONB 原文 (规整形状不该失败; 失败抛, OaJsonb 写链同规) */
    private static String toJson(List<KbFileItemView> files) {
        return OaJsonb.write(files);
    }

}