// 项目域·日报删除写函数 (2026-11-11 日报多选删除刀)。住新文件: data/projects.ts 贴着巨文件 800 行线
// (web.fast.giant-files), 新逻辑不往里堆; 行台账/发请求件仍吃 projects.ts 单源 (requireRow / apiRow)。
import { nowStr, sessionName } from '@/utils/format'
import { PROJ_API_ON, apiRow, requireRow, type Project } from './projects'

/** 删除日报 (按天多选): 后端物理删 + change_log「删除日报」每日一条 (detail 快照日产量), mock 轨同口径;
 *  整天清 (legacy 供应商行连带 —— 日报页签一天一行), 无行日期幂等空过, 与后端 daily-del 同语义 */
export async function delDaily(id: string, dates: string[]): Promise<Project> {
  if (!dates.length) throw new Error('要删除的日报日期为必填')
  if (PROJ_API_ON) return apiRow('删除日报', '/project/daily-del', { id, dates })
  const raw = requireRow(id)
  for (const date of dates) {
    const gone = (raw.daily ?? []).filter((d) => d.date === date)
    if (!gone.length) continue
    const total = gone.reduce((s, d) => s + d.items.reduce((x, i) => x + (Number(i.qty) || 0), 0), 0)
    raw.daily = (raw.daily ?? []).filter((d) => d.date !== date)
    raw.logs.unshift({ at: nowStr(), act: '删除日报', who: sessionName(), detail: `删除日报：${date} 日产量 ${total}` })
  }
  return raw
}
