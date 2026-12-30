// flow 历史读轨 mock 演示种子 (V169 刀B 收敛): 引擎写链退役后只剩 /flowrec 历史展示,
// 种子仅存三张早期通用单 (用章/采购/出差) 供 mock 轨回归; FM-BIZ 五张「会落账」演示单与
// 资产五单 mock 档已随刀删除 (资产单迁 approval, V168)。FLOW_INSTS_SEED 引用同文件
// FLOW_TYPE_SEED 的节点快照, 同模块内先定义后引用。
import type { FlowInst, FlowNodeDef, FlowTypeDef } from './flows'

/** 流程定义演示档(原 flows.ts FLOW_TYPE_SEED 原样搬迁, 不改一字) */
export const FLOW_TYPE_SEED: FlowTypeDef[] = [  {
    code: 'FM-SEAL', defId: 'FD-SEAL', name: '用章申请', ver: 5, enabled: false, ico: 'tag',
    cat: '采购用章',
    desc: '合同、投标、证明类文件用印。用完的原件扫描件请回传到本单附件（已由「用印申请」取代 —— 那张单批完会自动进用印台账）',
    fields: [
      { key: 'sealType', label: '印章类型', type: '单选', req: true, opts: '公章,合同章,财务章,法人章' },
      { key: 'docName', label: '用印文件名称', type: '文本', req: true },
      { key: 'copies', label: '份数', type: '数字', req: true },
      { key: 'useAt', label: '用印日期', type: '日期', req: true },
      { key: 'reason', label: '用印事由', type: '多行', req: true },
      { key: 'files', label: '待用印文件', type: '附件', req: false },
    ],
    nodes: [
      { n: '行政审核', who: { kind: 'role', val: 'hr' }, mode: 'single', act: '通过 / 驳回', notify: '站内 + 企微' },
      { n: '总经办审批', who: { kind: 'role', val: 'gm' }, mode: 'single', act: '通过 / 驳回', when: { field: 'sealType', op: 'in', val: '公章,法人章' }, notify: '站内 + 企微' },
    ],
  },
  {
    code: 'FM-BUY', defId: 'FD-BUY', name: '采购申请', ver: 3, enabled: true, ico: 'truck',
    cat: '采购用章',
    desc: '办公与生产物资采购。金额 ≥ 5000 元要多走一道总经办审批',
    fields: [
      { key: 'cat', label: '采购类别', type: '单选', req: true, opts: '办公用品,IT 设备,生产物资,服务采购,其他' },
      { key: 'item', label: '采购内容', type: '文本', req: true },
      { key: 'amount', label: '预估金额（元）', type: '金额', req: true },
      { key: 'needAt', label: '期望到货日期', type: '日期', req: true },
      { key: 'reason', label: '采购理由', type: '多行', req: true },
      { key: 'files', label: '报价单 / 比价材料', type: '附件', req: false },
    ],
    nodes: [
      { n: '财务审核', who: { kind: 'role', val: 'finance' }, mode: 'single', act: '通过 / 驳回', notify: '站内 + 企微' },
      { n: '总经办审批', who: { kind: 'role', val: 'gm' }, mode: 'single', act: '通过 / 驳回', when: { field: 'amount', op: '>=', val: '5000' }, notify: '站内 + 企微' },
    ],
  },
  {
    code: 'FM-TRIP', defId: 'FD-TRIP', name: '出差申请', ver: 1, enabled: true, ico: 'send',
    cat: '其他',
    desc: '出差前提交。回来后的费用走「报销管理」，两件事不合并 —— 报销要挂发票与付款',
    fields: [
      { key: 'city', label: '出差地点', type: '文本', req: true },
      { key: 'range', label: '出差起止', type: '日期区间', req: true },
      { key: 'peer', label: '同行人员', type: '文本', req: false },
      { key: 'budget', label: '预计费用（元）', type: '金额', req: false },
      { key: 'reason', label: '出差事由', type: '多行', req: true },
    ],
    nodes: [
      { n: '部门负责人审批', who: { kind: 'role', val: 'pdirector' }, mode: 'single', act: '通过 / 驳回', notify: '站内' },
      { n: '人事备案', who: { kind: 'role', val: 'hr' }, mode: 'single', act: '仅通过', notify: '站内' },
    ],
    // 历史档钩子配置样例 (bean=loggingFlowHook 已随 V169 退役, 只作 JSONB 历史形状展示)
    hooks: [{ event: 'approved', bean: 'loggingFlowHook' }],
  },
]

/** 在途实例演示档(原样搬迁; nodes 是发起那一刻对 FLOW_TYPE_SEED[2] 的深拷贝快照) */
export const FLOW_INSTS_SEED: FlowInst[] = [  {
    id: 'FA-TRIP-08874267', formId: 'FM-TRIP', defId: 'FD-TRIP', defVer: 1, formName: '出差申请',
    by: 'lianfeifei', byName: '练菲菲', dept: '', at: '2026-09-17 09:28:49',
    data: { city: '肇庆', peer: '无', range: '2026-09-12~2026-09-26', budget: 3000, reason: '肇庆基地后续规划与调整' },
    files: [],
    nodes: JSON.parse(JSON.stringify(FLOW_TYPE_SEED[2]?.nodes ?? [])) as FlowNodeDef[],
    cur: 0, state: '审批中', steps: [], note: '', ver: 1,
  },
]
