package com.jc.oa.inquiry.mapper;

import com.jc.oa.inquiry.InquiryConstants;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 客户档案只读投影 (跨域反查走消费域 RefMapper, 禁写) */
@Mapper
public interface InquiryCustomerRefMapper {

    @Select("select id, name from cus_customer where id = #{id} and deleted = false limit 1")
    CustomerRefRow byId(@Param(InquiryConstants.PARAM_ID) Long id);

    record CustomerRefRow(Long id, String name) {
    }
}
