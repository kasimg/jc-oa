// 主数据删除申请 data 写函数 (V327 主数据删除): 三域共用一个入口, 按 kind 路由到各自受控端点。
// A9: 只 throw Error(人话), 出参 Promise<void>; 判码走 helpers 单源 (unwrap), 不返回 {ok,message}。
import { post } from '@/api/http'
import { unwrap, type Envelope } from '@/data/helpers'

type MasterDeleteKind = 'customer' | 'project' | 'supplier'

const ENDPOINT: Record<MasterDeleteKind, string> = {
  customer: '/customer/delete-apply',
  project: '/project/delete-apply',
  supplier: '/supplier/delete-apply',
}

/** 提交删除申请 (原因必填; 后端校验前置状态/引用闸/在途重复) */
export async function applyMasterDelete(kind: MasterDeleteKind, id: string, reason: string): Promise<void> {
  const text = reason.trim()
  if (!text) throw new Error('删除原因为必填')
  if (text.length > 500) throw new Error('删除原因最长 500 字')
  const env = await post<Envelope<unknown>>(ENDPOINT[kind], { id, reason: text })
  unwrap(env, '申请删除')
}