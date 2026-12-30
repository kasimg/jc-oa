package com.jc.oa.hros.recruitment.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.recruitment.entity.RecruitmentChannelEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * hros_rec_channel mapper —— 分页/查重全部单表 wrapper (红线 D19);
 * 渠道名查重走 name 列等值 (partial unique 兜底, 编辑排除自身)。
 */
@Mapper
public interface RecruitmentChannelMapper extends BaseMapper<RecruitmentChannelEntity> {
}
