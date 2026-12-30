package com.jc.oa.settle.dto;

import java.util.List;

/**
 * 移动端待办两桶: pending = 待我办 (链上 1 待商务 / 3 待总经办 / 4 待财务, 按行级资格过滤;
 * 2 待供应商不出 app —— 供应商环节一律 PC/门户), mine = 我发起 (含草稿/回退/在途,
 * actions 为发起人动作)。同一行可两桶同现 (发起人恰为当前节点审批人), 各自 actions 独立计算。
 */
public record SettleMyTasksView(List<SettleMyTaskView> pending, List<SettleMyTaskView> mine) {
}
