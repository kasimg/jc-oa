package com.jc.oa.hros.attendance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.attendance.entity.AttendanceCardWifiEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * hros_att_card_wifi mapper —— 单表 wrapper (红线 D19);
 * ssid+mac 查重走双列等值 (partial unique 兜底, 编辑排除自身)。
 */
@Mapper
public interface AttendanceCardWifiMapper extends BaseMapper<AttendanceCardWifiEntity> {
}
