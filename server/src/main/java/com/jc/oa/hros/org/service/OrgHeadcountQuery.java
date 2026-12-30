package com.jc.oa.hros.org.service;

import java.util.List;

/**
 * 岗位在岗计数咨询端口 (2026-11-07 域边界从严刀, OrgFactHandler 同款翻转):
 * org 定义咨询端口, personnel 实现 (PersonnelHeadcountQuery), org 是内核,
 * 反向依赖业务域只有让 import 消失一条路。依赖方向保持 personnel→org (实现接口),
 * org 不知晓具体实现方; 员工在岗计数口径属人事域 (总纲 19b 有口径归归属域),
 * SQL 单源仍在 personnel/mapper/PersonnelEmployeeMapper, 本端口只把出参换成 org 自有 record。
 */
public interface OrgHeadcountQuery {

    /** 岗位 × 在职状态计数行 (work_status 口径见 personnel 域 WorkStatusEnum) */
    record PositionStatusRow(long positionId, int workStatus, long cnt) {
    }

    /** 全量岗位 × 在职状态计数 (一次分组查询, 禁逐行 N+1; 只读) */
    List<PositionStatusRow> positionStatusCounts();

    /** 该岗位在职员工数 (试用/正式/待离职; 职级范围变更 relatedCount, 随调用方写事务同读) */
    long activeCountOfPosition(long positionId);
}
