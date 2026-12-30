package com.jc.oa.common.job.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.job.dto.JobView;
import com.jc.oa.common.job.JobConstants;
import com.jc.oa.common.job.JobErrorCode;
import com.jc.oa.common.job.entity.SysJobEntity;
import com.jc.oa.common.job.entity.SysJobRunEntity;
import com.jc.oa.common.job.mapper.SysJobMapper;
import com.jc.oa.common.job.mapper.SysJobRunMapper;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 定时任务读服务 (管理面): 任务列表 + 执行历史。
 * 纯读, 类级 readOnly 事务 (红线 19c)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class JobQueryService {

    private final SysJobMapper jobMapper;
    private final SysJobRunMapper runMapper;

    /** 全部任务 (按 id 升序 = 迁移种子序, 与页面视觉序一致) */
    public JobView.ListResult list() {
        List<JobView.Row> rows = jobMapper.selectList(Wrappers.<SysJobEntity>lambdaQuery()
                        .orderByAsc(SysJobEntity::getId))
                .stream().map(JobView.Row::of).toList();
        return new JobView.ListResult(rows);
    }

    /** 某任务的执行历史 (最近 {@link JobConstants#RUN_KEEP} 条, id 倒序) */
    public JobView.RunListResult runs(Long jobId) {
        JobErrorCode.JOB_NOT_FOUND.require(jobMapper.selectById(jobId));
        List<JobView.RunRow> rows = runMapper.selectList(Wrappers.<SysJobRunEntity>lambdaQuery()
                        .eq(SysJobRunEntity::getJobId, jobId)
                        .orderByDesc(SysJobRunEntity::getId)
                        .last(String.format(JobConstants.SQL_LIMIT_TEMPLATE, JobConstants.RUN_KEEP)))
                .stream().map(JobView.RunRow::of).toList();
        return new JobView.RunListResult(rows);
    }

    /** 单行 (可空; 管理面回读用) */
    public SysJobEntity findOrNull(Long id) {
        return id == null ? null : jobMapper.selectById(id);
    }

    /** cron 是否合法 (6 位含秒, Spring 口径) */
    public static boolean cronValid(String cron) {
        return OaTexts.hasText(cron) && CronExpression.isValidExpression(cron);
    }

    /** 下一触发时刻 (cron 非法返回 null); 供保存时重算 next_fire_time */
    public static LocalDateTime nextOf(String cron) {
        if (!cronValid(cron)) {
            return null;
        }
        return CronExpression.parse(cron).next(OaTime.now());
    }
}
