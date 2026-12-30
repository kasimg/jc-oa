package com.jc.oa.project.dto;

import java.util.List;

/**
 * 日报行出参 ({date,sup,by,quality,remark,items,heads}, report_date DESC + id DESC)。
 * 汇总单轨 (2026-10-18 定案): supplier_id IS NULL 的行 sup 输出哨兵 '__ALL__'
 * (ProjectConstants.DAILY_ALL, 与前端 biz/daily.ts DAILY_ALL 跨端字面一致)。
 * items/heads 是 qty/people 载体 JSONB 还原的动态结构, 保 Object 不具名化 (invFiles 同款)。
 */
public record ProjectDailyView(String date, String sup, String by, Object quality, String remark,
        List<Object> items, Object heads) {
}
