// 固定资产 mock 轨演示种子 (Q24 外置二批, 2026-10-14): 台账与领用日志演示数据只住这里,
// assets.ts 只留类型/字典/流程动作/双轨逻辑。纯字面量裸常量出稿 (只 import type)。
import type { AssetItem, AssetLog, AssetRepairRow } from './assets'

/** 台账演示档(原 assets.ts 内联种子搬迁; AS2 折旧四键 depreciate/useMonths/residualRate/depFrom、
 *  AS5 审核三键 audited/auditAt/auditBy 已删; AS6 保修至 warrantyTo 停止读写不搬,
 *  lease/leaseTo/useTo 三键出稿 —— 存量演示档一律按购买理解不回填, 与后端种子同口径; AB4 consumable 出稿 —— 存量按否全 FALSE, ZC-2026-002 置 TRUE 一行演示易耗品筛选) */
export const ASSET_ITEMS_SEED: AssetItem[] = [  // —— 原站 2026-09-23 快照全量照抄 (例外: 字典轨换水 keyed 先行刀 W2, cat/org 已按 S3 V62 同款刷成字典行 id 文本 (9001 段 = system.seed keyed 行稳定假 id), 未命中存量照真轨留原值: org 空×3 + cat 中文名×2 (V76 类别替换后两个中文名仍命字典); 反查回退原值显示, 不炸不洗) ——
  { id: 'ZC-2026-001', name: '联想ThinkPad X1 笔记本', org: '', cat: '9002', sn: 'ThinkPad X1 Carbon', model: '', dept: '', project: '', projectName: '', place: 'PF-3XK7T2', buyOn: '2026-08-15', price: 1000, lease: false, consumable: false, isPublic: false, leaseTo: '', useTo: '', note: '', at: '2026-09-16 21:40:23', by: '孙黎' },
  { id: 'ZC-2026-002', name: '戴尔标注工作站', org: '', cat: '台式机', sn: '', model: 'OptiPlex 7010', dept: '项目部', project: '', projectName: '', place: '', buyOn: '2026-08-20', price: 0, lease: false, consumable: true, isPublic: false, leaseTo: '', useTo: '', note: '', at: '2026-09-16 21:45:46', by: '孙黎' },
  { id: 'AS0001', name: '荣耀笔记本电脑', org: '', cat: '笔记本电脑', sn: '', model: '35435435435', dept: '镇江嘉创', project: '', projectName: '', place: '5楼库房', buyOn: '2026-09-22', price: 5888, lease: false, consumable: false, isPublic: false, leaseTo: '', useTo: '', note: '', at: '2026-09-22 15:01:52', by: '王建国' },
  { id: '01-04-2026-00001', name: '戴尔标注工作站', org: '9001', cat: '9003', sn: '', model: '123', dept: '项目部', project: '', projectName: '', place: '', buyOn: '2026-08-20', price: 12000, lease: false, consumable: false, isPublic: false, leaseTo: '', useTo: '', note: '', at: '2026-09-22 16:40:13', by: '管理员' },
  { id: '01-01-2026-00001', name: '联想ThinkPad X1 笔记本', org: '9001', cat: '9002', sn: 'ThinkPad X1 Carbon', model: '', dept: '', project: '', projectName: '', place: 'PF-3XK7T2', buyOn: '2026-08-15', price: 1000, lease: false, consumable: false, isPublic: false, leaseTo: '', useTo: '', note: '', at: '2026-09-23 01:56:04', by: '管理员' },
]

/** 领用/归还/调拨日志演示档(原样搬迁, 不改一字) */
export const ASSET_LOGS_SEED: AssetLog[] = [  { id: 'ALMU45EQH2', assetId: 'ZC-2026-001', kind: '领用', who: '陈珊', at: '2026-09-16', note: '', by: '孙黎' },
  { id: 'ALMU45M13W', assetId: 'ZC-2026-002', kind: '领用', who: '陈珊', at: '2026-09-16', note: '', by: '孙黎' },
  { id: 'ALMUCC4B8Y', assetId: 'AS0001', kind: '领用', who: '赵立佳', at: '2026-09-24', note: '旧电脑太卡', by: '王建国' },
  { id: 'ALMUCC4QWA', assetId: 'AS0001', kind: '归还', who: '', at: '2026-09-28', note: '不用了，不好用', by: '王建国' },
  { id: 'ALMUCC9G3H', assetId: 'AS0001', kind: '送修', who: '', at: '2026-09-30', note: '键盘坏了', by: '王建国' },
  { id: 'ALMUCCM5OB', assetId: 'AS0001', kind: '修复', who: '', at: '2026-10-22', note: '', by: '王建国' },
]

/** 维修记录演示档 (批次8 AB2, 只读面): 在修 1 + 已完成 2, 挂现有台账档故事自洽
 *  (AS0001 送修/修复日志 ↔ 已完成维修行; ZC-2026-002 在修); 送修日倒序 = 展示序 */
export const ASSET_REPAIRS_SEED: AssetRepairRow[] = [
  { id: 1, assetCode: 'ZC-2026-002', sentOn: '2026-10-12', vendor: '镇江嘉创电脑维修', fee: null, state: '维修中', doneOn: '', note: '主板故障待报价', srcInst: 'FA-ASSET-REPAIR-26101201' },
  { id: 2, assetCode: 'AS0001', sentOn: '2026-09-30', vendor: '荣耀官方售后', fee: 280.5, state: '已完成', doneOn: '2026-10-22', note: '键盘更换', srcInst: 'FA-ASSET-REPAIR-26093001' },
  { id: 3, assetCode: '01-01-2026-00001', sentOn: '2026-08-20', vendor: '戴尔售后服务站', fee: 1580, state: '已完成', doneOn: '2026-09-02', note: '屏幕排线', srcInst: 'FA-ASSET-REPAIR-26082001' },
]
