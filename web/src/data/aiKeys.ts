// AI 接入个人密钥 — /mine?tab=aikey 数据单源 (计划档 §3.3 web)
// 只走真轨: 无 mock 种子/无 mock 写分支; 域开关关闭时 assertApiOn 折人话报错。
// 明文只在 createAiKey 的返回值里回给调用方 (展示一次), 不进 AI_KEYS 台账、不落 localStorage。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { assertApiOn, unwrap, unwrapVoid, type Envelope } from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'
import { reqSeq } from '@/utils/reqSeq'

export interface AiKey {
  id: string
  name: string
  createdAt: string
  expiresAt: string
  lastUsedAt: string | null
  revokedAt: string | null
}

/** 有效期档位 (与后端 AiConstants.TTL_DAYS 同源: 30/90/180/365 天, 默认 90) */
export const AI_KEY_TTL_OPTIONS = [
  { v: 30, t: '30 天' },
  { v: 90, t: '90 天' },
  { v: 180, t: '180 天' },
  { v: 365, t: '365 天' },
] as const
export const AI_KEY_TTL_DEFAULT = 90

/** 状态词表 (比较引键, 词面单源) */
export const AI_KEY_STATE = { ACTIVE: 'active', EXPIRED: 'expired', REVOKED: 'revoked' } as const
type AiKeyState = (typeof AI_KEY_STATE)[keyof typeof AI_KEY_STATE]
export const AI_KEY_STATE_TEXT: Record<AiKeyState, string> = {
  [AI_KEY_STATE.ACTIVE]: '有效',
  [AI_KEY_STATE.EXPIRED]: '已过期',
  [AI_KEY_STATE.REVOKED]: '已撤销',
}
/** 状态徽标色档 (OaTable badge tone; 色档映射不许住 vue) */
export const AI_KEY_STATE_BADGE: Record<AiKeyState, string> = {
  [AI_KEY_STATE.ACTIVE]: 'up',
  [AI_KEY_STATE.EXPIRED]: 'warn',
  [AI_KEY_STATE.REVOKED]: 'mute',
}

const AI_KEYS_API_ON = domainOn('aiKeys')

/** 会话人名下密钥台账 (真轨初始空, 由 loadAiKeys 整组换水) */
export const AI_KEYS = reactive<AiKey[]>([])

/** 状态派生: 已撤销 > 已过期 (expires_at <= now, 与后端判据同口径) > 有效 */
export function aiKeyStateOf(k: AiKey, now = Date.now()): AiKeyState {
  if (k.revokedAt) return AI_KEY_STATE.REVOKED
  const expires = Date.parse(String(k.expiresAt).replace(' ', 'T'))
  if (!Number.isNaN(expires) && expires <= now) return AI_KEY_STATE.EXPIRED
  return AI_KEY_STATE.ACTIVE
}

/** 拉取我的密钥列表 (GET /api/aiKeys → { keys }) */
const listSeq = reqSeq()
export async function loadAiKeys(): Promise<void> {
  assertApiOn(AI_KEYS_API_ON, '接入密钥', '读取密钥列表')
  const seq = listSeq.next()
  const env = await get<Envelope<{ keys: AiKey[] }>>('/aiKeys')
  const view = unwrap(env, '读取接入密钥')
  if (!listSeq.isLatest(seq)) return
  AI_KEYS.splice(0, AI_KEYS.length, ...view.keys)
}

interface AiKeyCreateInput {
  name: string
  ttlDays: number
}

export interface AiKeyCreated {
  key: string
  expiresAt: string
}

/** 新建个人密钥: 明文只回给调用方; 写后自刷列表 (重拉失败不回滚已创建, 下次换水自愈) */
export async function createAiKey(input: AiKeyCreateInput): Promise<AiKeyCreated> {
  assertApiOn(AI_KEYS_API_ON, '接入密钥', '创建密钥')
  const env = await post<Envelope<{ key: string, expiresAt: string }>>('/aiKeys/create', {
    name: input.name,
    ttlDays: input.ttlDays,
  })
  const created = unwrap(env, '创建接入密钥')
  await loadAiKeys().catch(() => undefined)
  return { key: created.key, expiresAt: created.expiresAt }
}

/** 撤销个人密钥 (幂等): 写后自刷列表 (重拉失败不回滚已撤销, 下次换水自愈) */
export async function revokeAiKey(id: string): Promise<void> {
  assertApiOn(AI_KEYS_API_ON, '接入密钥', '撤销密钥')
  const env = await post<Envelope<null>>('/aiKeys/revoke', { id })
  unwrapVoid(env, '撤销接入密钥')
  await loadAiKeys().catch(() => undefined)
}
