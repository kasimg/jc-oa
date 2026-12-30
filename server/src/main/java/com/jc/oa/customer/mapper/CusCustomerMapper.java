package com.jc.oa.customer.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.customer.entity.CusCustomerEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * cus_customer mapper (单表简单查走 wrapper, §2.6-8)。
 * 原四条派生列聚合 (关联项目数 / 累计应收, 只读他域 prj_project / fin_receivable) 2026-11-07 数据域清欠期②
 * 拍板 Q13 删除: 前端 web/app 零消费、列表行包早已裁掉, 写端点返回体 projects/ar 两键随之删除。
 * 别名坑 (他处 mapper 注释援引, 保留): 自定义 @Select 的别名一律用小写单词 (cid/cnt/total) ——
 * PG 会把未加引号的别名折叠成小写, 且 Map 结果的键不做驼峰映射, 用 xxx_yyy 别名会拿到全小写键, 属静默坑。
 */
@Mapper
public interface CusCustomerMapper extends BaseMapper<CusCustomerEntity> {
}
