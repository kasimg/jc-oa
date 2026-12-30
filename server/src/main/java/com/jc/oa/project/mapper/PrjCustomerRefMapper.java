package com.jc.oa.project.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 项目行内客户显示字段反查 (B3, Q-C 跨域显示铁律首刀): projects 行由服务端解析
 * customerName/customerShort 进行, 前端禁拉客户主档拼显示 (bootstrap退役计划 §三.3)。
 *
 * <p>只读跨域投影 (总纲 19b, 读方自建单表投影不引对方模块实体), 禁写。</p>
 */
@Mapper
public interface PrjCustomerRefMapper {

    /** 全量客户显示名投影; 软删行不进 (悬空 customerId → 行字段空串, 与 customer 键 "" 同律);
     *  code 供 BR-PRO-9 闸 (PRJ-0036) 文案给建议代号 */
    @Select("select id, name, short_name, code from cus_customer where deleted = false")
    List<CustomerNameRef> customerNames();

    /** 按 id 集取客户显示名投影 (换客户留痕只查新旧两个客户, 不扫全量) */
    @Select("""
        <script>
        select id, name, short_name, code from cus_customer where deleted = false and id in
        <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>
        </script>
        """)
    List<CustomerNameRef> customerNamesByIds(@Param("ids") List<Long> ids);

    /** 客户对接人投影 (V295): 项目行按 id 现查姓名; 软删行不进 (读侧过滤悬空) */
    @Select("select id, customer_id, name from cus_customer_contact where deleted = false")
    List<CustomerContactRef> customerContacts();

    record CustomerNameRef(Long id, String name, String shortName, String code) {
    }

    record CustomerContactRef(Long id, Long customerId, String name) {
    }
}
