package com.jc.oa.hros.recruitment.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.recruitment.entity.RecruitmentStageLogEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * hros_rec_stage_log mapper —— append-only (红线 D18): 只暴露 insert 与按候选人查行
 * (单表 wrapper), 代码侧禁 update/delete 调用。
 */
@Mapper
public interface RecruitmentStageLogMapper extends BaseMapper<RecruitmentStageLogEntity> {
}
