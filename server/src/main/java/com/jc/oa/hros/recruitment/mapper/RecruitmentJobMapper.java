package com.jc.oa.hros.recruitment.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.recruitment.entity.RecruitmentJobEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * hros_rec_job mapper —— 分页/查重全部单表 wrapper (红线 D19);
 * 岗位名 (org hros_position) 与已投候选人数 (hros_rec_candidate) 由服务层
 * 走 RecruitmentPositionRefMapper 只读反查 + 本域聚合拼列, 不在此 join 跨域表。
 */
@Mapper
public interface RecruitmentJobMapper extends BaseMapper<RecruitmentJobEntity> {
}
