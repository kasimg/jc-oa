// 报销只读轨 — 台账镜像 (刀3 切片②: 发起/审批迁审批引擎自定义型 2100, /reim 六写端点退役,
// 本域只剩读端点换水; AP 付款动作 /api/reim/mark-paid 在 settlePay.ts, 不走本文件)
// 状态机 (引擎回写镜像): 0 待财务审批(引擎审批中) → 2 待付款 →(AP 支付成功)→ 已付款;
// 驳回/撤销 → 4 已驳回。侦察见 docs/dom/reim.md; 打款执行在 AP 付款待办(settles.ts 双时点落项目支出)
//
// 双轨 (契约 docs/api-contracts/reimbursements.md §3): C7 退役后缺省(未设置 VITE_API_DOMAINS)实 API;
// 'mock' 显式全 mock (回归用), 逗号清单只开清单内域。开关开时启动即预取 GET /api/reimbursements
// 把行包整体 splice 换水 (B8b, bootstrap 轨退役) —— 读路径对视图始终是同步数组;
// id=code(BXM+8 位, 服务端生成)。
import { reactive } from 'vue'
import { get, post } from '@/api/http'
import { seedRows, makeBoot, unwrap, withArrayKeys, type Envelope } from '@/data/helpers'
import { REIM_STATES } from '@/biz/state-texts.gen';
import { domainOn } from '@/utils/apiDomains'

/**
 * 一条流转留痕 (时间线一格)。
 * `acct` = 点这一格按钮**那个会话**的登录名 (U09 / 甲方 0924-2 第 4 条「所有节点展示实际审批人
 * （审批账号）而不仅仅是角色」，口径与 U08 结算链完全一致)：API 轨由后端把 `reim_log.created_by`
 * 反查成 `sys_user.username` 下发。空串/缺键 = 说不出账号（历史行、演示档），
 * 由展示层显「—」，不回填不猜。
 * 注意别和行上的 `account` 混成一件事：那一格是**申请人**的登录名（由 person 反查），
 * 这里这一格是**审批人**的，两者在同一次点击上才相等。
 */
export interface ReimLog { at: string, who: string, what: string, acct?: string }
export interface ReimInvFile { id: string, name: string, size: number, type: string, path?: string }

export interface Reimbursement {
  id: string
  ver: number
  person: string
  account: string
  dept: string
  proj: string // 挂的项目 id, '' = 非项目费用
  /** 项目显示名 (B8b Q-C: 服务端解析进行, '' = 悬空/非项目; 读端点行包随行, 显示禁拉项目主档拼) */
  projName: string
  feeType: string
  amount: number
  state: string // 待财务审批 / 待付款 / 已付款 / 已驳回 (引擎链替代财务+总经办两级, 待总经办审批为存量历史值)
  reason: string
  month: string // 单据月 yyyy-MM (AP 资金计划「报销单据月」口径)
  /** 费用发生日期 yyyy-MM-dd (V382; 服务端下发, 历史/mock 缺省 '' ) */
  occurredOn?: string
  /** 费用归属月 yyyy-MM (V382; 默认发生月份, 财务可调整; 终审通过后按此月计入其他应付) */
  attributionMonth?: string
  payNote: string // 网银打款备注, 财务审批定档时写入
  payAt: string // 打款日期, '' = 未打款
  node: string // 用途 = 支出分类树节点 E 编码, '' = 未定档
  rdCat: string
  rdProj: string
  logs: ReimLog[] // 时间正序, 查看抽屉时间线直接渲染
  invFiles: ReimInvFile[]
  /** 引擎单回写锚 (引擎轨随行, 原生轨/mock 单缺省): 发票双读按此拉审批单取行内附件 (杂项修复刀) */
  approvalFormId?: string
}

/** 组织架构 15 部门 (资产表单「所属部门」下拉等消费, 原站实测) */
export const REIM_DEPTS = ['镇江嘉创', '总经办', '商务部', '项目部', '财务部', '人力资源部', '保密区', 'IT', '马鞍山浪听', '毕节嘉创智源', '江苏声谷', '中尧华舜', '金华嘉创云智', '镇江熵衍', '常州嘉创知源']
/** 支出分类树(用途 E 编码显示; 与结算单成本挂点/凭证会计条目同源)
 * F96: 源住 exptree.ts 的 EXP_TREE(pid 层级), 扁平派生视图 REIM_EXP_TREE {code,name=全路径} 也住那里;
 * 域边界从严刀 (2026-11-07) 起本文件只自用 (expNodeName), 不再转出 —— 下拉消费方直引 @/data/exptree */
