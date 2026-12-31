// 标签挂人回显与搜索 (2026-11-16 杂项修复刀2) — 钉四件事:
//   ① 挂人抽屉候选源单源 = personSource (PERSON_ARCHIVE + ensurePersonBoot), 不再借薪酬域
//      SAL_EMPLOYEES/loadPayrollEmployees (旧借路 2026-11-15 已把 payroll 改道, 本刀直接消费);
//   ② 打开抽屉先拉已挂名单 (loadEmployeeLabelEmployees) 预勾选, 有换标签竞态守卫;
//   ③ 挂人抽屉换多选框 (2026-11-25 刀④): 选项词面「姓名 · 部门」, 打字筛选/工具栏由 MultiSelect 承接;
//   ④ 后端读端点契约: GET /org/employee-labels/{id}/employees 回 {rows: [id...]}, 非数字/查无折空集。
//   ⑤ 批量加入 (2026-11-26): 按部门 (含下级) / 按职务命中候选, 与已选去重后尾部追加 (biz 纯规则)。
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it, vi } from 'vitest'
import { mergeLabelPicks } from '@/biz/orgLabelBind'
import type { PersonCandidateRow } from '@/data/personSource'

vi.stubEnv('VITE_API_DOMAINS', 'mock')

const web = (f: string): string => readFileSync(resolve(import.meta.dirname, '..', f), 'utf8')
const server = (f: string): string =>
  readFileSync(resolve(import.meta.dirname, '../../server/src/main/java', f), 'utf8')

describe('挂人抽屉候选源 (①②③)', () => {
  const view = web('src/views/orglabels/index.vue')

  it('候选只吃 personSource, 薪酬借路零残留', () => {
    expect(view).toContain("from '@/data/personSource'")
    expect(view).toContain('PERSON_ARCHIVE')
    expect(view).toContain('ensurePersonBoot')
    expect(view).not.toContain('SAL_EMPLOYEES')
    expect(view).not.toContain('loadPayrollEmployees')
  })

  it('打开抽屉拉已挂名单预勾选, 并有换标签竞态守卫', () => {
    expect(view).toContain('loadEmployeeLabelEmployees')
    expect(view).toContain('bindIds.value = ids')
    expect(view).toMatch(/bindTarget\.value\.id === row\.id/)
  })

  it('抽屉换多选框: 选项词面「姓名 · 部门」, 筛选/工具栏由 MultiSelect 承接', () => {
    expect(view).toContain("import MultiSelect from '@/components/MultiSelect.vue'")
    expect(view).toContain('<MultiSelect')
    expect(view).toContain('bindOptions')
    expect(view).toMatch(/`\$\{r\.empName\} · \$\{r\.departmentName\}`/)
    expect(view).not.toContain('bindKeyword')
  })

  it('保存仍走整批覆盖写 (bindEmployeeLabel 语义未动)', () => {
    expect(view).toContain('bindEmployeeLabel(src.id, [...bindIds.value])')
  })
})

