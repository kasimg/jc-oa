// 项目状态逆流转数据层 (2026-12-18): 独立文件守 projects.ts 800 行线。
// 契约: POST /api/project/recycle {id, reason} · 仅已收款→执行中 · 原因必填 PRJ-0069。
import { PROJ_RECYCLE_ACT } from '@/biz/proj'
import { PROJECT_STATES } from '@/biz/state-texts.gen'
import { PROJ_API_ON, apiRow, requireRow, type Project } from '@/data/projects'
import { nowStr, sessionName } from '@/utils/format'

const MSG_NO_ADVANCE = '状态不能推进'

/** 状态逆流转: 已收款 → 执行中 (月度轮回; 原因必填, 同月重复不拦前端另提示) */
export async function recycleProject(id: string, reason: string): Promise<Project> {
  const why = reason.trim()
  if (!why) throw new Error('回到执行中必须填原因')
  if (!PROJ_API_ON) {
    const raw = requireRow(id)
    if (raw.state !== PROJECT_STATES.paid) throw new Error(MSG_NO_ADVANCE)
    const from = raw.state
    raw.state = PROJECT_STATES.running
    raw.logs.unshift({ at: nowStr(), act: PROJ_RECYCLE_ACT, who: sessionName(), detail: `${from} → 执行中（${why}）` })
    return raw
  }
  return apiRow('回到执行中', '/project/recycle', { id, reason: why })
}