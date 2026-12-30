package com.jc.oa.common.base.handler;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import com.jc.oa.common.base.OaTime;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.MappedTypes;

/**
 * LocalDateTime ↔ timestamptz 类型处理器。
 * PG 驱动禁直转 timestamptz→LocalDateTime (歧义), 统一经 instant 以业务时区
 * ({@link OaTime#ZONE}) 对称换算: 写 = 本地墙钟 → UTC instant, 读 = UTC instant → 本地墙钟,
 * 满足 §11.1 "全库 timestamptz 存 UTC, 显示 Asia/Shanghai"。
 * 不走 Timestamp.valueOf/toLocalDateTime 的 JVM 默认时区捷径 —— 机器时区一变读写即偏。
 */
@MappedTypes(LocalDateTime.class)
public class TimestamptzTypeHandler extends BaseTypeHandler<LocalDateTime> {

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, LocalDateTime parameter,
            JdbcType jdbcType) throws SQLException {
        ps.setTimestamp(i, Timestamp.from(parameter.atZone(OaTime.ZONE).toInstant()));
    }

    @Override
    public LocalDateTime getNullableResult(ResultSet rs, String columnName) throws SQLException {
        Timestamp ts = rs.getTimestamp(columnName);
        return ts == null ? null : LocalDateTime.ofInstant(ts.toInstant(), OaTime.ZONE);
    }

    @Override
    public LocalDateTime getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        Timestamp ts = rs.getTimestamp(columnIndex);
        return ts == null ? null : LocalDateTime.ofInstant(ts.toInstant(), OaTime.ZONE);
    }

    @Override
    public LocalDateTime getNullableResult(CallableStatement cs, int columnIndex)
            throws SQLException {
        Timestamp ts = cs.getTimestamp(columnIndex);
        return ts == null ? null : LocalDateTime.ofInstant(ts.toInstant(), OaTime.ZONE);
    }
}
