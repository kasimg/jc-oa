// 需求默认受理人配置 (external agent demand) 从 system.ts 拆出: 该文件已近 800 行红线
import { post as apiPost } from '@/api/http'
import { unwrap, type Envelope } from '@/data/helpers'
import { SYSTEM_API_ON } from './systemShared'

/** 需求默认受理人: sys_user.id 字符串, 空 = 未配置;
 *  员工经 AI 网关提交需求且未指定受理人时回退该管理员。API 轨由 /config 的
 *  demand.default_handler_id 回灌 (见 applyDemandDefaultHandler) */
export const DEMAND_DEFAULT_HANDLER = { userId: '' }

/** 维护需求默认受理人: 只收启用管理员, 服务端二次校验 (SYS-0068);
 *  API 轨落 sys_config 键 demand.default_handler_id, 保存后回灌内存值 */
export async function saveDemandDefaultHandler(userId: string): Promise<string> {
  const id = userId.trim()
  if (!id) throw new Error('请选择默认受理人')
  if (!SYSTEM_API_ON) {
    DEMAND_DEFAULT_HANDLER.userId = id
    return id
  }
  const env = await apiPost<Envelope<string>>('/system/demandDefaultHandlerSave', { userId: id })
  const saved = unwrap(env, '保存需求默认受理人')
  DEMAND_DEFAULT_HANDLER.userId = saved
  return saved
}

/** sys_config 读键 → DEMAND_DEFAULT_HANDLER: 空/缺键 = 未配置 */
export function applyDemandDefaultHandler(raw: unknown): void {
  DEMAND_DEFAULT_HANDLER.userId = String(raw ?? '').trim()
}
