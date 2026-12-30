package com.jc.oa.hros.recruitment.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.recruitment.entity.RecruitmentInterviewEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * hros_rec_interview mapper —— 按候选人查行 / 全局视角分页 / 已完成计数全部单表 wrapper
 * (红线 D19); 候选人姓名与职位名由服务层批查拼列 (维表反查单源, 禁 join 大表)。
 */
@Mapper
public interface RecruitmentInterviewMapper extends BaseMapper<RecruitmentInterviewEntity> {
}
