package com.jc.oa.kbfile.mapping;

import static com.jc.oa.common.base.OaConstants.EMPTY;
import static com.jc.oa.common.base.OaTexts.text;

import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.kbfile.dto.KbFileAssignView;
import com.jc.oa.kbfile.dto.KbFileItemView;
import com.jc.oa.kbfile.dto.KbFileRowView;
import com.jc.oa.kbfile.entity.KbFileEntity;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 公司资料域读映射单源 (照 CustomerMapping 先例): DB 列 ↔ 行键的口径全集中在这里。
 * 可空文本归一 "" / 时间 OaTime.DATE_TIME / files JSONB 解析缺失或坏值退化 []
 * (前端 v-for 不吃 null, 坏行告警不炸整站 —— 兜容错非失败)。
 */
public final class KbFileMapping {


    private KbFileMapping() {
    }

    /** 单行装配 (canDownload 展示提示、上传人显示名与当前部门由调用方按会话/主数据算) */
    public static KbFileRowView row(KbFileEntity e, boolean canDownload, String createdByName,
            Long createdByDeptId, String createdByDeptName) {
        return new KbFileRowView(e.getId(), text(e.getTitle()), text(e.getCat()), text(e.getNote()),
                files(e.getFiles()), assign(e.getAssign()), canDownload, e.getCreatedBy(),
                text(createdByName), createdByDeptId, text(createdByDeptName),
                dateTime(e.getCreatedAt()), dateTime(e.getUpdatedAt()));
    }

    /** assign JSONB → 具名视图 (null/缺失 → 空分配未分配态; 坏值抛, OaJsonb 严格口径同 files) */
    public static KbFileAssignView assign(String raw) {
        KbFileAssignView view = OaJsonb.readOrNull(raw, KbFileAssignView.class);
        return view == null ? KbFileAssignView.empty() : view.compact();
    }

    /** 附件 JSONB → 具名行集 (CustomerMapping.files 同口径; 坏值抛, OaJsonb 严格口径 Q10) */
    public static List<KbFileItemView> files(String raw) {
        return OaJsonb.readList(raw, KbFileItemView.class).stream()
                .map(KbFileItemView::compact).toList();
    }

    private static String dateTime(LocalDateTime value) {
        return value == null ? EMPTY : OaTime.DATE_TIME.format(value);
    }
}
