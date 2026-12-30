package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMonthEntity;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMonthMapper;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 考勤组×月封账态读服务 (V292 方案 v2 第二刀): 封账态唯一业务载体 hros_att_group_month 的单表读口。
 * 未删行内 (group_id, stat_year, stat_month) 唯一, 单行取数 selectOne + SQL_LIMIT_ONE;
 * 读面/锁闸/通知闸共用, 禁在本类做写。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class AttendanceGroupMonthQueryService {

    private final AttendanceGroupMonthMapper groupMonthMapper;

    /** 组×年×月封账行 (可空语义: null = 未封账/未建行; 组 id 空折 null) */
    public AttendanceGroupMonthEntity findOrNull(Long groupId, int statYear, int statMonth) {
        if (groupId == null) {
            return null;
        }
        return groupMonthMapper.selectOne(Wrappers.<AttendanceGroupMonthEntity>lambdaQuery()
                .eq(AttendanceGroupMonthEntity::getGroupId, groupId)
                .eq(AttendanceGroupMonthEntity::getStatYear, statYear)
                .eq(AttendanceGroupMonthEntity::getStatMonth, statMonth)
                .last(OaConstants.SQL_LIMIT_ONE));
    }

    /** 组×年×月是否已封账 (无行 = 未封账) */
    public boolean isSealed(Long groupId, int statYear, int statMonth) {
        AttendanceGroupMonthEntity row = findOrNull(groupId, statYear, statMonth);
        return row != null && Boolean.TRUE.equals(row.getSealed());
    }

    /** 该年该月全部已封账行 (读面批量带出 sealedAt; 空表 = 无组封账) */
    public List<AttendanceGroupMonthEntity> sealedRows(int statYear, int statMonth) {
        return groupMonthMapper.selectList(Wrappers.<AttendanceGroupMonthEntity>lambdaQuery()
                .eq(AttendanceGroupMonthEntity::getStatYear, statYear)
                .eq(AttendanceGroupMonthEntity::getStatMonth, statMonth)
                .eq(AttendanceGroupMonthEntity::getSealed, Boolean.TRUE));
    }

    /** 该年该月已封账组 id 集 (矩阵/通知锁判批量口径) */
    public Set<Long> sealedGroupIds(int statYear, int statMonth) {
        return sealedRows(statYear, statMonth).stream()
                .map(AttendanceGroupMonthEntity::getGroupId)
                .collect(Collectors.toSet());
    }
}