describe('已挂名单读端点 (④)', () => {
  it('controller 有 /employee-labels/{id}/employees 且过 ReadGate 同键', () => {
    const ctrl = server('com/jc/oa/hros/org/controller/OrgReadController.java')
    expect(ctrl).toContain('@GetMapping("/employee-labels/{id}/employees")')
    expect(ctrl).toContain('employeeIdsOf(OrgIdUtils.parseOrNull(id))')
    expect(ctrl).toContain('EmployeeLabelEmployeesReadResult::new')
  })

  it('query 服务: null/非数字 id 折空集, 只查 rel 表 (deleted 由 @TableLogic 兜)', () => {
    const svc = server('com/jc/oa/hros/org/service/OrgEmployeeLabelQueryService.java')
    expect(svc).toContain('public List<Long> employeeIdsOf(Long labelId)')
    expect(svc).toMatch(/if \(labelId == null\) \{\s*return List\.of\(\);/)
    expect(svc).toContain('OrgEmployeeLabelRelEntity::getLabelId')
  })

  it('读壳挂 @PolicyKey 同键 (不新造权限点)', () => {
    const dto = server('com/jc/oa/hros/org/dto/EmployeeLabelEmployeesReadResult.java')
    expect(dto).toContain('@PolicyKey(keys = {OrgConstants.KEY_EMPLOYEE_LABELS})')
    expect(dto).toContain('record EmployeeLabelEmployeesReadResult')
  })
})

// ──── 批量加入规则 (⑤ biz 纯规则: 按部门含下级 / 按职务命中并选) ────
function cand(over: Partial<PersonCandidateRow>): PersonCandidateRow {
  return {
    employeeId: '', empName: '', departmentId: '', departmentName: '',
    userId: '', nickname: '', workStatus: 2, jobPositionId: '', jobPositionName: '',
    ...over,
  }
}

const ROWS: PersonCandidateRow[] = [
  cand({ employeeId: 'e1', empName: '甲', departmentId: 'd10', departmentName: '技术部' }),
  cand({ employeeId: 'e2', empName: '乙', departmentId: 'd20', departmentName: '市场部' }),
  cand({ employeeId: 'e3', empName: '丙', departmentId: 'd11', departmentName: '研发组' }),
  cand({ employeeId: 'e4', empName: '丁', departmentId: 'd30', departmentName: '财务部', jobPositionId: 'j1', jobPositionName: '会计' }),
]

describe('mergeLabelPicks 批量加入 (T4/T5/T6/T7)', () => {
  it('T4 无重复 id: 命中与已选重叠只出现一次', () => {
    const r = mergeLabelPicks(ROWS, ['e2'], new Set(['d10', 'd11', 'd20']), new Set())
    expect(r.ids).toEqual(['e2', 'e1', 'e3'])
    expect(new Set(r.ids).size).toBe(r.ids.length)
  })

  it('T5 已选顺序在前: 新增按 rows 原顺序追加末尾', () => {
    const r = mergeLabelPicks(ROWS, ['e3', 'e2'], new Set(['d10', 'd11', 'd20']), new Set())
    expect(r.ids).toEqual(['e3', 'e2', 'e1'])
  })

  it('T6 新增/跳过计数: 命中 3 人, 已在名单 1 人', () => {
    const r = mergeLabelPicks(ROWS, ['e2'], new Set(['d10', 'd11', 'd20']), new Set())
    expect(r.added).toBe(2)
    expect(r.skipped).toBe(1)
  })

  it('T7 空筛选原样返回: 名单不动, 计数为零', () => {
    const r = mergeLabelPicks(ROWS, ['e2', 'e3'], new Set(), new Set())
    expect(r.ids).toEqual(['e2', 'e3'])
    expect(r.added).toBe(0)
    expect(r.skipped).toBe(0)
  })
})

describe('mergeLabelPicks 重复调用与按职务 (T9/T10/T11)', () => {
  it('T9 重复调用幂等: 第二次不新增, 已选不变', () => {
    const dept = new Set(['d10', 'd11', 'd20'])
    const first = mergeLabelPicks(ROWS, ['e2'], dept, new Set())
    const second = mergeLabelPicks(ROWS, first.ids, dept, new Set())
    expect(second.ids).toEqual(first.ids)
    expect(second.added).toBe(0)
    expect(second.skipped).toBe(3)
  })

  it('T10 按职务命中: 部门集为空时只认职务键 (与部门命中同序)', () => {
    const jobOnly = mergeLabelPicks(ROWS, [], new Set(), new Set(['j1']))
    expect(jobOnly.ids).toEqual(['e4'])
    expect(jobOnly.added).toBe(1)
    const both = mergeLabelPicks(ROWS, [], new Set(['d10']), new Set(['j1']))
    expect(both.ids).toEqual(['e1', 'e4'])
    expect(both.added).toBe(2)
  })

  it('T11 职务空串不被选中: 空串即使出现在职务集也不命中', () => {
    const r = mergeLabelPicks(ROWS, [], new Set(), new Set(['']))
    expect(r.ids).toEqual([])
    expect(r.added).toBe(0)
    expect(r.skipped).toBe(0)
  })
})

describe('批量加入工具条 (⑤ 视图侧)', () => {
  const view = web('src/views/orglabels/index.vue')

  it('部门/职务两处多选挂筛选 ref', () => {
    expect(view).toContain('v-model="deptPicked"')
    expect(view).toContain('v-model="jobPicked"')
    expect((view.match(/<MultiSelect/g) ?? []).length).toBeGreaterThanOrEqual(2)
  })

  it('部门树 (含下级) 与职务字典打开即拉, 失败静默, 打开即重置筛选项', () => {
    expect(view).toContain("from '@/data/org'")
    expect(view).toContain('ORG_DEPT_TREE')
    expect(view).toContain('deptSubtreeIds')
    expect(view).toContain('ensureOrgBoot')
    expect(view).toContain("from '@/data/orgJobCategory'")
    expect(view).toContain('ORG_JOB_POSITIONS')
    expect(view).toContain('void fetchJobPositions().catch(() => {})')
    expect(view).toContain('deptPicked.value = []')
    expect(view).toContain('jobPicked.value = []')
  })

  it('加入动作走 mergeLabelPicks 并弹事实回执', () => {
    expect(view).toContain('mergeLabelPicks(PERSON_ARCHIVE, bindIds.value, deptScope, new Set(jobPicked.value))')
    expect(view).toContain('bindIds.value = result.ids')
    expect(view).toMatch(/新增 \$\{result\.added\} 人，跳过 \$\{result\.skipped\} 人（已在名单）/)
  })
})
