package com.jc.oa.msg.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.msg.entity.SysPushDeviceEntity;
import org.apache.ibatis.annotations.Mapper;

/** sys_push_device 读写 (单表 wrapper; 本仓无 push XML)。 */
@Mapper
public interface PushDeviceMapper extends BaseMapper<SysPushDeviceEntity> {
}