import { REIM_EXP_TREE } from './exptree'
import { REIMBURSEMENTS_SEED } from './reimbursements.seed'

export function expNodeName(code: string): string {
  return REIM_EXP_TREE.value.find((n) => n.code === code)?.name ?? ''
}

// reactive 包一层: 换水是原地 mutate, 视图的 computed 自然重算 (projects.ts 同款)
export const REIMBURSEMENTS = reactive<Reimbursement[]>(seedRows('reim', REIMBURSEMENTS_SEED))

/** 项目报销 = 挂在本项目、且已审批通过（待付款/已付款）的报销单合计；审批途中的不计 */
export function projReimb(projId: string): number {
  return REIMBURSEMENTS.filter((r) => r.proj === projId && (r.state === REIM_STATES.pay || r.state === REIM_STATES.paid))
    .reduce((s, r) => s + r.amount, 0)
}

// ════════════════════════════════════════════════════════════════════════════
// 后端只读接线 (D-reim) —— 契约 docs/api-contracts/reimbursements.md §3
// 硬约束: ① 读路径零 await (视图/flowtodo/看板仍直接遍历 REIMBURSEMENTS);
// ② 开关关闭时行为与纯 mock 完全一致; ③ 零共享文件: 预取在模块 import 时自发,
// 不改 main.ts / 路由守卫 / vite.config / portal
// ════════════════════════════════════════════════════════════════════════════

/** 域开关: 统一走 domainOn (缺省实 API / 'mock' 全 mock / 清单只开清单内域) */
export const REIM_API_ON = domainOn('reim')

/** 后端回读行 = 前端 Reimbursement 聚合形状 (契约 §1); 只对数组键兜底, 不逐字段重映射 */
function normalizeRow(raw: Reimbursement): Reimbursement {
  return withArrayKeys(raw, ['logs', 'invFiles'])
}

// —— 读端点预取 (B8b): 幂等 + promise 去重, 失败留空数组可重试 (契约 §3-1, assets 同款) ——
/**
 * 触发一次换水 (已开启域开关才有意义)。
 * 模块 import 时自动跑一次; 视图 onMounted 再兜一次 —— 首屏未登录导致的失败在这里重试。
 */
export const { boot: ensureReimsBoot, reset: resetReimsBoot } = makeBoot(REIM_API_ON, async () => {
  // B8b 纯端点换水: GET /api/reimbursements 行包 (rows=null 保持现值 = 整键不发, [] 合法真空态),
  // bootstrap 轨退役 (聚合侧留至 B9 删), reim 域退出 bootstrap 读取
  const shell = unwrap(await get<Envelope<{ rows?: Reimbursement[] | null }>>('/reimbursements'), '读取报销单')
  if (!shell.rows) return
  REIMBURSEMENTS.splice(0, REIMBURSEMENTS.length, ...shell.rows.map(normalizeRow))
}, 'reimbursements')

/** 露面真重拉 (进页即拉治理刀 2026-11-11, K1 同 refreshSettles): 作废 boot 备忘再换水, 失败静默走 BOOT_ERRORS */
export async function refreshReims(): Promise<void> {
  resetReimsBoot()
  await ensureReimsBoot()
}

/** 财务调整报销费用归属月 (POST /api/reim/attribution-month, ticket 02): 成功后就地更新行 */
export async function setReimAttributionMonth(id: string, attributionMonth: string): Promise<void> {
  const env = await post<Envelope<{ id: string, attributionMonth: string }>>(
    '/reim/attribution-month', { id, attributionMonth })
  const saved = unwrap(env, '调整费用归属月')
  const row = REIMBURSEMENTS.find((r) => r.id === id)
  if (row) row.attributionMonth = saved.attributionMonth
  void refreshReims()
}

void ensureReimsBoot()
