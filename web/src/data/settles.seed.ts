// 结算域 mock 轨演示种子 (Q24 外置, 2026-10-14): 演示数据只住这里, settles.ts 只留类型/反应数组/双轨逻辑。
// 以工厂函数出稿而不是裸常量 (历史: 种子曾反向 import 主档的 WAYS/step, 裸常量会在模块环初始化序里撞 const TDZ)。
// 域边界从严刀 (2026-11-07) 拆环: WAYS 直引词面生成物、留痕工厂 step 下沉 biz/settle, 种子对主档只剩 import type;
// 工厂形态原样保留 (环已拆, 改裸常量不在本刀范围)。
// 注释里的业务叙事(演示档为什么长这样)随数据走, 一并住在本文件。
import { WAYS } from '@/biz/state-texts.gen'
import { step } from '@/biz/settle'
import { SUPPLIERS } from './suppliers'

/** 供应商显示名 (种子补 supplierName 键自洽用, B6 Q-C; 查无回落 id) */
const supName = (id: string): string => SUPPLIERS.find((s) => s.id === id)?.name ?? id
import type { SettleApply, SettleBill, UrgeLog } from './settles'

/** 结算申请演示档(原 settles.ts 内联种子原样搬迁; C4 链序跟改: steps 按 server 实序造 —— 供应商确认 → 总经办 → 财务链尾,
 *  在途单 steps 条数与 state 自洽) */
