package com.jc.oa.hros.personnel.service;

import com.jc.oa.hros.personnel.enums.WorkStatusEnum;
import com.jc.oa.hros.personnel.enums.WorkTypeEnum;
import java.util.Arrays;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 人事词表只读窗口 (2026-11-07 域边界从严刀期3包H): 在职状态 (统计五档) / 用工性质 (全量) 两套「码 + 文案」
 * 词表的跨域开口 —— 消费域 stats 看板分布行 (各档 0 也出行) 经此取词表, 不再 import personnel 枚举。
 * 纯委托 {@link WorkStatusEnum#statsValues} / {@link WorkTypeEnum} (词表单源在枚举, 本窗口不复制), 顺序 = 枚举声明序;
 * 无 DB, 只读, 禁写。
 */
@Service
public class PersonnelVocabularyQuery {

    /** 词表行 (码 + 文案) */
    public record TermRow(int code, String text) {
    }

    /** 在职状态统计用词表 (五档, 剔除放弃入职; 与 personnel/employee-stats 同一份统计用状态清单) */
    @Transactional(readOnly = true)
    public List<TermRow> statsWorkStatuses() {
        return WorkStatusEnum.statsValues().stream().map(v -> new TermRow(v.code(), v.text())).toList();
    }

    /** 用工性质全量词表 (WorkTypeEnum 声明序) */
    @Transactional(readOnly = true)
    public List<TermRow> workTypes() {
        return Arrays.stream(WorkTypeEnum.values()).map(v -> new TermRow(v.code(), v.text())).toList();
    }
}
