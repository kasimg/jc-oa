package com.jc.oa.common.config;

import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.impl.SimpleFilterProvider;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.fasterxml.jackson.datatype.jsr310.deser.LocalDateDeserializer;
import com.fasterxml.jackson.datatype.jsr310.deser.LocalDateTimeDeserializer;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalDateSerializer;
import com.fasterxml.jackson.datatype.jsr310.ser.LocalDateTimeSerializer;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.permission.CustomerAliases;
import com.jc.oa.common.permission.FieldAclPropertyFilter;
import com.jc.oa.common.permission.MaskingSerializerModifier;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.PermissionPolicy;
import com.jc.oa.common.permission.RoleViewSource;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * JSON 序列化全局约定 (工程细化 §11.1):
 * 金额 BigDecimal → 字符串 (前端禁算术只展示, 计算恒后端);
 * 主键 bigint → 字符串 (超 JS Number.MAX_SAFE_INTEGER);
 * LocalDateTime → "yyyy-MM-dd HH:mm:ss"。全库 timestamptz 存 UTC, 显示 Asia/Shanghai。
 *
 * <p>PR4-4.2 起, 字段级脱敏 (HIDE/MASK) 也全局接线于此: 带 @Masked 字段的 DTO 序列化时
 * 自动过 fieldAcl 判定, 谁返回都生效、没法忘记调用 (改进文档⑧-2)。不带 @Masked 的对象
 * 零改写 (filter/modifier 查无规则即放行)。</p>
 */
@Configuration
public class JacksonConfig {

    @Bean
    public Jackson2ObjectMapperBuilderCustomizer oaJacksonCustomizer(PermissionPolicy policy,
            @Lazy RoleViewSource roleViews, @Lazy CustomerAliases aliases) {
        // @Lazy 断环: mapper ← builder ← customizer ← roleViewService ← sysadminStore ← mapper;
        // 代理在 filter/serializer 回调 (请求期) 才解析目标, 那时容器已建完
        DateTimeFormatter dateTime = OaTime.DATE_TIME;
        FieldAclPropertyFilter fieldAclFilter = new FieldAclPropertyFilter(policy, roleViews);
        MaskingSerializerModifier maskModifier = new MaskingSerializerModifier(policy, roleViews, aliases);
        return builder -> builder
                .serializerByType(Long.class, ToStringSerializer.instance)
                .serializerByType(Long.TYPE, ToStringSerializer.instance)
                .serializerByType(BigDecimal.class, ToStringSerializer.instance)
                .serializerByType(LocalDateTime.class, new LocalDateTimeSerializer(dateTime))
                .deserializerByType(LocalDateTime.class, new LocalDateTimeDeserializer(dateTime))
                // 部门启用/停用日期等 LocalDate 列 (V125) 默认无 JSR310 处理器, 不注册会 500
                .serializerByType(LocalDate.class, new LocalDateSerializer(OaTime.DATE))
                .deserializerByType(LocalDate.class, new LocalDateDeserializer(OaTime.DATE))
                .postConfigurer(mapper -> mapper.setFilterProvider(new SimpleFilterProvider()
                        .addFilter(PermissionConstants.FILTER_ID, fieldAclFilter)))
                .modules(new SimpleModule(PermissionConstants.MODULE_MASK) {
                    @Override
                    public void setupModule(SetupContext context) {
                        context.addBeanSerializerModifier(maskModifier);
                    }
                });
    }
}
