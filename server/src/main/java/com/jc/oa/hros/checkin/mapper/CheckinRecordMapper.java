package com.jc.oa.hros.checkin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.checkin.entity.CheckinRecordEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * hros_checkin_record mapper —— 单表 wrapper (红线 D19): 本人当日记录 / 上一条 / 同点窗口计数。
 */
@Mapper
public interface CheckinRecordMapper extends BaseMapper<CheckinRecordEntity> {
}
