package com.jc.oa.hros.social.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.social.entity.SocialRecordEntity;
import org.apache.ibatis.annotations.Mapper;

/** hros_soc_record mapper —— 台账桩单表 wrapper 为主 (红线 19), 无聚合/@Select。 */
@Mapper
public interface SocialRecordMapper extends BaseMapper<SocialRecordEntity> {
}
