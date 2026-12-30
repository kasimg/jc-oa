// 供应商草稿服务端副本读口 (2026-11-07 待拍板清账 B6b, 总板 281「换设备也能找回」):
// 换电脑 / 换浏览器 / 清缓存后本地 (localStorage, 读写在 suppliers.ts) 没有草稿时, 抽屉向
// GET /api/portal/draft 要回 draft_payload 回填 —— 本地有就本地优先, 本模块只管远端这一份。
// 后端按会话 sid 定档 (不收前端 id, 只读得到自己的); 响应 id 与抽屉档案不符即当没有 (防串档)。
// 草稿形状 = /change-submit 请求体 (saveBody 产物), 这里逆映射回抽屉草稿形状 SupEditDraft。
import { get } from '@/api/http'
import { unwrap, type Envelope } from '@/data/helpers'
import {
  FORM_ROWS,
  SUP_API_ON,
  SUP_FILE_GROUPS,
  type SupEditDraft,
  type SupFileKey,
  type SupplierAccount,
  type SupplierContact,
  type SupplierFile,
} from '@/data/suppliers'

/** GET /api/portal/draft 的 data (后端 PortalDraftView) */
interface PortalDraftOut {
  id?: string | null
  draft?: Record<string, unknown> | null
}

const text = (v: unknown): string => (v === null || v === undefined ? '' : String(v))

/** 数组里的对象行 (缺键 / 非数组 / 脏元素一律当空, 不让恢复流炸抽屉) */
const objRows = (v: unknown): Record<string, unknown>[] =>
  Array.isArray(v) ? v.filter((x): x is Record<string, unknown> => typeof x === 'object' && x !== null) : []

/**
 * 请求体形状 → 抽屉草稿形状 (saveBody 的逆映射): 标量只收表单声明键且非空缺 —— 隐藏行 / 未送的键不覆盖主档种子,
 * 布尔 / 数字转回表单串 ('true' / '100'); 联系人、账户、六组附件逐字段兜成字符串。
 */
function draftFromBody(b: Record<string, unknown>): SupEditDraft {
  const scalars: Record<string, string> = {}
  for (const row of FORM_ROWS) {
    const k = String(row.k)
    if (b[k] !== null && b[k] !== undefined) scalars[k] = String(b[k])
  }
  const contacts: SupplierContact[] = objRows(b.contacts).map((c) => ({
    name: text(c.name),
    title: text(c.title),
    phone: text(c.phone),
    email: text(c.email),
    wechat: text(c.wechat),
    role: text(c.role),
    main: c.main === true,
  }))
  const accounts: SupplierAccount[] = objRows(b.accounts).map((a) => ({
    ...(a.id !== null && a.id !== undefined && String(a.id).trim() !== '' ? { id: String(a.id) } : {}),
    bank: text(a.bank),
    bankNo: text(a.bankNo),
    acct: text(a.acct),
    holder: text(a.holder),
    ...(typeof a.def === 'boolean' ? { def: a.def } : {}),
    ...(a.remark !== null && a.remark !== undefined && String(a.remark) !== '' ? { remark: String(a.remark) } : {}),
  }))
  const files: Partial<Record<SupFileKey, SupplierFile[]>> = {}
  for (const g of SUP_FILE_GROUPS) {
    if (Array.isArray(b[g.k])) {
      files[g.k] = objRows(b[g.k]).map((f) => ({ name: text(f.name), size: Number(f.size) || 0, path: text(f.path) }))
    }
  }
  const agreements = Array.isArray(b.agreements) ? objRows(b.agreements).map((a) => ({
    id: text(a.id) || undefined,
    agreementNo: text(a.agreementNo),
    signedOn: text(a.signedOn),
    remark: text(a.remark),
    def: a.def === true,
  })) : undefined
  return { scalars, contacts, accounts, files, agreements }
}

/**
 * 服务端草稿副本 (本地无草稿时的跨设备回填): mock 轨不发请求;
 * 读失败 / 无草稿 / 非本档 → null (草稿恢复是增刊, 读不到就当没有, 不打断抽屉)。
 */
export async function fetchSupplierDraft(id: string): Promise<SupEditDraft | null> {
  if (!SUP_API_ON) return null
  try {
    const env = await get<Envelope<PortalDraftOut>>('/portal/draft')
    const out = unwrap(env, '读取草稿')
    return out.draft && out.id === id ? draftFromBody(out.draft) : null
  } catch {
    return null
  }
}
