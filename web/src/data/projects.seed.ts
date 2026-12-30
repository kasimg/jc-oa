// 项目域 mock 轨演示种子 (Q24 外置推广, 2026-10-14): 演示数据只住这里, projects.ts 只留类型/反应数组/双轨逻辑。
// 纯字面量种子, 裸常量出稿即可 (只 import type, 无运行时模块环, 不像 settles.seed 要工厂函数避 TDZ)。
import type { Project } from './projects'

/** 项目演示档(原 projects.ts 内联种子原样搬迁, 注释即业务叙事, 不改一字); UI2 起演示档带 createdBy(与创建留痕 who 同人)与 bizOwners(商务负责人列演示), 原站抓包档不带(照抄原则) */
export const PROJECTS_SEED: Project[] = [
  // —— 原站真实快照 ——
  {
    id: 'PMU446KKY', name: '声谷·智能标注一期', pm: '沈枭雄白慧娟', state: '执行中', customer: '1', customerName: '声谷传媒有限公司', customerShort: '声谷传媒',
    started: '2026-09-10', deadline: '', accuracy: 98, createdAt: '2026-09-16 21:06:04',
    pricing: [
      { type: '语音转写', unit: '条', stage: '标注', est: '', people: 0 },
      { type: '短视频分类', unit: '条', stage: '标注', est: '', people: 0 },
      { type: '文本情感', unit: '条', stage: '标注', est: '', people: 0 },
      { type: '商品图像框选', unit: '张', stage: '标注', est: '', people: 0 },
      { type: '关键帧抽取', unit: '帧', stage: '标注', est: '', people: 0 },
    ],
    parties: [
      { sup: 'S-0001', items: [{ type: '短视频分类', unit: '条', stage: '标注', ap: 5, done: 0, ranges: [{ ap: 5, ar: null, from: '2026-01-01', to: '2099-12-31', note: '存量迁移：按迁移前的现行价建默认区间' }], baseDone: 0 }] },
      { sup: 'S001', items: [{ type: '语音转写', unit: '条', stage: '标注', ap: 10, done: 0, baseDone: 0 }] },
      { sup: 'S-0002', items: [{ type: '语音转写', unit: '条', stage: '标注', ap: null, done: 0, baseDone: 0 }] },
    ],
    stages: [], tags: [], insiders: 4,
    logs: [
      { at: '2026-09-21 11:46:30', act: '新增供应商', who: '管理员', detail: 'kasim：语音转写 · 条 · 标注 @待定' },
      { at: '2026-09-21 10:33:10', act: '新增供应商', who: '管理员', detail: '成都云标数据服务有限公司：语音转写 · 条 · 标注 @10' },
      { at: '2026-09-17 10:44:37', act: '新增供应商', who: '管理员', detail: '数点科技有限公司：短视频分类 · 条 · 标注 @5' },
      { at: '2026-09-16 21:10:18', act: '状态推进', who: '沈枭雄', detail: '试标中 → 执行中（试标通过）' },
    ],
    daily: [], urges: [], pricingLogs: [],
  },
  {
    id: 'PMU44QY45', name: '声谷·质检标注二期', pm: '白慧娟管理员', state: '执行中', customer: '1', customerName: '声谷传媒有限公司', customerShort: '声谷传媒',
    started: '2026-09-12', deadline: '', accuracy: 97, createdAt: '2026-09-16 21:21:54',
    pricing: [], parties: [], stages: [], tags: [], insiders: 3,
    logs: [{ at: '2026-09-21 16:58:43', act: '状态推进', who: '管理员', detail: '试标中 → 执行中（试标通过）' }],
    daily: [], urges: [], pricingLogs: [],
  },
  {
    id: 'PMU4WH0QV', name: '视频标注', pm: '白慧娟管理员', state: '试标中', customer: '2', customerName: '字节跳动', customerShort: '字节',
    started: '2026-09-12', deadline: '', accuracy: 95, createdAt: '2026-09-17 10:15:58',
    pricing: [], parties: [], stages: [], tags: [], insiders: 20,
    logs: [], daily: [], urges: [], pricingLogs: [],
  },
  {
    id: 'PMU4WIUUS', name: '视频描述', pm: '白慧娟', state: '执行中', customer: '1', customerName: '声谷传媒有限公司', customerShort: '声谷传媒',
    started: '2026-09-19', deadline: '2026-11-19', accuracy: 98, createdAt: '2026-09-17 10:18:34',
    pricing: [], parties: [], stages: [], tags: [], insiders: 10,
    logs: [{ at: '2026-09-17 10:18:34', act: '状态推进', who: '沈枭雄', detail: '试标中 → 执行中（试标通过）' }],
    daily: [], urges: [], pricingLogs: [],
  },
  {
    id: 'project-20260806-1', name: '213123', pm: '赵一凡', state: '试标中', customer: '1', customerName: '声谷传媒有限公司', customerShort: '声谷传媒',
    started: '2026-08-06', deadline: '2026-09-18', accuracy: '', createdAt: '2026-08-06 19:26:15',
    pricing: [{ type: '关键帧抽取', unit: '帧', stage: '数据采集', est: 222, ap: 2.1, ar: 3.6, done: 0, people: 12 }],
    parties: [
      { sup: 'S-0001', items: [{ type: '关键帧抽取', unit: '帧', stage: '数据采集', ap: 2.1, done: 0, ranges: [{ ap: 2.1, ar: null, from: '2026-08-06', to: '2099-12-31', note: '新增供应商时建立的起始区间' }], baseDone: 0 }] },
    ],
    stages: ['数据采集', '数据清洗'], tags: [], insiders: 0, members: ['赵一凡'],
    logs: [
      { at: '2026-08-06 19:26:54', act: '新增供应商', who: '管理员', detail: '数点科技有限公司，计价明细 1 条' },
      { at: '2026-08-06 19:26:54', act: '维护项目信息', who: '管理员', detail: '计价配置：1 行 → 1 行（含单价 / 预估量调整）' },
      { at: '2026-08-06 19:26:15', act: '创建项目', who: '管理员', detail: '创建并配置计价' },
    ],
    daily: [], urges: [],
    pricingLogs: [{ at: '2026-08-06 19:26:54', act: '新增供应商价格条目', who: '管理员', target: '数点科技有限公司', to: '关键帧抽取 · 帧 · 数据采集' }],
  },
  {
    id: 'PMU74GR6C', name: 'A', pm: '管理员', state: '试标中', customer: '1', customerName: '声谷传媒有限公司', customerShort: '声谷传媒',
    started: '2026-08-01', deadline: '2026-08-31', accuracy: 89, createdAt: '2026-09-18 23:32:38',
    pricing: [
      { type: '文本情感', unit: '张', stage: '', est: 0, ap: null, ar: null, done: 0, people: 0 },
      { type: '短视频分类', unit: '条', stage: '', est: 0, ap: null, ar: null, done: 0, people: 0 },
      { type: '短视频分类', unit: '条', stage: '', est: 0, ap: null, ar: null, done: 0, people: 0 },
      { type: '短视频分类', unit: '条', stage: '', est: 0, ap: null, ar: null, done: 0, people: 0 },
    ],
    parties: [
      { sup: 'S-0001', items: [{ type: '文本情感', unit: '张', stage: '', ap: null, done: 0, ranges: [], baseDone: 0 }] },
    ],
    stages: [], tags: [], insiders: 10, members: ['管理员'],
    logs: [
      { at: '2026-09-21 18:22:00', act: '新增供应商', who: '管理员', detail: '数点科技有限公司：文本情感 · 张 · - @待定' },
      { at: '2026-09-21 18:22:00', act: '维护项目信息', who: '管理员', detail: '计价配置：3 行 → 4 行（含单价 / 预估量调整）' },
      { at: '2026-09-21 18:11:06', act: '维护项目信息', who: '管理员', detail: '计价配置：2 行 → 3 行（含单价 / 预估量调整）' },
      { at: '2026-09-21 17:59:01', act: '维护项目信息', who: '管理员', detail: '计价配置：1 行 → 2 行（含单价 / 预估量调整）' },
      { at: '2026-09-21 11:57:23', act: '维护项目信息', who: '管理员', detail: '计价配置：0 行 → 1 行（含单价 / 预估量调整）' },
    ],
    daily: [], urges: [], pricingLogs: [],
  },
  // —— [演示] 补种: 挂在演示客户下, 完成量非零, 让客户详情「关联项目」表与项目列表有可看数据 ——
  {
    id: 'PRJ-D101', name: '[演示]快手·短视频内容审核三期', pm: '沈枭雄', createdBy: '沈枭雄', state: '执行中', customer: 'C101', customerName: '[演示]快手科技(北京)有限公司', customerShort: '快手',
    started: '2026-07-01', deadline: '2026-12-31', accuracy: 96, createdAt: '2026-07-01 10:00:00',
    pricing: [
      { type: '内容审核', unit: '条', stage: '标注', est: 250000, ap: 0.9, ar: 1.5, done: 186000, people: 25 },
      { type: '违规归类', unit: '条', stage: '质检', est: 60000, ap: 1.2, ar: null, done: 42000, people: 8 },
    ],
    parties: [
      { sup: 'S001', items: [{ type: '内容审核', unit: '条', stage: '标注', ap: 0.9, done: 186000, baseDone: 186000, ranges: [
        { ap: 0.8, ar: null, from: '2026-07-01', to: '2026-08-31', note: '项目启动价' },
        { ap: 0.9, ar: null, from: '2026-09-01', to: '2099-12-31', note: '2026 年 Q3 调价' },
      ] }] },
      { sup: 'S002', items: [{ type: '违规归类', unit: '条', stage: '质检', ap: 1.2, done: 42000, baseDone: 42000, ranges: [
        { ap: 1.0, ar: null, from: '2026-07-01', to: '2026-08-31', note: '项目启动价' },
        { ap: 1.2, ar: null, from: '2026-09-01', to: '2099-12-31', note: '2026 年 Q3 调价' },
      ] }] },
    ],
    stages: ['标注', '质检'], tags: ['短视频', '24h 排班'], insiders: 12, members: ['孙晓', '周敏'],
    logs: [
      { at: '2026-07-05 09:00:00', act: '状态推进', who: '沈枭雄', detail: '试标中 → 执行中（试标通过）' },
      { at: '2026-07-01 10:00:00', act: '创建项目', who: '沈枭雄', detail: '创建并配置计价' },
    ],
    daily: [], urges: [],
    pricingLogs: [
      { at: '2026-09-01 10:12:00', act: '新增价格区间', who: '沈枭雄', target: '成都云标数据服务有限公司', to: '内容审核 · 条 · 标注 · 2026-09-01 ~ 2099-12-31 @0.90' },
      { at: '2026-09-01 10:10:00', act: '新增价格区间', who: '沈枭雄', target: '西安数联标注科技有限公司', to: '违规归类 · 条 · 质检 · 2026-09-01 ~ 2099-12-31 @1.20' },
      { at: '2026-07-05 09:20:00', act: '新增供应商价格条目', who: '沈枭雄', target: '西安数联标注科技有限公司', to: '违规归类 · 条 · 质检' },
      { at: '2026-07-05 09:18:00', act: '新增供应商价格条目', who: '沈枭雄', target: '成都云标数据服务有限公司', to: '内容审核 · 条 · 标注' },
    ],
  },
  {
    id: 'PRJ-D102', name: '[演示]达佳·直播切片标注一期', pm: '白慧娟', createdBy: '白慧娟', bizOwners: ['李强'], state: '试标中', customer: 'C102', customerName: '[演示]北京达佳互联信息技术有限公司', customerShort: '达佳互联',
    started: '2026-09-01', deadline: '2026-11-30', accuracy: 95, createdAt: '2026-09-01 09:20:00',
    pricing: [{ type: '直播切片', unit: '段', stage: '标注', est: 5000, ap: 2.5, ar: 4, done: 3200, people: 6 }],
    parties: [
      { sup: 'S002', items: [{ type: '直播切片', unit: '段', stage: '标注', ap: 2.5, done: 3200, baseDone: 3200 }] },
    ],
    stages: ['标注'], tags: ['短视频'], insiders: 6, members: ['林川'],
    logs: [{ at: '2026-09-01 09:20:00', act: '创建项目', who: '白慧娟', detail: '创建并配置计价' }],
    daily: [], urges: [], pricingLogs: [],
  },
  {
    id: 'PRJ-D103', name: '[演示]哔哩哔哩·游戏动作采集', pm: '赵一凡', createdBy: '赵一凡', bizOwners: ['高明'], state: '已收款', customer: 'C103', customerName: '[演示]上海哔哩哔哩科技有限公司', customerShort: '哔哩哔哩',
    started: '2026-04-10', deadline: '2026-08-31', accuracy: 98, createdAt: '2026-04-10 14:00:00',
    pricing: [{ type: '动作采集', unit: '组', stage: '数据采集', est: 5200, ap: 35, ar: 52, done: 5200, people: 4 }],
    parties: [
      { sup: 'S004', items: [{ type: '动作采集', unit: '组', stage: '数据采集', ap: 35, done: 5200, baseDone: 5200 }] },
    ],
    stages: ['数据采集', '验收'], tags: ['自有团队'], insiders: 4, members: ['赵一凡'],
    logs: [
      { at: '2026-08-20 10:00:00', act: '状态推进', who: '管理员', detail: '已开票 → 已收款' },
      { at: '2026-04-10 14:00:00', act: '创建项目', who: '赵一凡', detail: '创建并配置计价' },
    ],
    daily: [], urges: [], pricingLogs: [],
  },
  {
    id: 'PRJ-D104', name: '[演示]小马智行·点云预标注', pm: '沈枭雄', createdBy: '沈枭雄', bizOwners: ['李强', '高明'], state: '执行中', customer: 'C104', customerName: '[演示]小马智行(北京)科技有限公司', customerShort: '小马智行',
    started: '2026-08-15', deadline: '2027-02-28', accuracy: 97, createdAt: '2026-08-15 11:30:00',
    pricing: [{ type: '点云 3D 框', unit: '帧', stage: '标注', est: 120000, ap: 4.6, ar: 7.5, done: 68000, people: 18 }],
    parties: [
      { sup: 'S004', items: [{ type: '点云 3D 框', unit: '帧', stage: '标注', ap: 4.6, done: 68000, baseDone: 68000 }] },
    ],
    stages: ['标注', '质检'], tags: ['自动驾驶', '点云标注'], insiders: 18, members: ['孙晓'],
    logs: [
      { at: '2026-08-18 09:30:00', act: '状态推进', who: '沈枭雄', detail: '试标中 → 执行中（试标通过）' },
      { at: '2026-08-15 11:30:00', act: '创建项目', who: '沈枭雄', detail: '创建并配置计价' },
    ],
    daily: [], urges: [], pricingLogs: [],
  },
  {
    id: 'PRJ-D105', name: '[演示]中启金融·客服录音转写', pm: '白慧娟', createdBy: '白慧娟', bizOwners: ['高明'], state: '已对账', customer: 'C105', customerName: '[演示]中启金融数据服务有限公司', customerShort: '中启金融',
    started: '2026-03-01', deadline: '2026-06-30', accuracy: 94, createdAt: '2026-03-01 10:00:00',
    pricing: [{ type: '录音转写', unit: '小时', stage: '标注', est: 1200, ap: 55, ar: 88, done: 1200, people: 5 }],
    parties: [
      { sup: 'S001', items: [{ type: '录音转写', unit: '小时', stage: '标注', ap: 55, done: 1200, baseDone: 1200, ranges: [
        { ap: 50, ar: null, from: '2026-03-01', to: '2026-06-30', note: '项目启动价' },
        { ap: 55, ar: null, from: '2026-07-01', to: '2099-12-31', note: '2026-07 调价（量大让利后回调）' },
      ] }] },
    ],
    stages: ['数据采集', '标注'], tags: ['语音转写', '中文'], insiders: 5, members: ['周敏'],
    logs: [
      { at: '2026-07-10 15:00:00', act: '状态推进', who: '管理员', detail: '已验收 → 已对账' },
      { at: '2026-03-01 10:00:00', act: '创建项目', who: '白慧娟', detail: '创建并配置计价' },
    ],
    daily: [], urges: [],
    pricingLogs: [
      { at: '2026-07-01 09:30:00', act: '新增价格区间', who: '白慧娟', target: '成都云标数据服务有限公司', to: '录音转写 · 小时 · 标注 · 2026-07-01 ~ 2099-12-31 @55.00' },
      { at: '2026-03-05 10:00:00', act: '新增供应商价格条目', who: '白慧娟', target: '成都云标数据服务有限公司', to: '录音转写 · 小时 · 标注' },
    ],
  },
  {
    id: 'PRJ-D106', name: '[演示]星辰教育·题库清洗', pm: '赵一凡', createdBy: '赵一凡', state: '试标中', customer: 'C106', customerName: '[演示]星辰教育科技有限公司', customerShort: '星辰教育',
    started: '2026-09-10', deadline: '2026-10-31', accuracy: '', createdAt: '2026-09-10 16:40:00',
    pricing: [], parties: [], stages: ['数据清洗'], tags: [], insiders: 3, members: [],
    logs: [{ at: '2026-09-10 16:40:00', act: '创建项目', who: '赵一凡', detail: '创建' }],
    daily: [], urges: [], pricingLogs: [],
  },
]