export const settleAppliesSeed = (): SettleApply[] => [
  // —— 2026-07 闭环主线: 快手三期两家供应商全部结完 ——
  {
    id: 'SA-2607-001', at: '2026-07-31 18:20', pm: '沈枭雄', sup: 'S001', supplierName: supName('S001'), proj: 'PRJ-D101',
    month: '2026-07', payMonth: '2026-07', payer: '镇江嘉创', way: WAYS[2] ?? '月中月末各半',
    state: '已结算', ver: 1, note: '7 月结算',
    steps: [
      step('PM 提交', '沈枭雄', '项目负责人', '2026-07-31 18:20', '7 月结算'),
      step('商务审批', '林川', '商务', '2026-08-01 09:10', '口径无误'),
      step('供应商确认', '张云', '供应商', '2026-08-01 15:10', '核对无误'),
      step('总经办审批', '王建国', '总经办', '2026-08-02 08:50', '同意'),
      step('财务审批', '周敏', '财务', '2026-08-02 10:30', '通过'),
    ],
    lines: [{ type: '内容审核', unit: '条', stage: '标注', qty: 186000, price: 0.8, amount: 148800, bonus: 0, note: '' }],
  },
  {
    id: 'SA-2607-002', at: '2026-07-31 18:35', pm: '沈枭雄', sup: 'S002', supplierName: supName('S002'), proj: 'PRJ-D101',
    month: '2026-07', payMonth: '2026-07', payer: '镇江嘉创', way: WAYS[2] ?? '月中月末各半',
    state: '已结算', ver: 1, note: '',
    steps: [
      step('PM 提交', '沈枭雄', '项目负责人', '2026-07-31 18:35', '7 月质检量'),
      step('商务审批', '林川', '商务', '2026-08-01 09:12', '通过'),
      step('供应商确认', '孙毅', '供应商', '2026-08-01 16:05', '认可扣罚'),
      step('总经办审批', '王建国', '总经办', '2026-08-02 08:52', '同意'),
      step('财务审批', '周敏', '财务', '2026-08-02 10:32', '扣罚已核'),
    ],
    lines: [{ type: '违规归类', unit: '条', stage: '质检', qty: 42000, price: 1.2, amount: 50400, coef: 80, bonus: -400, note: '7 月抽检合格率未达标，按合同扣罚 · 合格率未达标按八折结算' }],
  },
  {
    id: 'SA-2607-003', at: '2026-07-30 11:00', pm: '白慧娟', sup: 'S001', supplierName: supName('S001'), proj: 'PRJ-D105',
    month: '2026-07', payMonth: '2026-08', payer: '镇江嘉创', way: WAYS[1] ?? '月末全付',
    state: '已结算', ver: 1, note: '项目尾量一次结清',
    steps: [
      step('PM 提交', '白慧娟', '项目负责人', '2026-07-30 11:00', '尾量结清'),
      step('商务审批', '林川', '商务', '2026-07-30 14:20', '通过'),
      step('供应商确认', '张云', '供应商', '2026-07-31 10:00', '确认'),
      step('总经办审批', '王建国', '总经办', '2026-07-31 16:30', '同意'),
      step('财务审批', '周敏', '财务', '2026-07-31 17:00', '排 8 月批次'),
    ],
    lines: [{ type: '录音转写', unit: '小时', stage: '标注', qty: 1200, price: 55, amount: 66000, bonus: 0, note: '' }],
  },
  // —— 2026-08: B站采集已结; 小马智行在途(压财务节点=链尾最后一关, 演示催促记录「牵连等待」) ——
  {
    id: 'SA-2608-004', at: '2026-08-25 10:10', pm: '赵一凡', sup: 'S004', supplierName: supName('S004'), proj: 'PRJ-D103',
    month: '2026-08', payMonth: '2026-08', payer: '镇江嘉创', way: WAYS[0] ?? '月中（15日）全付',
    state: '已结算', ver: 1, note: '',
    steps: [
      step('PM 提交', '赵一凡', '项目负责人', '2026-08-25 10:10', '全量交付'),
      step('商务审批', '林川', '商务', '2026-08-25 15:00', '通过'),
      step('供应商确认', 'Ramon', '供应商', '2026-08-26 09:30', 'OK'),
      step('总经办审批', '王建国', '总经办', '2026-08-27 09:10', '同意'),
      step('财务审批', '周敏', '财务', '2026-08-27 10:00', '通过'),
    ],
    lines: [{ type: '动作采集', unit: '组', stage: '数据采集', qty: 5200, price: 35, amount: 182000, bonus: 0, note: '' }],
  },
  {
    id: 'SA-2608-005', at: '2026-08-28 16:40', pm: '沈枭雄', sup: 'S004', supplierName: supName('S004'), proj: 'PRJ-D104',
    month: '2026-08', payMonth: '2026-09', payer: '镇江嘉创', way: WAYS[2] ?? '月中月末各半',
    state: '待财务审批', ver: 1, note: '',
    steps: [
      step('PM 提交', '沈枭雄', '项目负责人', '2026-08-28 16:40', '8 月点云量'),
      step('商务审批', '林川', '商务', '2026-08-29 09:20', '通过'),
      step('供应商确认', 'Ramon', '供应商', '2026-08-29 15:00', 'OK'),
      step('总经办审批', '王建国', '总经办', '2026-08-30 09:00', '同意'),
    ],
    lines: [{ type: '点云 3D 框', unit: '帧', stage: '标注', qty: 68000, price: 4.6, amount: 312800, bonus: 0, note: '' }],
  },
  {
    id: 'SA-2608-006', at: '2026-08-31 17:50', pm: '管理员', sup: 'S001', supplierName: supName('S001'), proj: 'PMU446KKY',
    month: '2026-08', payMonth: '2026-09', payer: '镇江嘉创', way: WAYS[0] ?? '月中（15日）全付',
    state: '待商务审批', ver: 1, note: '',
    steps: [step('PM 提交', '管理员', '项目负责人', '2026-08-31 17:50', '8 月语音转写量')],
    lines: [{ type: '语音转写', unit: '条', stage: '标注', qty: 100, price: 10, amount: 1000, bonus: 0, note: '' }],
  },
  // 延期完成档: 8 月付款批次(SB-2608-S004)已先行发起, 这张 9 月才走完结链、付款月仍是 8 月 → 事后再并只能出补结算单
  {
    id: 'SA-2608-007', at: '2026-09-08 10:20', pm: '沈枭雄', sup: 'S004', supplierName: supName('S004'), proj: 'PRJ-D104',
    month: '2026-08', payMonth: '2026-08', payer: '镇江嘉创', way: WAYS[1] ?? '月末全付',
    state: '已结算', ver: 1, note: '8 月采集尾量延后验收',
    steps: [
      step('PM 提交', '沈枭雄', '项目负责人', '2026-09-08 10:20', '8 月尾量延后交付'),
      step('商务审批', '林川', '商务', '2026-09-09 09:40', '通过'),
      step('供应商确认', 'Ramon', '供应商', '2026-09-10 11:20', '确认'),
      step('总经办审批', '王建国', '总经办', '2026-09-12 09:05', '同意'),
      step('财务审批', '周敏', '财务', '2026-09-12 10:30', '8 月批次已付，转补结算'),
    ],
    lines: [{ type: '点云 3D 框', unit: '帧', stage: '标注', qty: 4000, price: 4.6, amount: 18400, bonus: 0, note: '8 月交付尾量' }],
  },
  // —— 2026-09 当月: 在途各节点 + 草稿 + 已回退 ——
  {
    id: 'SA-2609-007', at: '2026-09-18 09:30', pm: '白慧娟', sup: 'S002', supplierName: supName('S002'), proj: 'PRJ-D102',
    month: '2026-09', payMonth: '2026-09', payer: '镇江嘉创', way: WAYS[2] ?? '月中月末各半',
    state: '待供应商确认', ver: 1, note: '',
    steps: [
      step('PM 提交', '白慧娟', '项目负责人', '2026-09-18 09:30', '9 月切片量'),
      step('商务审批', '林川', '商务', '2026-09-18 14:00', '通过'),
    ],
    lines: [{ type: '直播切片', unit: '段', stage: '标注', qty: 3200, price: 2.5, amount: 8000, bonus: 0, note: '' }],
  },
  {
    id: 'SA-2609-008', at: '2026-09-19 15:20', pm: '沈枭雄', sup: 'S004', supplierName: supName('S004'), proj: 'PRJ-D104',
    month: '2026-09', payMonth: '2026-10', payer: '毕节嘉创', way: WAYS[1] ?? '月末全付',
    state: '待总经办审批', ver: 1, note: '',
    steps: [
      step('PM 提交', '沈枭雄', '项目负责人', '2026-09-19 15:20', '9 月增量'),
      step('商务审批', '林川', '商务', '2026-09-20 10:00', '通过'),
      step('供应商确认', 'Ramon', '供应商', '2026-09-20 16:40', '确认'),
    ],
    lines: [{ type: '点云 3D 框', unit: '帧', stage: '标注', qty: 12000, price: 4.6, amount: 55200, coef: 95, bonus: 500, note: '9 月未达交付基线按 95% 结算 · 提前交付奖励' }],
  },
  {
    id: 'SA-2609-009', at: '2026-09-21 10:05', pm: '管理员', sup: 'S-0001', supplierName: supName('S-0001'), proj: 'PMU446KKY',
    month: '2026-09', payMonth: '2026-09', payer: '', way: WAYS[2] ?? '月中月末各半',
    state: '草稿', ver: 1, note: '',
    steps: [],
    lines: [{ type: '短视频分类', unit: '条', stage: '标注', qty: 50, price: 5, amount: 250, bonus: 0, note: '' }],
  },
  {
    id: 'SA-2609-010', at: '2026-09-15 11:00', pm: '白慧娟', sup: 'S001', supplierName: supName('S001'), proj: 'PRJ-D105',
    month: '2026-09', payMonth: '2026-09', payer: '镇江嘉创', way: WAYS[0] ?? '月中（15日）全付',
    state: '已回退', ver: 2, note: '付款方式改为月末全付',
    steps: [
      step('PM 提交', '白慧娟', '项目负责人', '2026-09-15 11:00', '9 月量'),
      { ...step('商务审批', '林川', '商务', '2026-09-15 16:30', '付款方式与合同不符，改月末全付'), ok: false },
    ],
    lines: [{ type: '录音转写', unit: '小时', stage: '标注', qty: 40, price: 55, amount: 2200, bonus: 0, note: '' }],
  },
  // —— 2026-12 在途批量: 演示催促记录(按 PM 聚合未完成) ——
  {
    id: 'SA-2612-011', at: '2026-12-02 10:00', pm: '白慧娟', sup: 'S002', supplierName: supName('S002'), proj: 'PRJ-D102',
    month: '2026-12', payMonth: '2026-12', payer: '镇江嘉创', way: WAYS[2] ?? '月中月末各半',
    state: '待商务审批', ver: 1, note: '',
    steps: [step('PM 提交', '白慧娟', '项目负责人', '2026-12-02 10:00', '12 月切片量')],
    lines: [{ type: '直播切片', unit: '段', stage: '标注', qty: 200, price: 2.5, amount: 500, bonus: 0, note: '' }],
  },
  {
    id: 'SA-2612-012', at: '2026-12-05 09:40', pm: '白慧娟', sup: 'S002', supplierName: supName('S002'), proj: 'PRJ-D102',
    month: '2026-12', payMonth: '2026-12', payer: '镇江嘉创', way: WAYS[2] ?? '月中月末各半',
    state: '待商务审批', ver: 1, note: '',
    steps: [step('PM 提交', '白慧娟', '项目负责人', '2026-12-05 09:40', '12 月补量')],
    lines: [{ type: '直播切片', unit: '段', stage: '标注', qty: 180, price: 2.5, amount: 450, bonus: 0, note: '' }],
  },
  {
    id: 'SA-2612-013', at: '2026-12-08 14:15', pm: '沈枭雄', sup: 'S001', supplierName: supName('S001'), proj: 'PRJ-D101',
    month: '2026-12', payMonth: '2026-12', payer: '镇江嘉创', way: WAYS[2] ?? '月中月末各半',
    state: '待商务审批', ver: 1, note: '',
    steps: [step('PM 提交', '沈枭雄', '项目负责人', '2026-12-08 14:15', '12 月审核量')],
    lines: [{ type: '内容审核', unit: '条', stage: '标注', qty: 1000, price: 0.8, amount: 800, bonus: 0, note: '' }],
  },
]

