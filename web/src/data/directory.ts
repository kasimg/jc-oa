// 全员通讯录目录 (批次 0.5/D2 立, B9b 翻独立端点) — GET /api/directory 裸数组直出的前端归口件,
// 一端点四消费。行形状照后端 DirectorySource.Row: { username, displayName, role, roleName },
// username ASC 定序 (消费方展示自排序); 后端全员同形下发、不进收窄链。项目负责人/客户商务负责人/
// 资产领用人三处 mock 名单已全部换真 (UI1/UI5/UI6/AS1, 2026-10-15): PM_OPTIONS/ASSET_PEOPLE 已删,
// 项目助理候选 2026-11-06 起也归目录 (判据 role='pa' 或 roleName='项目助理', biz/people.ts;
// 账号表水合只挂系统管理入口, PM 路径断水恒空 —— 换源缘由见 people.ts 文件头),
// SYS_ACCOUNTS 仍服务审批人/供应商确认两组角色代理判据 (people.ts)。
import { reactive } from 'vue'

import { get } from '@/api/http'
import { domainOn } from '@/utils/apiDomains'

import type { Envelope } from './helpers'
import { makeBoot, unwrapVoid } from './helpers'

export interface DirectoryRow {
  username: string
  displayName: string
  role: string
  roleName: string
}

/** 目录全量行 —— 真轨初始空等换水 (L23: 失败挂 BOOT_ERRORS['directory'] 显式警示, 无 mock 种子可回落) */
export const DIRECTORY = reactive<DirectoryRow[]>([])

const DIRECTORY_API_ON = domainOn('directory')

export const { boot: ensureDirectory } = makeBoot(DIRECTORY_API_ON, async () => {
  const env = await get<Envelope<DirectoryRow[] | null>>('/directory')
  unwrapVoid(env, '读取通讯录')
  const rows = env.data
  if (!Array.isArray(rows)) throw new Error('directory 端点缺目录行')
  DIRECTORY.splice(0, DIRECTORY.length, ...rows)
}, 'directory')

// 模块作用域自挂第一枪 (customers/sysadmin 同款): 首个 import 本模块的页面即触发换水,
// 视图 onMounted 再 await 同一 Promise 兜首屏未登录那一路。
void ensureDirectory()
