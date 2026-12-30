package com.jc.oa;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 统计/导出测试共用造数夹具: 显式时间戳直插 demand_main (把月归属与公式锚点钉死)。
 *
 * <p>at = {submittedAt, acceptedAt, finishedAt, closedAt} (任意项可空); ratings = 四维原始分
 * (null = 未评价, 此时综合分与验收时间均空); 处理说明随 finishedAt 落, 验收意见随评价落。</p>
 */
final class DemandStatsFixture {

    static final String NOTE_HANDLE = "处理说明";
    static final String NOTE_ACCEPT = "验收意见";

    private DemandStatsFixture() {
    }

    static long seed(JdbcTemplate jdbc, String code, String category, long submitterId,
            String submitterName, long handlerId, String handlerName, int status, String[] at,
            Integer workload, String dueDate, int[] ratings, boolean proxy) {
        Integer speed = ratings == null ? null : ratings[0];
        Integer professional = ratings == null ? null : ratings[1];
        Integer communication = ratings == null ? null : ratings[2];
        Integer overall = ratings == null ? null : ratings[3];
        BigDecimal avg = ratings == null ? null : BigDecimal.valueOf(
                (ratings[0] + ratings[1] + ratings[2] + ratings[3]) / 4.0)
                .setScale(1, RoundingMode.HALF_UP);
        return jdbc.queryForObject("""
                insert into demand_main (code, title, description, category, priority, due_date,
                    submitter_user_id, submitter_name, handler_user_id, handler_name, status,
                    submitted_at, accepted_at, finished_at, verified_at, closed_at, workload,
                    handle_note, accept_note, rating_speed, rating_professional, rating_communication,
                    rating_overall, rating_avg, proxy, attachments)
                values (?, ?, ?, ?, 2, ?::date, ?, ?, ?, ?, ?,
                    ?::timestamptz, ?::timestamptz, ?::timestamptz, ?::timestamptz, ?::timestamptz, ?,
                    ?, ?, ?, ?, ?, ?, ?, ?, '[]')
                returning id
                """, Long.class, code, code, "", category, dueDate, submitterId, submitterName,
                handlerId, handlerName, status, at[0], at[1], at[2],
                ratings == null ? null : at[3], at[3], workload,
                at[2] == null ? null : NOTE_HANDLE, ratings == null ? null : NOTE_ACCEPT,
                speed, professional, communication, overall, avg, proxy);
    }
}