package com.jc.oa.common.base;

import com.jc.oa.common.base.OaTime;
import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import java.time.LocalDateTime;
import org.apache.ibatis.reflection.MetaObject;
import org.springframework.stereotype.Component;

/**
 * MyBatis-Plus 自动填充 (工程细化 §1.3): created_at/updated_at 恒填;
 * created_by/updated_by 从 Session (OperatorHolder) 取, 无会话留空。
 * 插入侧只填空值 (strictInsertFill); 更新侧覆盖写 (见 {@link #updateFill})。
 */
@Component
public class OaMetaObjectHandler implements MetaObjectHandler {

    @Override
    public void insertFill(MetaObject metaObject) {
        strictInsertFill(metaObject, OaConstants.CREATED_AT, LocalDateTime.class, OaTime.now());
        strictInsertFill(metaObject, OaConstants.UPDATED_AT, LocalDateTime.class, OaTime.now());
        Long operator = OperatorHolder.get();
        if (operator != null) {
            strictInsertFill(metaObject, OaConstants.CREATED_BY, Long.class, operator);
            strictInsertFill(metaObject, OaConstants.UPDATED_BY, Long.class, operator);
        }
    }

    /**
     * 更新侧覆盖写 (2026-11-07 拍板, 不用 strictUpdateFill): 「查出旧行 → 改字段 → updateById /
     * update(旧实体, wrapper)」时旧实体自带 updated_*, 只填空值会把旧值原样写回 —— 修改时间/修改人
     * 恒停首写。updated_at 每次覆盖为当前业务时刻; 有登录操作人才覆盖 updated_by, 无操作人
     * (定时任务/系统线程) 不动实体上的原值, 不覆盖成空。实体传 null 的 update(null, wrapper)
     * MP 不进本方法, 修改时间靠 wrapper 自己 set。
     */
    @Override
    public void updateFill(MetaObject metaObject) {
        overwriteUpdateFill(metaObject, OaConstants.UPDATED_AT, LocalDateTime.class, OaTime.now());
        Long operator = OperatorHolder.get();
        if (operator != null) {
            overwriteUpdateFill(metaObject, OaConstants.UPDATED_BY, Long.class, operator);
        }
    }

    /** 单字段覆盖写: 字段匹配口径同 strictUpdateFill (标了 UPDATE 类填充且属性类型一致才写), 区别只在有值也覆盖 */
    private void overwriteUpdateFill(MetaObject metaObject, String field, Class<?> type, Object value) {
        boolean filled = findTableInfo(metaObject).getFieldList().stream().anyMatch(f -> f.isWithUpdateFill()
                && f.getProperty().equals(field) && type.equals(f.getPropertyType()));
        if (filled) {
            setFieldValByName(field, value, metaObject);
        }
    }
}
