package com.jc.oa.fin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.fin.entity.BankFlowMatchEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * bank_flow_match mapper (E4 核销写入)。读侧的 live 关系整表装载走 FinRefMapper.liveMatches
 * (跨表 Map 形状, 只归 D-fin 读契约); 本 mapper 只做单行存在性检查与插入。
 */
@Mapper
public interface BankFlowMatchMapper extends BaseMapper<BankFlowMatchEntity> {
}
