// 项目供应商解除挂载数据层 (ADR-0014): 独立文件守 projects.ts 800 行线。
// 契约: POST /api/project/party-remove {id, sup, reason} · 原因必填 · 只删挂载计价条目, 档案与业务记录保留。
import { PROJ_API_ON, apiRow, requireRow, type Project } from '@/data/projects'
import { nowStr, sessionName } from '@/utils/format'

/** 移除项目已挂供应商 (连同其全部计价条目); 原因必填 */
export async function removeParty(id: string, sup: string, supName: string, reason: string): Promise<Project> {
  const why = reason.trim()
  if (!why) throw new Error('移除供应商原因为必填')
  if (PROJ_API_ON) return apiRow('移除供应商', '/project/party-remove', { id, sup, reason: why })
  const raw = requireRow(id)
  const i = raw.parties.findIndex((q) => q.sup === sup)
  if (i < 0) throw new Error('该供应商不在本项目，请先新增供应商')
  const party = raw.parties[i]!
  raw.parties.splice(i, 1)
  raw.logs.unshift({
    at: nowStr(), act: '移除供应商', who: sessionName(),
    detail: `${supName}：${party.items.length} 条价格条目（${why}）`,
  })
  return raw
}
