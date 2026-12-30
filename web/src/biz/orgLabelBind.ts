// 员工标签挂人批量圈选规则 (纯规则层): 按部门 (含下级) / 按职务命中候选, 与已选名单去重后尾部追加。
// A1: biz 禁 import data 的值 —— 这里只 import type, 命中集合由视图层算好传入。
import type { PersonCandidateRow } from '@/data/personSource'

interface LabelPickResult { ids: string[]; added: number; skipped: number }

/**
 * 批量加入名单: 命中 = departmentId ∈ deptIds 或 jobPositionId 非空且 ∈ jobIds;
 * 与 picked 去重后按 rows 原顺序追加末尾, picked 原顺序与内容不变。
 * added = 新增数, skipped = 命中里已在名单的数量; 两集合都空 = 原样返回。
 */
export function mergeLabelPicks(
  rows: readonly PersonCandidateRow[],
  picked: readonly string[],
  deptIds: ReadonlySet<string>,
  jobIds: ReadonlySet<string>,
): LabelPickResult {
  if (deptIds.size === 0 && jobIds.size === 0) {
    return { ids: [...picked], added: 0, skipped: 0 }
  }
  const pickedSet = new Set(picked)
  const ids = [...picked]
  let added = 0
  let skipped = 0
  for (const r of rows) {
    const hit = deptIds.has(r.departmentId)
      || (r.jobPositionId !== '' && jobIds.has(r.jobPositionId))
    if (!hit) continue
    if (pickedSet.has(r.employeeId)) {
      skipped += 1 // 命中但已在名单: 不重复追加, 只计数
      continue
    }
    pickedSet.add(r.employeeId)
    ids.push(r.employeeId)
    added += 1
  }
  return { ids, added, skipped }
}