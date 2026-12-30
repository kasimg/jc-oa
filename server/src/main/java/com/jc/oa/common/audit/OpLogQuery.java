package com.jc.oa.common.audit;

import static com.baomidou.mybatisplus.core.toolkit.Wrappers.lambdaQuery;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.web.PageSupport;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.common.audit.entity.SysOpLogEntity;

/**
 * sys_op_log 分页读 (轮6 ③): created_at DESC + id DESC; user/日期过滤。
 * 读权限点 = V37 种子 system:oplog:list (仅授 admin); 无会话读不到 (perm.has null 拒)。
 */
@Service
@RequiredArgsConstructor
public class OpLogQuery {

    private final SysOpLogMapper mapper;

    /** 分页 (size 上限走 PageSupport 夹取); 日期闭区间 [from 0 点, to 24 点) */
    @Transactional(readOnly = true)
    public OpLogPageView page(long page, long size, Long userId, LocalDate from, LocalDate to) {
        // 先求值成 null 安全局部量: wrapper 条件参数急切求值, 直接写 from.atStartOfDay() 在 from=null 时 NPE (F13)
        LocalDateTime fromTs = from != null ? from.atStartOfDay() : null;
        LocalDateTime toTs = to != null ? to.atTime(LocalTime.MAX) : null;
        Page<SysOpLogEntity> result = mapper.selectPage(
                PageSupport.of(page, size),
                lambdaQuery(SysOpLogEntity.class)
                        .eq(userId != null, SysOpLogEntity::getUserId, userId)
                        .ge(fromTs != null, SysOpLogEntity::getCreatedAt, fromTs)
                        .le(toTs != null, SysOpLogEntity::getCreatedAt, toTs)
                        .orderByDesc(SysOpLogEntity::getCreatedAt)
                        .orderByDesc(SysOpLogEntity::getId));
        List<OpLogPageView.Row> rows = result.getRecords().stream().map(OpLogQuery::rowOf).toList();
        return new OpLogPageView(result.getTotal(), rows);
    }

    private static OpLogPageView.Row rowOf(SysOpLogEntity r) {
        return new OpLogPageView.Row(r.getId(),
                r.getCreatedAt() == null ? OaConstants.EMPTY : OaTime.ISO.format(r.getCreatedAt()),
                r.getUserId(), OaTexts.text(r.getUserName()), OaTexts.text(r.getMethod()),
                OaTexts.text(r.getUri()), OaTexts.text(r.getParams()),
                Boolean.TRUE.equals(r.getOk()), OaTexts.text(r.getErrCode()),
                r.getCostMs() == null ? 0 : r.getCostMs(),
                OaTexts.text(r.getTraceId()), OaTexts.text(r.getIp()));
    }
}
