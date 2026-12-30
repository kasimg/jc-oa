package com.jc.oa.fin.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.fin.entity.BankParseRuleEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * bank_parse_rule mapper (E4 起本域读写两用: 规则 CRUD + 导入批次取规则)。
 * 单表查走 wrapper, 零 XML; 排序 (契约 §1: id ASC) 在 service 组装。
 */
@Mapper
public interface BankParseRuleMapper extends BaseMapper<BankParseRuleEntity> {
}
