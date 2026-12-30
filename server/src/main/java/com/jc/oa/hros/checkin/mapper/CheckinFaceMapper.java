package com.jc.oa.hros.checkin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.checkin.entity.CheckinFaceEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * hros_checkin_face mapper —— 单表 wrapper (红线 D19): 按员工取在用底片 (partial unique 兜底唯一)。
 */
@Mapper
public interface CheckinFaceMapper extends BaseMapper<CheckinFaceEntity> {
}
