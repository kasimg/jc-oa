// 系统配置域演示行注入器 (2026-10-21): src/data/system.ts 里那批数组出厂恒空，
// 需要它们有内容的单测自己灌夹具 —— 注入走原地 mutate (与换水同一条路)，
// 不替换数组引用 (projects.ts 与两个项目弹窗在模块初始化就捕获了引用)。
// 返回 restore：把灌进去的内容清空，用例之间互不串味。
import {
  FLOW_LOGS, MSG_TPL_OVERRIDES, PAY_COMPANIES,
  PAYER_VALUES, SYS_CHANNELS, SYS_TAG_GROUPS,
} from '@/data/system'
import {
  FLOW_LOGS_SEED, MSG_TPL_OVERRIDES_SEED,
  PAY_COMPANIES_SEED, PAYER_VALUES_SEED, SYS_CHANNELS_SEED, TAG_VALUES_SEED,
} from './system-demo.seed'
import { tagItems } from '@/biz/tags'

function into<T>(target: T[], rows: T[]): void {
  // 深拷贝注入: 用例对行的 mutate (停用/改名/勾点) 不得回写夹具，否则同文件下一个用例拿到脏行
  target.splice(0, target.length, ...structuredClone(rows))
}

export function injectSystemDemo(): () => void {
  into(SYS_CHANNELS, SYS_CHANNELS_SEED)
  into(PAYER_VALUES, PAYER_VALUES_SEED)
  into(PAY_COMPANIES, PAY_COMPANIES_SEED)
  for (const [name, logs] of Object.entries(FLOW_LOGS_SEED)) FLOW_LOGS[name] = structuredClone(logs)
  // 标签灌进常驻分类壳 (真轨 applyTagVals 同一手法)，不换分组对象
  const projectGroup = SYS_TAG_GROUPS.find((g) => g.name === '项目标签')
  if (projectGroup) into(projectGroup.values, tagItems(TAG_VALUES_SEED))
  for (const [k, o] of Object.entries(MSG_TPL_OVERRIDES_SEED)) MSG_TPL_OVERRIDES[k] = structuredClone(o)

  return () => {
    into(SYS_CHANNELS, [])
    into(PAYER_VALUES, [])
    into(PAY_COMPANIES, [])
    if (projectGroup) into(projectGroup.values, [])
    for (const name of Object.keys(FLOW_LOGS)) delete FLOW_LOGS[name]
    for (const k of Object.keys(MSG_TPL_OVERRIDES_SEED)) delete MSG_TPL_OVERRIDES[k]
  }
}
