package com.jc.oa.hros.recruitment.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.recruitment.entity.RecruitmentTalentpoolEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * hros_rec_talentpool mapper —— 分页/查重单表 wrapper (红线 D19);
 * 标签筛选走 JSONB 包含算子 (SQL 尾巴进域常量, 同 SQL_LIMIT_ONE 收编口径);
 * 候选人姓名/档位拼列由服务层本域批查, 关键字筛选先行批查候选人 id 再 in 过滤
 * (沙箱演示量级, 维表反查口径同 positionNames 全量单查)。
 */
@Mapper
public interface RecruitmentTalentpoolMapper extends BaseMapper<RecruitmentTalentpoolEntity> {
}
