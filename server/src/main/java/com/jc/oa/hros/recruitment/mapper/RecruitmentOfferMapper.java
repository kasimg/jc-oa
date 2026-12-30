package com.jc.oa.hros.recruitment.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.recruitment.entity.RecruitmentOfferEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * hros_rec_offer mapper —— 分页/查重/计数全部单表 wrapper (红线 D19);
 * 候选人姓名拼列由服务层本域批查 (同面试视图口径), 不在此 join。
 */
@Mapper
public interface RecruitmentOfferMapper extends BaseMapper<RecruitmentOfferEntity> {
}