/** 结算单演示档(原 settles.ts 内联种子原样搬迁, 内容不改一字) */
export const settleBillsSeed = (): SettleBill[] => [
  {
    id: 'SB-2607-S001', sup: 'S001', supplierName: supName('S001'), payer: '镇江嘉创', month: '2026-07', payMonth: '2026-07',
    amount: 148800, bonus: 0, state: '支付成功', mid: 74400, end: 74400,
    bank: '工商银行成都分行', acct: '4402****9981', applies: ['SA-2607-001'], released: [],
    genAt: '2026-08-02', genBy: '张云', batchNote: '月中月末各半 · 月中批 2026-07-15 · 月末批 2026-07-31',
    payNote: '月中批已排入 8 月 15 日网银批次',
    payNoteLogs: [{ at: '2026-08-04 09:20', who: '周敏', from: '—', to: '月中批已排入 8 月 15 日网银批次' }],
    costAt: '2026-08-06', costNode: 'E2-4', agreementNo: 'KJ-2023-0412', periods: ['2026-07'], supplement: false,
    ver: 1, rejectNote: '', rounds: [],
    stampFiles: [{ id: 'stamp-s001-07', name: '成都云标-2026-07-结算单(盖章).pdf', size: 284160, type: 'application/pdf', at: '2026-08-03 10:00', by: '张云' }],
    invFiles: [{ id: 'inv-s001-07', name: '成都云标-专票-148800.pdf', size: 198432, type: 'application/pdf', at: '2026-08-03 10:00', by: '张云' }],
    logs: [
      { at: '2026-08-02 10:20', act: '发起结算单', who: '张云', detail: '聚合 1 张已结算申请，待财务审批' },
      { at: '2026-08-02 10:25', act: '财务审批通过', who: '周敏', detail: '收款账户 工商银行成都分行 · 4402****9981，待供应商上传盖章件与发票' },
      { at: '2026-08-03 10:00', act: '上传材料并确认', who: '张云', detail: '盖章件 1 份 + 发票 1 张，状态 → 待财务确认（v1）' },
      { at: '2026-08-04 09:10', act: '财务确认', who: '周敏', detail: '材料核对无误，进入待付款，拆批：月中 74,400 / 月末 74,400' },
      { at: '2026-08-06 09:59', act: '付款结果', who: '管理员', detail: '支付成功；成本计入「生产成本-项目成本 / 外协采购」' },
    ],
  },
  // 7 月尾量结在 8 月付款批次(付款月成单): 财务已批、等供应商上传材料 —— 新链第二格的演示档
  {
    id: 'SB-2608-S001', sup: 'S001', supplierName: supName('S001'), payer: '镇江嘉创', month: '2026-07', payMonth: '2026-08',
    amount: 66000, bonus: 0, state: '待供应商上传确认', mid: 0, end: 66000,
    bank: '工商银行成都分行', acct: '4402****9981', applies: ['SA-2607-003'], released: [],
    genAt: '2026-08-02', genBy: '张云', batchNote: '月末全付（2026-08-31）',
    payNote: '', payNoteLogs: [], costAt: '', costNode: '', agreementNo: 'KJ-2023-0412', periods: ['2026-07'], supplement: false,
    ver: 1, rejectNote: '', rounds: [], stampFiles: [], invFiles: [],
    logs: [
      { at: '2026-08-02 11:00', act: '发起结算单', who: '张云', detail: '聚合 1 张已结算申请，待财务审批' },
      { at: '2026-08-03 09:00', act: '财务审批通过', who: '周敏', detail: '收款账户 工商银行成都分行 · 4402****9981，待供应商上传盖章件与发票' },
    ],
  },
  // 新链首格演示档: 供应商刚发起、停在财务审批前; 同键(2026-08 × 镇江嘉创)已上这张在用单,
  // 延后结完的 SA-2608-007 事后再发只能出补结算单(-B)
  {
    id: 'SB-2608-S004', sup: 'S004', supplierName: supName('S004'), payer: '镇江嘉创', month: '2026-08', payMonth: '2026-08',
    amount: 182000, bonus: 0, state: '待财务审批', mid: 182000, end: 0,
    bank: 'BDO Unibank', acct: '0023****1190', applies: ['SA-2608-004'], released: [],
    genAt: '2026-09-02', genBy: 'Ramon', batchNote: '月中全付（2026-08-15）',
    payNote: '', payNoteLogs: [], costAt: '', costNode: '', agreementNo: 'KJ-2026-0210', periods: ['2026-08'], supplement: false,
    ver: 1, rejectNote: '', rounds: [], stampFiles: [], invFiles: [],
    logs: [
      { at: '2026-09-02 10:00', act: '发起结算单', who: 'Ramon', detail: '聚合 1 张已结算申请，待财务审批' },
    ],
  },
  // 第一关没批: 单子作废、申请释放(released), SA-2607-002 回到可发起列表, 供应商改好重发
  {
    id: 'SB-2607-S002', sup: 'S002', supplierName: supName('S002'), payer: '镇江嘉创', month: '2026-07', payMonth: '2026-07',
    amount: 50000, bonus: -400, state: '已退回', mid: 25000, end: 25000,
    bank: '建设银行西安分行', acct: '6210****4432', applies: [], released: ['SA-2607-002'],
    genAt: '2026-08-02', genBy: '孙毅', batchNote: '月中月末各半 · 月中批 2026-07-15 · 月末批 2026-07-31',
    payNote: '', payNoteLogs: [], costAt: '', costNode: '', agreementNo: 'KJ-2024-0115', periods: ['2026-07'], supplement: false,
    ver: 1, rejectNote: '扣罚依据缺合同条款附件，请补材料后重新发起', rounds: [], stampFiles: [], invFiles: [],
    logs: [
      { at: '2026-08-02 09:40', act: '发起结算单', who: '孙毅', detail: '聚合 1 张已结算申请，待财务审批' },
      { at: '2026-08-02 15:20', act: '财务审批退回', who: '周敏', detail: '扣罚依据缺合同条款附件，请补材料后重新发起（1 张申请已释放，可重新发起）' },
    ],
  },
  // 原站导入遗留档: 没挂本仓申请(applies 空), 详情弹窗「关联申请」读它自己的历史
  {
    id: 'SB-2606-S002', sup: 'S002', supplierName: supName('S002'), payer: '镇江嘉创', month: '2026-06', payMonth: '2026-06',
    amount: 165000, bonus: 0, state: '支付成功', mid: 165000, end: 0,
    bank: '建设银行西安分行', acct: '6210****4432', applies: [], released: [],
    genAt: '2026-07-03', genBy: '孙毅', batchNote: '月中全付（2026-06-15）',
    payNote: '', payNoteLogs: [], costAt: '2026-07-15', costNode: 'E2-4', agreementNo: '', periods: ['2026-06'], supplement: false,
    ver: 1, rejectNote: '', rounds: [],
    stampFiles: [{ id: 'stamp-s002-06', name: '西安数联-2026-06-结算单(盖章).pdf', size: 265980, type: 'application/pdf', at: '2026-07-04 10:12', by: '孙毅' }],
    invFiles: [{ id: 'inv-s002-06', name: '西安数联-专票-165000.pdf', size: 187220, type: 'application/pdf', at: '2026-07-04 10:12', by: '孙毅' }],
    logs: [
      { at: '2026-07-03 10:00', act: '发起结算单', who: '孙毅', detail: '原站导入遗留档（无关联结算申请）' },
      { at: '2026-07-03 15:00', act: '财务审批通过', who: '周敏', detail: '收款账户 建设银行西安分行 · 6210****4432，待供应商上传盖章件与发票' },
      { at: '2026-07-04 10:12', act: '上传材料并确认', who: '孙毅', detail: '盖章件 1 份 + 发票 1 张，状态 → 待财务确认（v1）' },
      { at: '2026-07-05 09:00', act: '财务确认', who: '周敏', detail: '材料核对无误，进入待付款，拆批：月中 165,000 / 月末 0' },
      { at: '2026-07-15 16:00', act: '付款结果', who: '周敏', detail: '银行流水回传匹配，支付成功；成本计入「生产成本-项目成本 / 外协采购」' },
    ],
  },
]

/** 催促记录演示档(原 settles.ts 内联种子原样搬迁) */
export const urgeLogsSeed = (): UrgeLog[] => [
  { pm: '白慧娟', month: '2026-12', by: '周敏', at: '2026-12-03 09:20', channels: ['站内消息', '企业微信'], note: '请尽快完成本月结算申请' },
]

