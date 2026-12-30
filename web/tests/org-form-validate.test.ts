// 表单校验补齐刀③ (2026-11-14): org 域表单必填/最短长度前端闸。
// 钉三件事:
//   ① `isReqLen` 的判据与后端 `@NotBlank`+`@Size(min)` 同源 (空串/纯空白不合格);
//   ② org 各弹窗提交前必须先过字段闸, 不合法不发请求;
//   ③ 超长不重复判 —— 输入框 maxlength 已与 `@Size(max)` 同源 (本测试顺带钉住这条同源关系)。
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'
import { isReqLen } from '@/biz/validators'

const src = (f: string): string => readFileSync(resolve(import.meta.dirname, '../src', f), 'utf8')

describe('isReqLen · 必填 + 最短长度', () => {
  it('空串与纯空白不合格 (后端 @NotBlank 同判)', () => {
    expect(isReqLen('')).toBe(false)
    expect(isReqLen('   ')).toBe(false)
    expect(isReqLen('\t\n')).toBe(false)
  })

  it('达到最短长度才合格', () => {
    expect(isReqLen('技术部', 2)).toBe(true)
    expect(isReqLen('技', 2)).toBe(false)
    expect(isReqLen(' 技术部 ', 2)).toBe(true) // trim 后计长, 与后端 trim 口径一致
  })

  it('min 缺省 = 1 (只判必填)', () => {
    expect(isReqLen('甲')).toBe(true)
    expect(isReqLen('  ')).toBe(false)
  })

  it('min < 1 时按 1 兜底, 不会退化成「空串也算合格」', () => {
    expect(isReqLen('', 0)).toBe(false)
  })
})

describe('org 域表单字段闸 (后端规则镜像)', () => {
  // 后端锚: DepartmentSaveRequest.java:17-18 name @NotBlank + @Size(2,100)
  it('OrgDeptModal: name 必填且 ≥2 字, 不合法时拦在提交前', () => {
    const view = src('components/OrgDeptModal.vue')
    expect(view).toContain('isReqLen')
    // 闸必须在 submitWithToast 调用之前 (量带括号的调用, 避免命中头注释里的词)
    expect(view.indexOf('isReqLen(form.name')).toBeLessThan(view.indexOf('submitWithToast(() => saveDepartment'))
    // 头注释不再宣称「全靠后端原句上屏」
    expect(view).not.toContain('拒因由后端原句上屏')
  })

  // 后端锚: PositionSaveRequest.java name @NotBlank + @Size(max=100)
  it('OrgPositionModal: name 必填', () => {
    const view = src('components/OrgPositionModal.vue')
    expect(view).toContain('isReqLen')
    expect(view.indexOf('isReqLen(form.name')).toBeLessThan(view.indexOf('submitWithToast('))
  })

  // 后端锚: JobChannelSaveRequest / JobGroupSaveRequest / JobLevelSaveRequest name @NotBlank
  it('JobChannel / JobGroup / JobLevel / JobPosition / JobCategory 五弹窗 name 必填', () => {
    for (const f of [
      'components/OrgJobChannelModal.vue',
      'components/OrgJobGroupModal.vue',
      'components/OrgJobLevelModal.vue',
      'components/OrgJobPositionModal.vue',
      'components/OrgJobCategoryModal.vue',
    ]) {
      expect(src(f), f).toContain('isReqLen')
    }
  })

  // 超长同源: 输入框 maxlength 必须与后端 @Size(max) 一致 (两仓不互读, 靠字面量钉)
  it('OrgDeptModal 各输入框 maxlength 与后端 @Size(max) 逐字段一致', () => {
    const view = src('components/OrgDeptModal.vue')
    // DepartmentSaveRequest.java: name≤100 / serialNo≤30 / shortName≤15 / ability≤500 /
    // description≤500 / remark≤200 / leaderName≤50 / branchLeaderName≤50
    const expected: [string, number][] = [
      ['name', 100], ['serialNo', 30], ['shortName', 15], ['ability', 500],
      ['description', 500], ['remark', 200], ['leaderName', 50], ['branchLeaderName', 50],
    ]
    for (const [field, max] of expected) {
      const re = new RegExp(`v-model="form\\.${field}"[\\s\\S]{0,300}?maxlength="${max}"`)
      expect(re.test(view), `${field} 的 maxlength 应为 ${max}`).toBe(true)
    }
  })
})
