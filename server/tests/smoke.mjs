/**
 * 部署后冒烟：把「会打到服务端的关键链路」都真的跑一遍。
 *
 * 存在的理由 (史实教训照搬 SRC/tests/smoke.mjs 头注): 原站曾有一次改动把附件
 * 配额校验误插进 /api/next-code 发号接口, 造成发起结算申请必 500; 当时的验收
 * 只扫了页面渲染、没有新建单据, 因此漏掉了。本仓的 /api/next-code (OPT-B2)
 * 与结算 create 同 jar 同进程 —— 单元测试拦不住"打包/配置/迁移"层面的误伤,
 * 只有对活实例真发一次请求才算数。
 *
 * **登记制**: 凡是新增/修改服务端接口, 都应该在这里有一条对应的调用。
 * 本文件是登记台账本身 —— 改了端点不改这里, 冒烟就不再代表真实接口面。
 *
 * 用法:
 *   node tests/smoke.mjs [baseUrl]        # 默认 http://127.0.0.1:8083
 *
 * 前置:
 *   - 目标库已重放 seed: db/reset-dev.sh (冒烟会写库——新建申请并推进到
 *     已结算; 跑前重置一次, 结果不随跑的次数漂移, 跑后留痕属预期)
 *   - 账号 = seed 演示账号 (口令统一 DevSmoke123, 可用 SMOKE_PASS 覆盖)
 *
 * 提示: 后端连不上库时 /api/auth/login 会挂到连接池超时才回 —— 本脚本
 * 每个请求带 15s 超时, 挂满即报"目标库不可达"而不是无限等。
 */
const B = (process.argv[2] || 'http://127.0.0.1:8083').replace(/\/+$/, '') + '/api/';
const PASS_ = process.env.SMOKE_PASS || 'DevSmoke123';
let pass = 0, fail = 0;
const ok = (name, cond, extra = '') => {
  cond ? (pass++, console.log('  ✓ ' + name))
       : (fail++, console.log('  ✗ ' + name + (extra ? ' — ' + extra : '')));
};
const j = async (c, u, opt = {}) => {
  const r = await fetch(B + u, {
    ...opt,
    headers: { 'Content-Type': 'application/json', ...(c ? { cookie: c } : {}), ...opt.headers },
    signal: AbortSignal.timeout(15000),
  });
  return { status: r.status, cookie: r.headers.get('set-cookie'), body: await r.json().catch(() => ({})) };
};
const login = async (u, p) => {
  let r;
  try {
    r = await j(null, 'auth/login', { method: 'POST', body: JSON.stringify({ username: u, password: p }) });
  } catch (e) {
    if (e?.name === 'TimeoutError' || /abort/i.test(String(e?.message))) {
      throw new Error(`${u} 登录请求 ${15000 / 1000}s 无响应 —— 后端没起, 或后端连的目标库不可达` +
        ' (连接池挂起表现为请求吊死; 先核 baseUrl 与库)');
    }
    throw e;
  }
  if (r.status !== 200 || r.body.code !== 'OK') {
    throw new Error(`${u} 登录失败: HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 200)}` +
      ' (口令不对? 目标库未灌 seed? 演示账号口令可用 SMOKE_PASS 覆盖)');
  }
  return { cookie: (r.cookie || '').split(';')[0], me: r.body.data };
};

console.log('\n— 会话与快照 (Cookie Session, 禁 JWT) —');
const pm = await login('zhaoyifan', PASS_);   // 项目负责人 (赵一凡)
const fin = await login('zhoumin', PASS_);    // 财务 (周敏)
const biz = await login('linchuan', PASS_);   // 商务 (林川)
ok('PM / 财务 / 商务均可登录', true);
ok('me 下发昵称与权限点 (角色继承并集)',
   !!pm.me.nickname && Array.isArray(pm.me.permissions), JSON.stringify(pm.me).slice(0, 120));

// B9b bootstrap 聚合退役后读轨 = 各域 GET /api/<readKey> (键名=readKey), 壳 {rows, hiddenColumns};
// 整键不发 = rows 出 null (ReadGate.narrowOne, 聚合「键缺省」在端点轨的同义形)。键集 = 本脚本消费的 16 键。
const READ_KEYS = ['settleApplies', 'settleBills', 'urgeLogs', 'projects', 'customers',
  'suppliers', 'messages', 'expTree', 'expMap', 'costHook', 'bankFlows', 'coAccounts',
  'flowInsts', 'assetItems', 'assetLogs', 'DICT'];
const tables = async (c, keys = READ_KEYS) => Object.fromEntries(await Promise.all(
  keys.map(async (k) => {
    const r = await j(c, k);
    return [k, r.body.code === 'OK' ? (r.body.data?.rows ?? null) : null];
  })));
const pmT = await tables(pm.cookie);
const finT = await tables(fin.cookie);
const SETTLE_KEYS = ['settleApplies', 'settleBills', 'urgeLogs'];
// OPT-B1e 行范围: pm (data_scope=5 → mine) 只见自己项目下的申请; 结算单/催促是
// 跨 PM 聚合键, mine 角色整键不发 (SRC :424: 不属于 PM 的数据范围, 发了反而误导)。
// settlePermits 键随 L15 环节闸退役无读端点, 不再参与断言。
ok('PM 读端点: settleApplies 行集在; settleBills/urgeLogs 整键不发 (OPT-B1e)',
   Array.isArray(pmT.settleApplies) &&
   ['settleBills', 'urgeLogs'].every(k => pmT[k] == null),
   JSON.stringify({ settleBills: pmT.settleBills, urgeLogs: pmT.urgeLogs }));
ok('财务读端点拿到结算链三键 (scope=all 不裁行)', SETTLE_KEYS.every(k => Array.isArray(finT[k])));
// 结算记录按发起人隔离刀 (2026-12-14): 新读口壳五键 {rows, mine, pending, allVisible, hiddenColumns},
// mine/pending 是单号数组 (行对象只在 rows 里出现一次)。
const mySettle = await j(pm.cookie, 'mySettleApplies');
ok('mySettleApplies: 壳五键 + 单号数组 (PM 视角)',
   mySettle.body.code === 'OK' && Array.isArray(mySettle.body.data?.rows) &&
   Array.isArray(mySettle.body.data?.mine) && Array.isArray(mySettle.body.data?.pending) &&
   typeof mySettle.body.data?.allVisible === 'boolean',
   JSON.stringify(mySettle.body).slice(0, 160));

console.log('\n— 发号 (案发地: 原站发号接口曾被误伤致结算必 500) —');
const period = '2027-01';
const nc = await j(pm.cookie, `next-code?domain=settleApply&period=${period}`);
ok('settleApply 发号 SA-YYMM-NNN',
   nc.body.code === 'OK' && /^SA-\d{4}-\d{3}$/.test(nc.body.data?.code || ''), JSON.stringify(nc.body).slice(0, 160));
const ncBad = await j(pm.cookie, 'next-code?domain=nope&period=' + period);
ok('未知 domain 发号被拒 (envelope 非 OK)', ncBad.body.code !== 'OK', JSON.stringify(ncBad.body).slice(0, 120));

console.log('\n— 结算申请全链: create → pass×4 → 已结算 —');
// OPT-B1e: pm 视角 settleApplies 只剩自己项目下的申请 (seed 里多为他人/悬空项目 → 空数组
// 是批 4 的正确形态); 档案与明细形状改从财务视角 (scope=all) 现值抄, proj 用 pm 可见项目
const seedRow = (finT.settleApplies || [])[0];
if (!seedRow) {
  console.log('  ✗ 结算申请读端点为空 —— 目标库未灌 seed, 先跑 db/reset-dev.sh');
  process.exit(1);
}
// U07 起主链的「商务审批」那一格读这档项目的 biz_owners, 下面要在它身上改名单 —— 取档口径与 U04 段对齐:
// 「赵一凡 名下」之外再加两条 (客户侧计价行非空: STL-0020 计价完整性闸挂 create, 未配自身行的档发起即拦
// —— 闸只判 create 一次, 后续名单维护的 /update 把价行重建为冒烟自造行也无碍; 所属客户是数字 id: U06 的
// 子集判据要能解析到客户档, 客户不给人在池外就配不出 L2 要的名单。环节缺的档由 projBodyOf 顺带补
// 「数据清洗」, 自造行的环节要有落点)。
const myProject = (pmT.projects || []).find(p => (p.pm === '赵一凡' || (p.members || []).includes('赵一凡'))
  && (p.pricing || []).length > 0 && /^\d+$/.test(String(p.customer ?? '')));
if (!myProject) {
  console.log('  ✗ pm 无「无计价行 + 有负责人 + 客户是数字 id」的可见项目 —— 先跑 db/reset-dev.sh');
  process.exit(1);
}
// 项目月度对账台账读端点 (reconcile ticket 08): 列表/下钻共用 reconcileLedger, 主体汇总独立键
const recLedger = await j(fin.cookie, 'reconcileLedger?from=2027-01&to=2027-01');
ok('reconcileLedger: 壳 rows/hiddenColumns (财务视角)',
   recLedger.body.code === 'OK' && Array.isArray(recLedger.body.data?.rows) &&
   typeof recLedger.body.data?.hiddenColumns === 'object',
   JSON.stringify(recLedger.body).slice(0, 160));
const recDetail = await j(fin.cookie,
  `reconcileLedgerDetail?project=${encodeURIComponent(myProject.id)}&month=2027-01`);
ok('reconcileLedgerDetail: 下钻壳可读 (项目×月)',
   recDetail.body.code === 'OK' && Array.isArray(recDetail.body.data?.rows),
   JSON.stringify(recDetail.body).slice(0, 160));
const recSummary = await j(fin.cookie, 'reconcileEntitySummary?from=2027-01&to=2027-01');
ok('reconcileEntitySummary: 开票主体/打款主体独立汇总壳',
   recSummary.body.code === 'OK' &&
   Array.isArray(recSummary.body.data?.rows?.[0]?.byInvoicingEntity) &&
   Array.isArray(recSummary.body.data?.rows?.[0]?.byPayerEntity),
   JSON.stringify(recSummary.body).slice(0, 160));
// 对账看板导出 (reconcile ticket 09): 与页面同筛选/同读闸/同脱敏, 二进制 xlsx 直出
const recExport = await fetch(B + 'reconcile/export', {
  method: 'POST',
  headers: { 'Content-Type': 'application/json', cookie: fin.cookie },
  body: JSON.stringify({ from: '2027-01', to: '2027-01' }),
  signal: AbortSignal.timeout(15000),
});
const recExportBytes = new Uint8Array(await recExport.arrayBuffer());
ok('reconcile/export: 看板导出 xlsx 二进制 (PK 头)',
   recExport.status === 200 && recExportBytes[0] === 0x50 && recExportBytes[1] === 0x4b,
   `HTTP ${recExport.status} CT=${recExport.headers.get('content-type')} len=${recExportBytes.length}`);
const protoLine = (seedRow.lines || [])[0] || {};
const line = (qty, price) => ({
  type: protoLine.type || '语音转写', unit: protoLine.unit || '条',
  qty, price, amount: '', bonus: 0, note: '冒烟' });
const mkCreate = () => ({
  proj: myProject.id, sup: seedRow.sup,
  month: '2026-10', payMonth: '2026-11',
  payer: seedRow.payer || '镇江嘉创', way: '月末全付',
  lines: [line(100, 10)], asDraft: false });

// ── 名单维护夹具 (U07/L2 共用) ——
// seed 原价行多为脏形状 (PRJ-0029/0030 过不了完整性/值域闸) 不能透传; /update 的 pricing 恒发自造一行
// (语音转写/条/首环节, 环节缺的档补「数据清洗」) 重建 —— 挑档已保证 create 发生在任何 update 之前
// (闸只判 create), 重建后的冒烟价行让驳回段的二次 create 照样过闸, 且不照抄 seed 脏价。
const stagesOf = (p) => (p.stages || []).length ? p.stages : ['数据清洗'];
const smokeLineOf = (p) => ({ type: '语音转写', unit: '条', stage: stagesOf(p)[0],
  est: 100, ap: 10, ar: null, people: 0, done: 0 });
/** 前端 ProjEditDrawer 的 baseBody 同款键集 (三组名单只发 bizOwners: 另两组键缺省 = 保持现值, U04/U06 口径);
 *  pricing 恒发自造一行: 每次整批重建后档上都是这条合法价行 */
const projBodyOf = (p) => (list) => JSON.stringify({
  id: p.id, name: p.name, customer: p.customer, pm: p.pm,
  started: p.started, deadline: p.deadline, accuracy: p.accuracy,
  insiders: p.insiders, members: p.members || [],
  tags: [...(p.tags || [])], stages: [...stagesOf(p)], pricing: [smokeLineOf(p)],
  bizOwners: list, bizOwner: '冒名的人', assistants: p.assistants || [] });

let r = await j(pm.cookie, 'settle/create', { method: 'POST', body: JSON.stringify(mkCreate()) });
ok('PM 发起结算申请', r.body.code === 'OK' && /^SA-\d{4}-\d{3}$/.test(r.body.data?.id || ''),
   JSON.stringify(r.body).slice(0, 200));
const id = r.body.data?.id;

// 批量提交草稿登记: 新端点 /settle/draft-submit-batch 同事务全或无, 批次内任一单号展开整批
const draftIds = [];
for (let i = 0; i < 2; i++) {
  r = await j(pm.cookie, 'settle/create', { method: 'POST', body: JSON.stringify({ ...mkCreate(), asDraft: true }) });
  if (r.body.code === 'OK') draftIds.push(r.body.data?.id);
}
r = await j(pm.cookie, 'settle/draft-submit-batch', {
  method: 'POST', body: JSON.stringify({ ids: draftIds }),
});
ok('批量提交草稿 → /settle/draft-submit-batch 同事务全或无',
   r.body.code === 'OK' && r.body.data?.updated === 2 && draftIds.length === 2,
   `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 200)}`);

let row = ((await tables(pm.cookie)).settleApplies || []).find(x => x.id === id);
ok('回读: 待商务审批 · ver=1 · 首步 PM 提交',
   row && row.state === '待商务审批' && row.ver === 1 &&
   row.steps?.[0]?.node === 'PM 提交', row && JSON.stringify(row).slice(0, 200));
ok('回读: 金额十进制字符串 + 计算依据 (规则版本/舍入前后/最终金额) 可追溯',
   typeof row?.lines?.[0]?.amount === 'string' && typeof row?.lines?.[0]?.finalAmount === 'string'
   && typeof row?.lines?.[0]?.calc?.ruleVersion === 'string'
   && typeof row?.lines?.[0]?.calc?.finalAmount === 'string',
   JSON.stringify(row?.lines?.[0] || {}).slice(0, 200));

// ── L2 的共用夹具 (U07 权限闸口): 「配一位商务负责人」这一跳主链与下面的 U07 段都要用, 口径同一份 ——
// 先把人补进**所属客户**的商务名单 (U06 的子集判据: 客户不给人在项目侧就写不进去), 再写到项目名单上。
const adm = await login('admin', PASS_);
const admT = await tables(adm.cookie);
const bizName = biz.me.nickname || '林川';
/** U05 段同款客户载荷: 不带 contact/phone 两键 = 这次不动对接人 (键缺省保持现值) */
const custBodyOf = (c) => (list) => JSON.stringify({
  id: c.id, code: c.code, name: c.name, short: c.short || '',
  industry: String(c.industry || '').split(',').filter(Boolean),
  bizOwners: list, bizOwner: '', status: c.status, note: c.note || '',
  invoices: c.invoices || [] });
const custOf = (p, who) => {
  const c = ((who || admT).customers || []).find(x => String(x.id) === String(p.customer));
  if (!c) {
    console.log(`  ✗ ${p.id} 的所属客户 ${p.customer} 不在可见客户表里 —— 先跑 db/reset-dev.sh`);
    process.exit(1);
  }
  return c;
};

// U07/L2 之后, 「待商务审批」那一格只认项目商务名单里的人 —— 主链要的「一路批到已结算」必须先把本人配到
// myProject 上, 否则第 1 枪 pass 就被 STL-0013/0014 拦下。那不是闸的 bug, 正是它存在的目的 (甲方口头②后半)。
await j(biz.cookie, 'customer/save',
  { method: 'POST', body: custBodyOf(custOf(myProject))([bizName]) });
r = await j(adm.cookie, 'project/update',
  { method: 'POST', body: projBodyOf(myProject)([bizName]) });
ok(`底座: 主链那档项目的商务名单配上「${bizName}」(L2 放行的前置)`,
   r.body.code === 'OK' && (r.body.data?.bizOwners || []).join(',') === bizName,
   `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 200)}`);

console.log('\n— 客户结算读/写端点 (V321 客户结算): 商务负责人可读可存 —');
r = await j(biz.cookie, `settleCustomer?project=${encodeURIComponent(myProject.id)}&month=2026-10`);
ok('客户结算读口: 返回壳 rows 含 exists/entered/lines/periods/customerCycle',
   r.body.code === 'OK' && typeof r.body.data?.rows?.exists === 'boolean'
   && typeof r.body.data?.rows?.entered === 'boolean'
   && Array.isArray(r.body.data?.rows?.lines) && Array.isArray(r.body.data?.rows?.periods)
   && typeof r.body.data?.rows?.customerCycle?.type === 'string',
   JSON.stringify(r.body).slice(0, 160));
r = await j(biz.cookie, `settleCustomerMonths?project=${encodeURIComponent(myProject.id)}`);
ok('客户结算月份列表读口: 返回壳 rows 含倒序 months',
   r.body.code === 'OK' && Array.isArray(r.body.data?.rows?.months)
   && r.body.data.rows.months.length > 0, JSON.stringify(r.body).slice(0, 160));
r = await j(biz.cookie, 'settle/customer-cycle-save', { method: 'POST',
  body: JSON.stringify({ project: myProject.id, type: 'manual' }) });
ok('项目结算周期保存: 项目级手动指定规则',
   r.body.code === 'OK' && r.body.data?.type === 'manual',
   JSON.stringify(r.body).slice(0, 160));
r = await j(fin.cookie, `settlePayableRows?project=${encodeURIComponent(myProject.id)}&month=2026-10`);
ok('供应商应付/实付项目月读口: 返回壳 rows 数组 (ticket 06)',
   r.body.code === 'OK' && Array.isArray(r.body.data?.rows), JSON.stringify(r.body).slice(0, 160));
r = await j(fin.cookie, 'settleSupplierBalances?from=2026-10&to=2026-11');
ok('供应商实际未付余额读口: 返回壳 rows 数组 (ticket 06)',
   r.body.code === 'OK' && Array.isArray(r.body.data?.rows), JSON.stringify(r.body).slice(0, 160));
r = await j(biz.cookie, 'settle/customer-save', { method: 'POST',
  body: JSON.stringify({ project: myProject.id, month: '2026-10',
    startOn: '2026-10-01', endOn: '2026-10-07', lines: [] }) });
ok('客户结算期保存: 逐笔起止日期+归属月落客户结算记录',
   r.body.code === 'OK' && r.body.data?.exists === true && r.body.data?.month === '2026-10'
   && Array.isArray(r.body.data?.periods) && r.body.data.periods.length === 1,
   JSON.stringify(r.body).slice(0, 160));
r = await j(biz.cookie, 'settle/customer-save', { method: 'POST',
  body: JSON.stringify({ project: myProject.id, month: '2026-09',
    startOn: '2026-09-01', endOn: '2026-09-07', mode: 'gross', grossTotal: '106',
    lines: [{ pricingKey: '["","","","",""]', qty: 999 }] }) });
ok('客户结算含税总额模式: 空月只计总额入项目应收且不反推明细行',
   r.body.code === 'OK' && r.body.data?.total === '106.00'
   && r.body.data?.periods?.length === 1
   && r.body.data.periods.some(p => p.mode === 'gross' && p.amount === '106.00' && p.lines.length === 0),
   JSON.stringify(r.body).slice(0, 200));
const smokeGross = r.body.data?.periods?.[0];
r = await j(biz.cookie, 'settle/customer-move-month', { method: 'POST',
  body: JSON.stringify({ project: myProject.id, recordId: smokeGross?.id,
    month: '2026-08', version: smokeGross?.version, reason: '冒烟调整归属月' }) });
ok('客户结算调整归属月: 空月迁入保留原实际期间/金额并递增版本 (ticket 07)',
   r.body.code === 'OK' && r.body.data?.month === '2026-08' && r.body.data?.total === '106.00'
   && r.body.data?.periods?.length === 1
   && r.body.data.periods.some(p => p.attributionMonth === '2026-08'
     && p.startOn === '2026-09-01' && p.endOn === '2026-09-07' && p.version === 2
     && Array.isArray(p.history) && p.history.some(h => h.action === 'CORRECT')),
   JSON.stringify(r.body).slice(0, 200));

console.log('\n— 商务审批节点行级资格 (U07 / 权限闸口 L2): 空名单批不动、池外的本人拒且点名、配上才放行、驳回不受这道闸管 —');
// 0924-2#2「该节点原先拥有商务权限即可批 → 改为必须项目的商务负责人」+ 甲方口头②后半「项目没设商务负责人
// 也能审批, 需要强校验」。这一枪正是 U06 移交过来的: 那轮 U07 还没开工、闸口不存在, 跑出来只能是放行,
// 那是假绿不是证据。信封形状与 L1 那条轨分开: 业务失败恒 HTTP 200 + 人话 message —— 项目没配负责人 =
// STL-0013 (BIZ_APPROVE_NOBODY), 名单没含本人 = STL-0014 (行级资格); (403 AUTH-403 是「能不能点这个按钮」
// 的权限点轨, 这两条是「该不该他点」的名单轨)。
// 取档口径: 只挑「名单为空」的 pm 可见项目, 不挑别的 —— dev 库 2026-09-29 实测 12 档非删项目 biz_owners
// 全为 [], 空名单在这套库里是默认形状而不是构造物 (U06 之后项目侧已没有「经接口复原为空」的路, 所以能自然
// 复现的分支只有「现值为空」, 已被别的段改过的档不参与本例); STL-0020 闸后另加「已配计价行」(create 前置,
// 挑档与主链同口径, 只是另档)。
const blankProj = (pmT.projects || []).find(p => p.id !== myProject.id
  && (p.pricing || []).length > 0
  && !(p.bizOwners || []).length && !(p.bizOwner || ''));
let blankId = '';
if (!blankProj) {
  console.log('  NOTE 库里没有「商务负责人为空」的 pm 可见项目 —— 空名单分支跳过 (幂等重跑时上一轮已把'
    + '主链那档配上了人; 该分支由集成测试 SettleBizApproveU07Test 在夹具档上钉死)');
} else {
  r = await j(pm.cookie, 'settle/create',
    { method: 'POST', body: JSON.stringify({ ...mkCreate(), proj: blankProj.id }) });
  blankId = r.body.data?.id || '';
  ok(`底座: 在无商务负责人的 ${blankProj.id} 上发起结算申请 → 待商务审批`,
     r.body.code === 'OK' && blankId !== '', `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 160)}`);
  r = await j(biz.cookie, 'settle/pass', { method: 'POST', body: JSON.stringify({ id: blankId }) });
  ok('无商务负责人的项目 → 商务审批被拦, 文案逐字是甲方那句指路 (不是「参数校验失败」也不是「无权访问」)',
     r.status === 200 && r.body.code === 'STL-0013'
     && r.body.message === '这个项目还没有商务负责人 —— 先去项目详情补一位再审批',
     `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 200)}`);
  // 商务角色自 V328 起持 settle.reject 点, 且驳回不受行级资格管 (驳回=退回发起人不是批准):
  // 一张「没人能批」的单若连退回发起人都不许, 就只能等 admin 手工救 —— 行级资格只咬「往前推」那一步。
  r = await j(biz.cookie, 'settle/reject',
    { method: 'POST', body: JSON.stringify({ id: blankId, note: '冒烟: 没人可批先退回' }) });
  row = ((await tables(pm.cookie)).settleApplies || []).find(x => x.id === blankId);
  ok('同一格的驳回不受这道闸管 (退回发起人不是批准) → 已回退 · 只多出驳回那一条留痕',
     r.body.code === 'OK' && row?.state === '已回退' && (row?.steps || []).length === 2,
     `HTTP ${r.status} ${JSON.stringify({ code: r.body.code, state: row?.state,
       steps: (row?.steps || []).length }).slice(0, 160)}`);
}

// 名单那一半另挑一档项目 + 用 admin 发起与维护, 不复用主链那档 (myProject)。两个理由:
// ① U04/U06 两段都在 myProject 上做「段首快照 → 段末把名单存回快照」的自清理, 而 U06 之后「回不去空」是
//    名单组的既定语义 —— 本段留在同一档上的多位名单会被它们快照成「原值」, 复原时那位又不在它们自配的
//    客户池里, 于是被 U06 的子集判据拒掉 (真库链首跑实测: 两段各判红一格)。各段各挑各的档, 快照互不踩。
// ② STL-0020 计价完整性闸挂 create: 挑「已配客户侧计价行」的档才发起得了; 闸只判 create 一次, 之后的
//    名单维护把价行重建为冒烟自造行也无碍 ⇒ 挑档面借 admin 的全量视图 (bases 含 admin, 发起/维护都过得去)。
const l2Proj = (admT.projects || []).find(p => p.id !== myProject.id
  && (p.pricing || []).length > 0 && /^\d+$/.test(String(p.customer ?? '')));
if (!l2Proj) {
  console.log('  ✗ 库里没有「主链之外 + 已配客户侧计价行 + 客户是数字 id」的档 (STL-0020 闸后 create 的前置) —— 先跑 db/reset-dev.sh');
  process.exit(1);
}
r = await j(adm.cookie, 'settle/create',
  { method: 'POST', body: JSON.stringify({ ...mkCreate(), proj: l2Proj.id }) });
const l2Id = r.body.data?.id || '';
ok(`底座: 由 admin 在 ${l2Proj.id} 上另起一张待商务审批的单 (与主链分档, 互不踩快照)`,
   r.body.code === 'OK' && l2Id !== '', `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 160)}`);
r = await j(adm.cookie, 'settle/create',
  { method: 'POST', body: JSON.stringify({ ...mkCreate(), proj: l2Proj.id }) });
const delId = r.body.data?.id || '';
r = await j(adm.cookie, 'settle/delete',
  { method: 'POST', body: JSON.stringify({ ids: [delId] }) });
ok('admin 删除非草稿申请 → /settle/delete 可用', r.body.code === 'OK' && r.body.data?.updated === 1,
   `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 160)}`);

// L2 那档项目: 先把两位商务配进所属客户 (U06 的子集判据在这里正是 L2 的前置条件 —— 客户不给人在项目侧
// 就写不进去), 再只把「不是本人」的那位写到项目上 → 功能点齐全的商务照样被拒且回话点名名单里有谁。
const chainCust = custOf(l2Proj);
const OTHER = (['周颖', '刘倩', '顾凡'].find(x => x !== bizName) || '周颖');
const chainCustBody = custBodyOf(chainCust);
const bizBody = projBodyOf(l2Proj);
r = await j(biz.cookie, 'customer/save',
  { method: 'POST', body: chainCustBody([...new Set([...(chainCust.bizOwners || []), bizName, OTHER])]) });
ok(`底座: 所属客户的商务名单含「${bizName}」与「${OTHER}」(项目侧子集判据的来源)`,
   r.body.code === 'OK', `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 160)}`);
r = await j(adm.cookie, 'project/update', { method: 'POST', body: bizBody([OTHER]) });
ok(`只把「${OTHER}」写到项目商务名单 → 保存放行 (必填闸判「有没有」, 本人不在其中不归它管)`,
   r.body.code === 'OK' && (r.body.data?.bizOwners || []).join(',') === OTHER,
   `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 200)}`);
r = await j(biz.cookie, 'settle/pass', { method: 'POST', body: JSON.stringify({ id: l2Id }) });
ok(`持 act:settle.bizApprove 但不在该项目商务名单里 → STL-0014 且点名「${bizName} 不在名单里：${OTHER}」`,
   r.body.code === 'STL-0014' && (r.body.message || '').includes(bizName)
   && (r.body.message || '').includes(OTHER),
   `实为 ${JSON.stringify(r.body).slice(0, 200)}`);
r = await j(biz.cookie, 'settle/pass', { method: 'POST', body: JSON.stringify({ id: l2Id, who: bizName }) });
ok('请求体自报 who 顶着名单里那位的名也不授予资格 (who 是门户供应商节点的业务字段, 不是身份声明)',
   r.body.code === 'STL-0014', `实为 ${JSON.stringify(r.body).slice(0, 160)}`);
row = ((await tables(adm.cookie)).settleApplies || []).find(x => x.id === l2Id);
ok('两次被拒后单子仍停在待商务审批、零新留痕',
   row?.state === '待商务审批' && (row?.steps || []).length === 1,
   JSON.stringify({ state: row?.state, steps: (row?.steps || []).length }));
r = await j(adm.cookie, 'project/update', { method: 'POST', body: bizBody([OTHER, bizName]) });
ok('把本人写进项目商务名单 → 保存放行且兼容格由首位派生 (名单只管「能不能选」不管顺序)',
   r.body.code === 'OK' && (r.body.data?.bizOwners || []).join(',') === `${OTHER},${bizName}`
   && r.body.data?.bizOwner === OTHER,
   `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 200)}`);
r = await j(biz.cookie, 'settle/pass', { method: 'POST', body: JSON.stringify({ id: l2Id }) });
ok('配上本人之后 → 同一格放行, 且留痕记的就是这个被验证过的人 (判定与落痕同一个人)',
   r.body.code === 'OK' && r.body.data?.state === '待供应商确认'
   && (r.body.data?.steps || []).slice(-1)[0]?.node === '商务审批'
   && (r.body.data?.steps || []).slice(-1)[0]?.who === bizName,
   `实为 ${JSON.stringify(r.body).slice(0, 220)}`);
// 客户侧存回原名单: 项目行上的两位此后靠「库里现值也算候选」留着 (与前端 PeoplePicker 的 withKeep 同口径),
// 客户后来撤人不许把项目判成不可维护 —— 这一条正是 U06 第 ③(b) 条与本轮 L2 的接缝。
r = await j(biz.cookie, 'customer/save',
  { method: 'POST', body: chainCustBody(chainCust.bizOwners || []) });
ok('底座复原: 客户商务名单存回原值 (客户域无必填闸, 这一组真清得空)',
   r.body.code === 'OK', `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 160)}`);
const bizOwnersNow = (((await tables(adm.cookie)).projects || []).find(x => x.id === l2Proj.id) || {})
  .bizOwners || [];
ok('客户撤人后项目名单仍是那两位 (库里现值不因上游撤人而失效, 过闸那一步就靠它)',
   bizOwnersNow.join(',') === `${OTHER},${bizName}`, JSON.stringify(bizOwnersNow));
console.log(`  NOTE 本段留在 ${l2Proj.id} 上的两位商务名单不清回 —— U06 之后「经接口复原为空」是非法载荷,`
  + ` 而本段挑的就是「主链之外」的档, 与 U04/U06 两段的名单快照互不相干; 完全复位跑 db/reset-dev.sh`);

// 节点身份闸 (D2 拍板): 一格一身份不许跨节点代按 —— 商务审批=biz; 供应商确认=该单供应商的联系人账号
// (seed 首单供应商成都云标的主联系人=张云/yunbiao, sup_contact.user_id 权威链); 总经办/财务=admin
// (admin 基线豁免身份闸, 留痕仍记实际操作人)。pm 只有 settle.apply, 调 pass 被写闸 403 (负断言在后)。
const supAcct = await login('yunbiao', PASS_);
const CHAIN = [
  ['待供应商确认', biz],
  ['待总经办审批', supAcct],
  ['待财务审批', adm],
  ['已结算', adm]];
for (const [state, who] of CHAIN) {
  r = await j(who.cookie, 'settle/pass', { method: 'POST', body: JSON.stringify({ id }) });
  row = ((await tables(pm.cookie)).settleApplies || []).find(x => x.id === id);
  ok(`pass 推进 → ${state}`, r.body.code === 'OK' && row?.state === state,
     `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 120)}`);
}
ok('终态留痕 5 步 (PM 提交 + 四节点)',
   (row?.steps || []).length === 5, `实有 ${(row?.steps || []).length}`);

console.log('\n— 实际审批人的账号 (U08 / 0924-2#4): 每步同时落显示名与账号、账号只认会话主体、历史行不回填 —');
// 甲方要「姓名 + 账号」两样都看得见。账号不是新列 —— 库里本来就是 created_by (建表时就有, 写入时由
// 会话填充), 读侧 JOIN sys_user.username 现拼 ⇒ 零 migration。正因为账号取自会话而不是请求体,
// 「点按钮的人」与「留痕记的账号」必然是同一个人: who 顶着别人的名只改显示名, 改不了账号。
const stepPairs = (row?.steps || []).map(s => `${s.node}=${s.who}/${s.acct}`).join(' · ');
ok('主链五步都有 acct 键且 = 推进那一格的身份账号 (PM 提交=zhaoyifan · 商务=linchuan ·'
   + ' 供应商=yunbiao · 总经办/财务=admin)',
   (row?.steps || []).length === 5 && (row?.steps || []).every(s => 'acct' in s)
   && row.steps[0].acct === pm.me.username
   && row.steps[1].acct === biz.me.username
   && row.steps[2].acct === supAcct.me.username
   && row.steps.slice(3).every(s => s.acct === adm.me.username), stepPairs);
const legacyApply = (finT.settleApplies || []).find(x => x.id === 'SA-2607-001');
ok('历史演示档每一步的 acct 是空串 (前端显「—」) —— 不回填不猜人, 也不拿 created_by 现成的 1 冒充',
   !!legacyApply && (legacyApply.steps || []).length > 0
   && (legacyApply.steps || []).every(s => 'acct' in s && (s.acct || '') === ''),
   JSON.stringify((legacyApply?.steps || []).slice(0, 2)).slice(0, 200));
const legacyBill = (finT.settleBills || []).find(x => x.id === 'SB-2607-S001');
ok('结算单链同一形状: 行上有 genAcct 键 (不叫 acct —— 那张单的 acct 早被「收款账号」占了)、留痕带 acct、历史全空串',
   !!legacyBill && 'genAcct' in legacyBill && (legacyBill.genAcct || '') === ''
   && (legacyBill.logs || []).every(l => 'acct' in l && (l.acct || '') === ''),
   JSON.stringify({ genAcct: legacyBill?.genAcct, genBy: legacyBill?.genBy,
     logs: (legacyBill?.logs || []).length }).slice(0, 200));
const billExport = await fetch(B + 'settle/bill-export', {
  method: 'POST',
  headers: { 'Content-Type': 'application/json', cookie: fin.cookie },
  body: JSON.stringify({ kw: legacyApply?.pm || seedRow.pm }),
  signal: AbortSignal.timeout(15000),
});
const billExportBytes = new Uint8Array(await billExport.arrayBuffer());
ok('settle/bill-export: 按关联申请发起人导出 xlsx 二进制 (PK 头)',
   billExport.status === 200 && billExportBytes[0] === 0x50 && billExportBytes[1] === 0x4b,
   `HTTP ${billExport.status} CT=${billExport.headers.get('content-type')} len=${billExportBytes.length}`);
// 供应商那一格的 who 是业务字段 (主对接人名, 契约 §2 A4 例外) —— 供应商联系人自己点格时 who 顶别人的名
// 只改显示名, 账号仍是真点按钮的那个人 (身份闸认会话, 不认自报)。这一腿正是「不许前端自报」的可观测形状。
const supArch = (admT.suppliers || []).find(x => String(x.id) === String(seedRow.sup)) || {};
const supMain = (supArch.contacts || []).find(c => c.main) || {};
if (supMain.name) {
  r = await j(supAcct.cookie, 'settle/pass',
    { method: 'POST', body: JSON.stringify({ id: l2Id, who: supMain.name }) });
  const l2Last = (((await tables(adm.cookie)).settleApplies || []).find(x => x.id === l2Id)
    ?.steps || []).slice(-1)[0] || {};
  ok(`自报 who=「${supMain.name}」代供应商点 → 显示名是被代的人、账号仍是会话主体 ${supAcct.me.username}`,
     r.body.code === 'OK' && l2Last.who === supMain.name && l2Last.acct === supAcct.me.username,
     `HTTP ${r.status} ${JSON.stringify(l2Last).slice(0, 200)}`);
} else {
  console.log('  NOTE 该供应商档案没有主对接人 —— 自报 who 这一腿由集成测试 SettleApproverAccountU08Test 钉死');
}

r = await j(biz.cookie, 'settle/pass', { method: 'POST', body: JSON.stringify({ id }) });
ok('已结算再 pass → STL-0002 (终态闸)', r.body.code === 'STL-0002', JSON.stringify(r.body).slice(0, 120));
r = await j(biz.cookie, 'settle/pass', { method: 'POST', body: JSON.stringify({ id: 'SA-0000-404' }) });
ok('pass 不存在单号 → STL-0001', r.body.code === 'STL-0001', JSON.stringify(r.body).slice(0, 120));

console.log('\n— 写闸 (OPT-B1d): 无点角色写被拒 —');
r = await j(pm.cookie, 'settle/pass', { method: 'POST', body: JSON.stringify({ id }) });
ok('pm (无审批点) 调 pass → HTTP 403 AUTH-403',
   r.status === 403 && r.body.code === 'AUTH-403', `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 120)}`);
r = await j(pm.cookie, 'settle/reject', { method: 'POST', body: JSON.stringify({ id, note: 'x' }) });
ok('pm (无驳回点) 调 reject → HTTP 403 (pm 角色无 settle.reject 点)',
   r.status === 403 && r.body.code === 'AUTH-403', `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 120)}`);

console.log('\n— 行级范围闸 (OPT-B1e): mine 角色碰不可见行 = 不存在 (STL-0001, 非 403) —');
const otherProject = (finT.projects || []).find(p => p.pm !== '赵一凡'
  && !(p.members || []).includes('赵一凡'));
r = await j(pm.cookie, 'settle/create',
  { method: 'POST', body: JSON.stringify({ ...mkCreate(), proj: otherProject.id }) });
ok('pm 往别人项目挂申请 → STL-0001 (insertAllowed)', r.body.code === 'STL-0001',
   JSON.stringify(r.body).slice(0, 120));
// 「他人项目」= 不在 pm 的 mine 可见项目集里 (按项目 id 集合判, 不看具体是谁: 冒烟自己每跑一遍都会在 pm
// 可见的项目上留下待办/已回退的申请, 按「不是主链那一档」找会下一轮就捞到自己留下的垃圾档)
const visibleProjIds = new Set((pmT.projects || []).map(p => p.id));
const otherApply = (finT.settleApplies || []).find(x => x.proj
  && !visibleProjIds.has(x.proj) && x.id);
r = await j(pm.cookie, 'settle/resubmit',
  { method: 'POST', body: JSON.stringify({ id: otherApply.id }) });
ok('pm 重提他人项目下的申请 → STL-0001 (canTouch)', r.body.code === 'STL-0001',
   `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 120)}`);

console.log('\n— 驳回回发起人 → 重提重走 (商务/财务均持驳回点, 本段用财务周敏) —');
r = await j(pm.cookie, 'settle/create', { method: 'POST', body: JSON.stringify(mkCreate()) });
const id2 = r.body.data?.id;
r = await j(fin.cookie, 'settle/reject', { method: 'POST', body: JSON.stringify({ id: id2, note: '' }) });
ok('驳回空意见 → STL-0003 (意见必填)', r.body.code === 'STL-0003', JSON.stringify(r.body).slice(0, 120));
r = await j(fin.cookie, 'settle/reject', { method: 'POST', body: JSON.stringify({ id: id2, note: '冒烟驳回' }) });
row = ((await tables(pm.cookie)).settleApplies || []).find(x => x.id === id2);
ok('驳回带意见 → 已回退 · ver=2', r.body.code === 'OK' && row?.state === '已回退' && row?.ver === 2,
   JSON.stringify(r.body).slice(0, 120));
r = await j(pm.cookie, 'settle/resubmit', { method: 'POST', body: JSON.stringify({ id: id2 }) });
row = ((await tables(pm.cookie)).settleApplies || []).find(x => x.id === id2);
ok('resubmit → 待商务审批 (ver 保持 2)', r.body.code === 'OK' && row?.state === '待商务审批' && row?.ver === 2,
   JSON.stringify(r.body).slice(0, 120));

console.log('\n— 审批历史补录闸 (V277 企微试点): 写闸点仅 admin 基线 —');
// 只登记权限闸: happy path 由试点真数据在槽 1 手工档验证 (补录会按原时间落单, 不在冒烟里造历史单)
r = await j(pm.cookie, 'approval/form/backfill', { method: 'POST',
  body: JSON.stringify({ formType: 12, applicantUserId: '1', applyTime: '2026-01-01T09:00',
    importBatch: 'smoke-gate' }) });
ok('非 admin 补录 → 403 fail-closed', r.status === 403 && r.body.code === 'AUTH-403',
   JSON.stringify(r.body).slice(0, 160));

console.log('\n— 审批全局列表 (管理员视角): /approval/mine?all=true —');
r = await j(adm.cookie, 'approval/mine?all=true&size=1');
ok('admin 全部人员列表 → OK', r.body.code === 'OK', JSON.stringify(r.body).slice(0, 160));
r = await j(pm.cookie, 'approval/mine?all=true&size=1');
ok('非 admin 全部人员列表 → APR-1147', r.body.code === 'APR-1147',
   JSON.stringify(r.body).slice(0, 160));

console.log('\n— 催促看板 (F85): 渠道与说明按弹窗原值落库回读 —');
r = await j(fin.cookie, 'settle/urge-pm', { method: 'POST',
  body: JSON.stringify({ pm: '赵一凡', month: '2026-10',
    channels: ['站内消息', '企业微信'], note: '冒烟催促' }) });
ok('urge-pm 带渠道+说明 → 回读同值',
   r.body.code === 'OK' && r.body.data?.note === '冒烟催促'
   && (r.body.data?.channels || []).join(',') === '站内消息,企业微信',
   JSON.stringify(r.body).slice(0, 200));
r = await j(fin.cookie, 'settle/urge-pm', { method: 'POST',
  body: JSON.stringify({ pm: '赵一凡', month: '2026-10' }) });
ok('不带渠道 → 兜底 站内消息',
   r.body.code === 'OK' && (r.body.data?.channels || []).join(',') === '站内消息',
   JSON.stringify(r.body).slice(0, 200));

console.log('\n— 供应商信息变更 → 定向通知商务 (U02, 甲方口头①) —');
// 本段登记的不是新端点, 是 /supplier/change-submit 新增的**写副作用**: 同一事务内给商务总监投一条定向
// sys_message (零 migration —— V6 起 receiver_id 本就每人一行)。断言只看得到「商务视角读得到这条」,
// 正是甲方要的: 不用点进供应商主页翻「信息变更」页签也能知道谁提了变更。
const supAcc = await login('sunyi', PASS_);   // 通过联系人绑定供应商 S-0005
const bizdir = await login('bizdir', PASS_);   // 李强 (seed role 7 商务总监 → role_key bdirector, 投递收件人)
const bizT = await tables(bizdir.cookie);
const PROFILE_KEYS = ['name', 'type', 'cat', 'overseas', 'legal', 'regAddr', 'addrDetail', 'capital',
  'foundedAt', 'firstCoop', 'lastRevenue', 'revShare', 'people', 'usci', 'licenseExp', 'special',
  'taxRate', 'agreement', 'credit', 'legalIdNo', 'idType', 'idExp', 'creditExp'];
const supRow = (bizT.suppliers || []).find(x => x.id === 'S-0005');
if (!supRow) {
  console.log('  ✗ seed 里没有满足变更校验的供应商档案 —— 先跑 db/reset-dev.sh');
  process.exit(1);
}
const newAgreementNo = `SMOKE-${Date.now()}`;
const profile = {
  id: supRow.id,
  contacts: supRow.contacts,
  accounts: supRow.accounts,
  agreements: [
    ...(supRow.agreements || []),
    { agreementNo: newAgreementNo, signedOn: '2025-01-01', remark: '冒烟', def: false },
  ],
};
for (const k of PROFILE_KEYS) profile[k] = supRow[k];
r = await j(supAcc.cookie, 'supplier/change-submit', { method: 'POST', body: JSON.stringify(profile) });
const newest = (r.body.data?.changeReqs || [])[0];
ok('供应商提交变更 → 新变更单「待商务确认」置顶',
   r.body.code === 'OK' && newest?.state === '待商务确认',
   `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 160)}`);
ok('待确认协议出现在工单差异，档案仍使用已生效协议',
   JSON.stringify(newest?.fields || []).includes(newAgreementNo)
   && !r.body.data?.agreements?.some(a => a.agreementNo === newAgreementNo));
const got = ((await tables(bizdir.cookie)).messages || [])
  .find(m => m.link === `/supplier/${supRow.id}?tab=change`);
ok('商务总监收件箱出现定向消息 (深链到「信息变更」页签)', !!got, JSON.stringify(got || {}).slice(0, 200));
ok('正文含档案名 + 变更单号 + 字段数 (甲方要「不点进主页就知道是谁改了什么」)',
   !!got && got.body.includes(supRow.name) && got.body.includes(newest?.id || '')
   && /个字段），等你确认/.test(got.body || ''), JSON.stringify(got || {}).slice(0, 200));

console.log('\n— 计价区间写闸 (U03 / L1): 项目负责人补 act:project.price 后可写, 无点角色仍 403 —');
// 甲方口头需求③「维护计价区间的权限给了项目负责人还是不生效」根因是数据不是代码: policy 三条端点要
// project.price 且 bases=["admin"], 而 role 3 载体独缺这一枚点。seed 管新库、V33 的数据值 UPDATE 管
// 既有 dev 库 —— 本段读的就是那条 UPDATE 在活实例上的效果 (涉权限行验收固定真库链; mock 轨无后端无
// RoleView, 恒放行, 不算验收)。删掉自己加的那一档 = 冒烟自清理, 不脏演示数据。
const finNoPrice = await login('zhoumin', PASS_);   // 财务 role 5: 有 page:project, 独缺计价点 (对照)
const priced = (() => {
  for (const p of (pmT.projects || [])) {
    for (const q of (p.parties || [])) {
      const it = (q.items || []).find(x => (x.ranges || []).length);
      if (it) return { proj: p.id, sup: q.sup, item: it };
    }
  }
  return null;
})();
const combo = priced ? { type: priced.item.type, unit: priced.item.unit, stage: priced.item.stage } : {};
/** 种子档普遍到 2099-12-31, 随手挑的未来月必判交 (PRJ-0004) —— 新档一律接在现有最末档之后 */
const dayAfter = (s) => {
  const [y, m, d] = s.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, d + 1)).toISOString().slice(0, 10);
};
const SPAN = priced ? (() => {
  const last = priced.item.ranges.reduce((x, g) => (g.to > x ? g.to : x), '');
  const from = dayAfter(last);
  return { from, to: `${Number(from.slice(0, 4)) + 1}-${from.slice(5)}` };
})() : { from: '2031-01-01', to: '2032-01-01' };
const rangeBody = (ap, idx) => JSON.stringify({
  id: priced?.proj ?? 'PR-不存在', sup: priced?.sup ?? 'S-0001', combo,
  range: { ap, ar: null, from: SPAN.from, to: SPAN.to, note: 'U03 冒烟' },
  ...(idx == null ? {} : { idx }),
});
/** 重读该条目现有区间 (pm 视角, 判 idx 与复原都用它) */
const itemRanges = async () => {
  const p = ((await tables(pm.cookie)).projects || []).find(x => x.id === priced.proj);
  const it = ((p?.parties || []).find(x => x.sup === priced.sup)?.items || [])
    .find(x => x.type === priced.item.type && x.unit === priced.item.unit
      && (x.stage || '') === (priced.item.stage || ''));
  return it?.ranges || [];
};
const idxOfSpan = (rs) => rs.findIndex(g => g.from === SPAN.from);
if (!priced) {
  const probe = await j(pm.cookie, 'project/range-save', { method: 'POST', body: rangeBody(0.77) });
  ok('pm 调计价写端点不再是 403 (库里没有带区间的价格条目, 只判闸口分流)',
     probe.status !== 403, `HTTP ${probe.status} ${JSON.stringify(probe.body).slice(0, 120)}`);
} else {
  const before = (await itemRanges()).length;
  r = await j(pm.cookie, 'project/range-save', { method: 'POST', body: rangeBody(0.77) });
  ok('pm 新增价格区间 → HTTP 200 code=OK (补点前恒 403 AUTH-403)',
     r.status === 200 && r.body.code === 'OK', `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 160)}`);
  const idx = idxOfSpan(await itemRanges());
  r = await j(pm.cookie, 'project/range-save', { method: 'POST', body: rangeBody(0.88, idx) });
  const edited = (await itemRanges())[idx];
  ok('pm 编辑该区间 → code=OK 且回读为新价', r.status === 200 && r.body.code === 'OK'
     && edited?.ap === '0.88' && idx >= 0, JSON.stringify(edited));
  r = await j(pm.cookie, 'project/range-del', { method: 'POST',
    body: JSON.stringify({ id: priced.proj, sup: priced.sup, combo, idx }) });
  const after = await itemRanges();
  ok('pm 删除该区间 → code=OK 且条目回到原有档数 (冒烟自清理, 不脏演示档)',
     r.status === 200 && r.body.code === 'OK' && after.length === before && idxOfSpan(after) < 0,
     `实有 ${after.length} 档 / 原有 ${before} 档`);
}
r = await j(finNoPrice.cookie, 'project/range-save', { method: 'POST', body: rangeBody(0.77) });
ok('对照: 财务 (有 page:project 无计价点) 调 range-save → HTTP 403 AUTH-403',
   r.status === 403 && r.body.code === 'AUTH-403', `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 120)}`);
// 移除供应商挂载 (ADR-0014): 冒烟只探路由+原因必填校验, 不删演示档; 实际成功路径由集成测试覆盖
r = await j(pm.cookie, 'project/party-remove', { method: 'POST',
  body: JSON.stringify({ id: priced?.proj ?? myProject.id, sup: priced?.sup ?? 'S-0001', reason: ' ' }) });
ok('pm 调移除供应商端点 → code=PRJ-0081 (原因必填)',
   r.status === 200 && r.body.code === 'PRJ-0081', `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 160)}`);
r = await j(finNoPrice.cookie, 'project/party-remove', { method: 'POST',
  body: JSON.stringify({ id: priced?.proj ?? myProject.id, sup: priced?.sup ?? 'S-0001', reason: '冒烟' }) });
ok('对照: 财务无计价点调 party-remove → HTTP 403 AUTH-403',
   r.status === 403 && r.body.code === 'AUTH-403', `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 120)}`);

console.log('\n— 客户商务负责人两列落库回读 (U05 / V33 段②): 数组进数组出、兼容单值由首位派生 —');
// 本段登记的也不是新端点, 是 /api/customer/save 与客户读行新增的**两列**: cus_customer.biz_owners
// (逗号串, 读侧拆回数组) + biz_owner (服务端按 bizOwners[0] 回写的兼容格)。报文刻意不带 contact/phone 两键
// —— 那正是前端 saveCustomer 的真实 wire 形状 (0924-01 把「对接人/联系电话」从表单摘掉了)。两列已不在读包
// (B9b 行包拆分砍除零消费键, 观测面移除), 「键缺省=不改」由报文形状本身与集成测试守护, 本段不再断言。
// 改完把原名单存回去 = 冒烟自清理。
const custT = await tables(biz.cookie);   // linchuan 商务 (role 2 持 act:customer.edit)
const cust = (custT.customers || [])[0];
if (!cust) {
  console.log('  ✗ 结算申请读端点为空 —— 目标库未灌 seed, 先跑 db/reset-dev.sh');
  process.exit(1);
}
// 前端 CustomerDrawer 的载荷形状: 除 id 与名单外就这些键, bizOwner 那一格前端也在发 (必须被服务端无视)。
// industry 两向不对称是既有契约 (§1 读出逗号串 / §2 写入数组), 照前端 rowToCustomer→saveCustomer 同款拆分
const ownersBody = (list) => JSON.stringify({
  id: cust.id, code: cust.code, name: cust.name, short: cust.short || '',
  industry: String(cust.industry || '').split(',').filter(Boolean),
  bizOwners: list, bizOwner: '冒名的人',
  status: cust.status, note: cust.note || '', invoices: cust.invoices || [] });
const custRow = async () => ((await tables(biz.cookie)).customers || []).find(x => x.id === cust.id);
r = await j(biz.cookie, 'customer/save', { method: 'POST', body: ownersBody(['林川', '周颖']) });
const saved = r.body.data || {};
ok('保存名单 → code=OK 且回读为数组 ["林川","周颖"] (库里逗号串、读侧拆回)',
   r.status === 200 && r.body.code === 'OK' && (saved.bizOwners || []).join(',') === '林川,周颖',
   `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 200)}`);
ok('兼容格 bizOwner 恒由首位派生, 客户端发来的值不算数 (两套真相不许并存)',
   saved.bizOwner === '林川', `实为 ${JSON.stringify(saved.bizOwner)}`);
const afterSave = await custRow();
ok('读端点读链同一形状 (与写端点返回体共用 toRow, 不许各说各话)',
   (afterSave?.bizOwners || []).join(',') === '林川,周颖' && afterSave?.bizOwner === '林川',
   JSON.stringify(afterSave?.bizOwners));
r = await j(biz.cookie, 'customer/save', { method: 'POST', body: ownersBody(cust.bizOwners || []) });
const restored = await custRow();
ok('存回原名单 → 回到原有形态且仍回数组不是 null (冒烟自清理, MP NOT_NULL 静默跳过不许复发)',
   r.body.code === 'OK' && Array.isArray(restored?.bizOwners)
   && restored.bizOwners.join(',') === (cust.bizOwners || []).join(','),
   JSON.stringify(restored?.bizOwners));

console.log('\n— 项目三组多人落库回读 (U04 / V33 段①): 数组进数组出、单值由首位派生、键缺省=保持现值、空数组=真清空 —');
// 本段登记的同样不是新端点, 是 /api/project/update 与 bootstrap 项目行新增的**四列**:
// prj_project.pms / biz_owners / biz_owner (兼容单值) / assistants (V33 段①; 存量 biz_owners 由段③-1
// 从所属客户首位回填)。报文照前端 ProjEditDrawer→baseBody 的真实 wire 形状 (含前端也在发的 bizOwner 一格,
// 必须被服务端按 bizOwners[0] 覆掉)。方向与 U05 客户域一致但**默认相反的一组也在这里钉住**: 三组名单键缺省 =
// 这次不改 (保持库里现值; 维护抽屉之外的老报文只认单值, 不许被顺手抹成空), 显式发 [] 才叫清空。
// 选档口径: 只挑「无客户侧计价行」的项目 —— update 会整批重建 pricing, 带价行的档做本段等于拿冒烟赌价格历史。
// 末了要求所属客户可解析: U06 必填强校验上线后, 商务负责人必须落进该客户的 biz_owners, 没客户就写不了名单。
const projT = await tables(pm.cookie);   // 赵一凡 项目负责人 (role 3, scope=mine: 读链只回他范围内的档)
const proj = (projT.projects || []).find(x => (x.pricing || []).length === 0 && (x.pm || '') !== ''
  && /^\d+$/.test(String(x.customer ?? '')));
if (!proj) {
  console.log('  ✗ pm 可见项目里没有「无计价行 + 有负责人 + 客户是数字 id」的档 —— 先跑 db/reset-dev.sh');
  process.exit(1);
}
// 备选人名取库里现成的 (别处项目上的负责人/成员), 一个都挑不出才用哨兵: 名单是自由文本、不校验账号存在
const spare = [];
for (const p of (projT.projects || [])) {
  for (const n of [p.pm, ...(p.pms || []), ...(p.members || [])]) {
    if (n && n !== proj.pm && !spare.includes(n)) spare.push(n);
  }
}
// 备选人名取库里现成的 (别处项目上的负责人/成员), 一个都挑不出才用哨兵: 负责人一组的落库列是自由文本。
// 商务负责人那一组挑不出时用 seed 里的真商务账号 —— U06 起它必须先进所属客户的名单, 名字要像在档的人。
const P2 = spare[0] || '冒烟备选乙';
const B1 = spare[1] || '林川';
// 项目助理那一组的候选不是自由文本 (U06 第 ③ 条: 只认 role_key 'pa' 的启用有名账号), 判据源只有
// /api/sysadmin/users (非 admin 恒 403 = U03 记过的既有噪声), 所以取真账号而不是自造一个名字。
let A1 = '';
let admErr = '';
try {
  const adm = await login('admin', PASS_);
  const users = (await j(adm.cookie, 'sysadmin/users')).body.data?.users || [];
  A1 = users.filter(x => x.type === 'internal' && x.enabled && x.role === 'pa'
    && String(x.displayName || '').trim()).map(x => x.displayName.trim())[0] || '';
} catch (e) { admErr = String(e?.message || e); }
ok('底座: 库里有「启用 + 有显示名」的项目助理账号当候选 (U06 第 ③ 条的正例源)',
   !!A1, admErr || 'pa 角色下没有有名账号 —— 甲方口径下这一组本就没有合法候选');

// U06 之后本段不再是「随便写名单」: 商务负责人必须落在所属客户的 biz_owners 里, 所以先经 /api/customer/save
// 给该客户临时补一位 (客户域没有必填闸, 那一组可以真复原回原值), 项目这边才写得了名单。
const projCustT = await tables(biz.cookie);
const projCust = (projCustT.customers || []).find(x => String(x.id) === String(proj.customer));
if (!projCust) {
  console.log('  ✗ 项目的所属客户不在商务可见客户表里 —— 先跑 db/reset-dev.sh');
  process.exit(1);
}
// U05 段同款载荷; 不带 contact/phone 两键 = 这次不动对接人 (键缺省保持现值)
const custOwnersBody = (list) => JSON.stringify({
  id: projCust.id, code: projCust.code, name: projCust.name, short: projCust.short || '',
  industry: String(projCust.industry || '').split(',').filter(Boolean),
  bizOwners: list, bizOwner: '', status: projCust.status, note: projCust.note || '',
  invoices: projCust.invoices || [] });
r = await j(biz.cookie, 'customer/save', { method: 'POST', body: custOwnersBody([B1]) });
ok(`底座: 给所属客户补一位商务负责人「${B1}」(项目侧子集判据的来源)`,
   r.body.code === 'OK', `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 160)}`);

/** 前端 baseBody 同款键集: pm 恒 = pms 首位, bizOwner 恒 = bizOwners 首位, 两格单值前端照发 */
const peopleBody = (pms, bizOwners, assistants, withKeys = true) => JSON.stringify({
  id: proj.id, name: proj.name, customer: proj.customer, pm: pms[0] ?? '',
  started: proj.started, deadline: proj.deadline, accuracy: proj.accuracy,
  insiders: proj.insiders, members: proj.members || [],
  tags: [...(proj.tags || [])], stages: [...(proj.stages || [])], pricing: [],
  ...(withKeys ? { pms, bizOwners, bizOwner: '冒名的人', assistants } : {}) });
const projRow = async () => ((await tables(pm.cookie)).projects || []).find(x => x.id === proj.id);
const newestLog = (row) => (row?.logs || []).at(-1) || {};

const wantPms = [proj.pm, P2];
r = await j(pm.cookie, 'project/update', { method: 'POST', body: peopleBody(wantPms, [B1], [A1]) });
const savedP = r.body.data || {};
ok('维护三组名单 → code=OK 且 pms/bizOwners/assistants 都回数组 (库里 JSONB、读侧拆回)',
   r.status === 200 && r.body.code === 'OK'
   && (savedP.pms || []).join(',') === wantPms.join(',')
   && (savedP.bizOwners || []).join(',') === B1 && (savedP.assistants || []).join(',') === A1,
   `HTTP ${r.status} ${JSON.stringify({ pms: savedP.pms, bizOwners: savedP.bizOwners,
     assistants: savedP.assistants }).slice(0, 200)}`);
ok('单值兼容格恒由首位派生 (pm 取 pms 首位、biz_owner 取 bizOwners 首位), 客户端发的 bizOwner 不算数',
   savedP.pm === proj.pm && savedP.bizOwner === B1,
   `实为 pm=「${savedP.pm}」/ bizOwner=「${savedP.bizOwner}」`);
const afterPeople = await projRow();
ok('读端点读链同一形状 (与写端点返回体共用 assemble, 不许各说各话)',
   (afterPeople?.pms || []).join(',') === wantPms.join(',')
   && (afterPeople?.assistants || []).join(',') === A1,
   JSON.stringify(afterPeople?.pms));
// 留痕的口径是「动了哪组出哪组标签, 一字未改的组不出一条」—— 断言必须按写之前的现值算, 不能写死三组全出:
// U06 的必填闸让本段末尾没法把商务负责人复原成空数组, 于是第二次重跑时那一组「现值 = 这次要写的值」,
// 正确的行为正是少出那一条标签 (假留痕比缺标签严重)。
const eff = (list, single) => (list || []).length ? list : (single ? [single] : []);
const changed = (before, after) => (before || []).join(',') !== (after || []).join(',');
const wantLabels = [['项目经理', eff(proj.pms, proj.pm), wantPms],
  ['商务负责人', eff(proj.bizOwners, proj.bizOwner), [B1]],
  ['项目助理', eff(proj.assistants, ''), [A1]]].filter(([, b, a]) => changed(b, a));
ok(`留痕按组出标签 (本次真改动的 ${wantLabels.map(x => x[0]).join('/')} 各出一条「原值 → 新值」,`
  + ` 没动的组不出一条; 前端 projectChanges 同口径)`,
   newestLog(savedP).act === '维护项目信息'
   && wantLabels.every(k => (newestLog(savedP).detail || '').includes(k[0]))
   && ['项目经理', '商务负责人', '项目助理'].filter(x => !wantLabels.some(y => y[0] === x))
     .every(k => !(newestLog(savedP).detail || '').includes(k)),
   JSON.stringify(newestLog(savedP)));

r = await j(pm.cookie, 'project/update', { method: 'POST',
  body: peopleBody(wantPms, [B1], [A1], false) });
const kept = r.body.data || {};
ok('报文不带三组名单键 → 现值留在行上 (键缺省 = 这次不改, 老报文不许顺手抹空)',
   r.body.code === 'OK' && (kept.pms || []).join(',') === wantPms.join(',')
   && (kept.bizOwners || []).join(',') === B1 && (kept.assistants || []).join(',') === A1,
   JSON.stringify({ pms: kept.pms, bizOwners: kept.bizOwners, assistants: kept.assistants }));

// 清空只剩 assistants 一组可演示: 必填强校验 (U06) 之后 商务负责人 发 [] 就是非法载荷, pms 发 [] 还会连带
// 把 pm 落成空串、把项目从负责人名下摘走 (本账号随即掉出 mine 范围, 连自清理都做不了)。两组的「空数组=真清空」
// 纯函数语义由集成测试在夹具账号上钉, 端点层面的「空名单被拒」归本文件末尾的 U06 段。
r = await j(pm.cookie, 'project/update', { method: 'POST', body: peopleBody(wantPms, [B1], []) });
const cleared = r.body.data || {};
ok('显式发空数组 → 项目助理真清空且回数组不是 null (MP NOT_NULL 静默跳过不许复发)',
   r.body.code === 'OK' && Array.isArray(cleared.assistants) && cleared.assistants.length === 0,
   JSON.stringify(cleared.assistants));
ok('同一次载荷里的商务负责人名单不受影响 (每组各判各的, 键带了才写) 且兼容格仍由首位派生',
   (cleared.bizOwners || []).join(',') === B1 && cleared.bizOwner === B1,
   JSON.stringify({ bizOwners: cleared.bizOwners, bizOwner: cleared.bizOwner }));

// 自清理: 老行 (pms 空数组 + pm 单值) 的「原有形态」就是「负责人那一个人」, 存回等价单元组而不是 [] ——
// 发 [] 会把 pm 落空串并把档从负责人名下摘走, 那不是复原而是破坏。
const back = (proj.pms || []).length ? proj.pms : [proj.pm];
// 商务负责人这组 U06 起没有「经接口复原为空」的路 (空数组 = 非法载荷): 原本没有名单的演示档就此留下一位,
// 段末 NOTE 说明, 完全复位跑 db/reset-dev.sh。存的必须是 **B1 本人**而不是段首快照: 快照里那位 (U07 的 L2
// 段会在别的档上留人, 也可能在同一档的历史里留人) 此刻既不在本段自配的客户池里、也不在行上现值里, 发回去
// 会被 U06 的子集判据当场拒掉 —— 那不是复原, 是把复原断言绑在上一段留下的脏数据上。
const backBiz = [B1];
r = await j(pm.cookie, 'project/update', { method: 'POST',
  body: peopleBody(back, backBiz, proj.assistants || []) });
const restoredP = await projRow();
ok('存回原名单 → 回到原有形态、pm 归属仍在原负责人名下 (冒烟自清理)',
   r.body.code === 'OK' && (restoredP?.pms || []).join(',') === back.join(',')
   && restoredP?.pm === proj.pm
   && (restoredP?.bizOwners || []).join(',') === backBiz.join(',')
   && (restoredP?.assistants || []).join(',') === (proj.assistants || []).join(','),
   JSON.stringify({ pms: restoredP?.pms, pm: restoredP?.pm }));

const filled = (projT.projects || []).filter(x => (x.bizOwners || []).length);
ok('段③-1 回填与写链同一派生口径: 凡 bizOwners 非空的可见项目, biz_owner 必等于首位'
   + (filled.length ? '' : ' (本库暂无回填命中的档, 只验空集不报错)'),
   filled.every(x => x.bizOwner === x.bizOwners[0]),
   JSON.stringify(filled.map(x => ({ id: x.id, o: x.bizOwners, s: x.bizOwner })).slice(0, 3)));

console.log('\n— 三组名单的必填强校验 (U06 / 0924-01#10·#11 + 0925-01#2): 空名单拒、池外的人拒、回话说清去哪儿补 —');
// 本段登记的不是新端点, 是 /api/project/create 与 /update 上新挂的一道服务端闸 —— 甲方第 ④ 条点名
// 「后端 save 侧同校验, 不能只前端拦」: 前端两个表单 (ProjNewModal / ProjEditDrawer) 的候选过滤早就按同一
// 口径出候选, 但候选过滤不是闸, 直发报文就绕过去了。信封形状: 业务失败恒 HTTP 200 + code=PRJ-0016..0020 分族 +
// message 人话 (表单的 err 行直接回显), 与权限那一条 403 AUTH-403 是分开的两条轨。
// 两处判据池子由上面的底座提供: 商务负责人 ← 所属客户 biz_owners, 项目助理 ← role_key 'pa' 的启用有名账号。
const OUT = '随手指的人';      // 不在客户名单里, 也不在行上 → 必须被拒
const NOT_PA = '冒烟不是助理账号';   // 不在 pa 名单里 → 必须被拒
const m = (b) => b.message || '';
const maintLogs = async () => ((await projRow()).logs || [])
  .filter(l => l.act === '维护项目信息').length;

r = await j(pm.cookie, 'project/update', { method: 'POST', body: peopleBody([], [B1], []) });
ok('负责人发空数组 → PRJ-0016「项目负责人必填，至少选一位」(甲方要的那句人话, 不是「参数校验失败」)',
   r.status === 200 && r.body.code === 'PRJ-0016' && m(r.body) === '项目负责人必填，至少选一位',
   `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 160)}`);

r = await j(pm.cookie, 'project/update', { method: 'POST', body: peopleBody(back, [], []) });
ok('商务负责人发空数组 → 拒 (甲方第 ⑤ 条「为空不许保存」): 端点层面从此没有「抹空商务名单」这条路',
   r.body.code === 'PRJ-0017' && m(r.body) === '商务负责人必填，至少选一位',
   `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 160)}`);

r = await j(pm.cookie, 'project/update', { method: 'POST', body: peopleBody(back, [B1, OUT], []) });
ok('商务负责人指到客户名单外 → 拒且点名是哪个人',
   r.body.code === 'PRJ-0019' && m(r.body).includes(OUT) && m(r.body).includes('不在候选名单里'),
   m(r.body));

r = await j(pm.cookie, 'project/update', { method: 'POST', body: peopleBody(back, [B1], [NOT_PA]) });
ok('项目助理指到 pa 角色外 → 拒且文案给的是「项目助理角色的启用账号」',
   r.body.code === 'PRJ-0020' && m(r.body).includes(NOT_PA) && m(r.body).includes('项目助理'),
   m(r.body));
r = await j(pm.cookie, 'project/update', { method: 'POST', body: peopleBody(back, [B1], []) });
ok('项目助理非必填: 空数组就是「这次不选助理」, 放行 (只有必填的两组拦得住保存)',
   r.body.code === 'OK', `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 160)}`);

// 客户保存必须带商务负责人 (CUS-0011): 空名单不是合法入参 → 客户名单保持已配, 新面孔照旧拒、存量现值照常放行
r = await j(biz.cookie, 'customer/save', { method: 'POST', body: custOwnersBody([]) });
ok('客户保存空商务负责人 → CUS-0011 (商务负责人必填，至少选一位)',
   r.body.code === 'CUS-0011', `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 160)}`);
r = await j(pm.cookie, 'project/update', { method: 'POST', body: peopleBody(back, [OUT], []) });
ok('客户名单仍为已配状态 → 池外人照样拒 (PRJ-0019)',
   r.body.code === 'PRJ-0019' && m(r.body).includes(OUT), m(r.body));
r = await j(pm.cookie, 'project/update', { method: 'POST', body: peopleBody(back, [B1], []) });
ok('存量现值也算候选 (前端 PeoplePicker 的 withKeep 同口径): 原样保存放行',
   r.body.code === 'OK', `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 160)}`);
r = await j(biz.cookie, 'customer/save', { method: 'POST', body: custOwnersBody([B1, '周颖']) });
r = await j(pm.cookie, 'project/update', { method: 'POST', body: peopleBody(back, [B1, '周颖'], []) });
ok('客户名单补齐后池内两人放行 (判据确实是那张名单, 不是一刀切禁写)',
   r.body.code === 'OK' && (r.body.data?.bizOwners || []).join(',') === `${B1},周颖`,
   `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 160)}`);
// 收尾: 名单存回本段开头那一位 —— 必填组「回不去空」是 U06 的口径本身, 能回的是「非空的原值」
r = await j(pm.cookie, 'project/update', { method: 'POST', body: peopleBody(back, backBiz, []) });
ok('收尾存回 → code=OK 且名单回到本段开始的那一位 (同一判据两次都认, 不是靠运气过闸)',
   r.body.code === 'OK' && (r.body.data?.bizOwners || []).join(',') === backBiz.join(','),
   `HTTP ${r.status} ${JSON.stringify(r.body.data?.bizOwners)}`);

const after = await projRow();
ok('四次被拒的载荷都没落库: 名单停在最后一次放行的形状 (本段开头那一位), 兼容格随之派生',
   (after.bizOwners || []).join(',') === backBiz.join(',')
   && after.bizOwner === B1 && (after.pms || []).join(',') === back.join(','),
   JSON.stringify({ bizOwners: after.bizOwners, bizOwner: after.bizOwner, pms: after.pms }));
const logsRightBefore = await maintLogs();
r = await j(pm.cookie, 'project/update', { method: 'POST', body: peopleBody(back, [OUT], []) });
ok('被拒的那次不补「维护项目信息」留痕 (拒判发生在写库之前, 不是写完再回滚)',
   r.body.code === 'PRJ-0019' && (await maintLogs()) === logsRightBefore,
   `留痕 ${logsRightBefore} → ${await maintLogs()}`);

// 底座复原: 客户的商务名单存回原值 (项目侧那位商务负责人回不去空 —— 见上面的 NOTE)
r = await j(biz.cookie, 'customer/save', {
  method: 'POST', body: custOwnersBody(projCust.bizOwners || []) });
const custBack = ((await tables(biz.cookie)).customers || []).find(x => x.id === projCust.id);
ok('底座复原: 所属客户的商务名单存回原值 (客户域无必填闸, 这一组真清得空)',
   r.body.code === 'OK' && (custBack?.bizOwners || []).join(',') === (projCust.bizOwners || []).join(','),
   JSON.stringify(custBack?.bizOwners));
if (!(proj.bizOwners || []).length) {
  console.log(`  NOTE 商务负责人按 U06「必填」口径无法经接口复原为空 —— ${proj.id} 保留 `
    + `"${(after.bizOwners || []).join('、')}"; 完全复位跑 db/reset-dev.sh`);
}

console.log('\n— 支出分类三读键与分类树写链 (L05): /exptree 由纯 mock 接真端点, 每步从读端点重读 —');
// 本段登记上线线 L05 新立的三读键 (expTree / expMap / costHook) 与六条写端点
// (/api/exp/tree-add · tree-rename · tree-remove · map-save · map-remove · hook-save)。
// 层级判据是 E 编码不是 parent_id —— V18 灌入孙级那一句的子查询取不到同语句刚插的父行,
// 库里电费/水费的 parent_id 是空的; 谁按 parent_id 判父子就把它们当一级节点、水电还像是末级。
// 造的桩命名为 冒烟支出档 / 冒烟子档 / 冒烟备注映射, 段末自清理; 挂点段先读现值、改完存回。
const expTree = async () => (await tables(fin.cookie)).expTree || [];
const expMaps = async () => (await tables(fin.cookie)).expMap || [];
const expHook = async () => (await tables(fin.cookie)).costHook || {};
const nodeOf = (t, id) => t.find(x => x.id === id);
const mapOf = (rows, note) => rows.find(x => x.note === note);
const t0 = await expTree();
ok('财务读端点拿到三读键 (expTree/expMap 是数组, costHook 是「挂点+留痕」复合对象)',
   Array.isArray(t0) && Array.isArray(await expMaps()) && !Array.isArray(await expHook())
   && Array.isArray((await expHook()).logs), JSON.stringify(Object.keys(await expHook())));
const treeBefore = t0.length;
const rootsBefore = t0.filter(x => !x.pid).length;
const mapsBefore = (await expMaps()).length;
ok('V18 分类树在库: 26 节点 / 6 个一级, E9「其他」标 sys',
   treeBefore === 26 && rootsBefore === 6 && nodeOf(t0, 'E9')?.sys === true,
   JSON.stringify({ n: treeBefore, roots: rootsBefore, e9: nodeOf(t0, 'E9') }));
ok('层级按 E 编码现算: 电费 pid=E3-2、水费 pid=E3-2 (parent_id 那条空的 V18 遗留不外泄)',
   nodeOf(t0, 'E3-2-1')?.pid === 'E3-2' && nodeOf(t0, 'E3-2-2')?.pid === 'E3-2',
   JSON.stringify([nodeOf(t0, 'E3-2-1'), nodeOf(t0, 'E3-2-2')]));
ok('备注映射 10 行且 node 给 E 编码 (流水左匹配吃编码) · 挂点两枚有值 (V18 seed E2-4 / E1-1)',
   mapsBefore === 10 && (await expMaps()).every(x => /^E[\d-]+$/.test(x.node || ''))
   && !!(await expHook()).settle && !!(await expHook()).salary,
   JSON.stringify({ maps: mapsBefore, hook: await expHook() }));
const hookBefore = { settle: (await expHook()).settle, salary: (await expHook()).salary };

r = await j(fin.cookie, 'exp/tree-add', { method: 'POST', body: JSON.stringify({ pid: '', name: '冒烟支出档' }) });
const newRoot = (r.body.data || []).slice(-1)[0]?.id;
ok('新增一级节点 → code=OK、E 编码由服务端发号、返回体就是新整棵树',
   r.status === 200 && r.body.code === 'OK' && /^E\d+$/.test(newRoot || ''),
   `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 140)}`);
ok('写后从读端点重读: 新节点在库里、pid 空、sys=false',
   nodeOf(await expTree(), newRoot)?.name === '冒烟支出档'
   && !nodeOf(await expTree(), newRoot)?.pid && nodeOf(await expTree(), newRoot)?.sys === false,
   JSON.stringify(nodeOf(await expTree(), newRoot)));
r = await j(fin.cookie, 'exp/tree-add', { method: 'POST', body: JSON.stringify({ pid: 'E3', name: '冒烟子档' }) });
ok('E3 下发号只算直接子级尾号 → E3-7 (孙级 E3-2-1/E3-2-2 的尾号不抢父级号)',
   r.body.code === 'OK' && nodeOf(await expTree(), 'E3-7')?.pid === 'E3'
   && nodeOf(await expTree(), 'E3-7')?.name === '冒烟子档',
   JSON.stringify(nodeOf(await expTree(), 'E3-7')));
r = await j(fin.cookie, 'exp/tree-rename', { method: 'POST', body: JSON.stringify({ id: 'E3-7', name: '冒烟子档改' }) });
ok('改名 → E 编码不变、库里名字已换 (硬刷新还看得到才算落库)',
   r.body.code === 'OK' && nodeOf(await expTree(), 'E3-7')?.name === '冒烟子档改',
   JSON.stringify(nodeOf(await expTree(), 'E3-7')));
r = await j(fin.cookie, 'exp/tree-remove', { method: 'POST', body: JSON.stringify({ id: 'E3-7' }) });
ok('删除空叶 → 该行从库里消失, 树比原来只多自造的那一级',
   r.body.code === 'OK' && !nodeOf(await expTree(), 'E3-7')
   && (await expTree()).length === treeBefore + 1,
   JSON.stringify({ n: (await expTree()).length, want: treeBefore + 1 }));
r = await j(fin.cookie, 'exp/tree-remove', { method: 'POST', body: JSON.stringify({ id: newRoot }) });
const tBack = await expTree();
ok('删掉冒烟自造的一级 → 树与本段开头逐行同 (节点数与一级数都回来, 段内自清理不靠 reset-dev.sh)',
   r.body.code === 'OK' && tBack.length === treeBefore
   && tBack.filter(x => !x.pid).length === rootsBefore,
   JSON.stringify({ n: [treeBefore, tBack.length], roots: [rootsBefore, tBack.filter(x => !x.pid).length] }));

console.log('\n— 支出分类的服务端闸 (L05): 五句删除拦截与必填查重走 envelope, 人话与前端逐字同句 —');
r = await j(fin.cookie, 'exp/tree-remove', { method: 'POST', body: JSON.stringify({ id: 'E9' }) });
ok('删系统条目 E9 → EXP-0004 且句子带节点名 (前端 expDeleteBlock 同句)',
   r.status === 200 && r.body.code === 'EXP-0004'
   && r.body.message === '「其他」是系统默认条目，不可删除、不可改名', JSON.stringify(r.body).slice(0, 160));
r = await j(fin.cookie, 'exp/tree-remove', { method: 'POST', body: JSON.stringify({ id: 'E3' }) });
ok('删有子的 E3 → EXP-0005「该节点还有子节点，只有空叶子才能删除」',
   r.body.code === 'EXP-0005' && r.body.message === '该节点还有子节点，只有空叶子才能删除',
   JSON.stringify(r.body).slice(0, 160));
r = await j(fin.cookie, 'exp/tree-remove', { method: 'POST', body: JSON.stringify({ id: 'E1-1' }) });
ok('删被映射指向的 E1-1 (工资) → EXP-0006 让人先解除映射',
   r.body.code === 'EXP-0006' && r.body.message === '已有备注映射指向该节点，先解除映射',
   JSON.stringify(r.body).slice(0, 160));
r = await j(fin.cookie, 'exp/tree-add', { method: 'POST', body: JSON.stringify({ pid: 'E1', name: '工资' }) });
ok('同层重名 → EXP-0003「同一层下已有同名节点」',
   r.body.code === 'EXP-0003' && r.body.message === '同一层下已有同名节点', JSON.stringify(r.body).slice(0, 160));
r = await j(fin.cookie, 'exp/tree-add', { method: 'POST', body: JSON.stringify({ pid: '', name: '  ' }) });
ok('名称留空 → EXP-0002「名称不能为空」', r.body.code === 'EXP-0002'
   && r.body.message === '名称不能为空', JSON.stringify(r.body).slice(0, 120));
r = await j(fin.cookie, 'exp/tree-rename', { method: 'POST', body: JSON.stringify({ id: 'E9', name: '换个名' }) });
ok('系统条目改名同样拦 EXP-0004 (前端只是把按钮标灰, 服务端才是闸), 且库里名字没动',
   r.body.code === 'EXP-0004' && nodeOf(await expTree(), 'E9')?.name === '其他',
   JSON.stringify(r.body).slice(0, 160));
r = await j(fin.cookie, 'exp/tree-remove', { method: 'POST', body: JSON.stringify({ id: 'E9999' }) });
ok('编码对不上 → EXP-0001「节点不存在」(五个拒绝分支都没落库)',
   r.body.code === 'EXP-0001' && (await expTree()).length === treeBefore,
   JSON.stringify(r.body).slice(0, 120));
r = await j(fin.cookie, 'exp/map-save', { method: 'POST', body: JSON.stringify({ id: '', note: '冒烟幽灵映射', node: 'E3' }) });
ok('映射指到中间节点 E3 → EXP-0012 长句逐字 (指到中间节点=把一整支的支出归到它头上)',
   r.body.code === 'EXP-0012' && r.body.message.startsWith('「生产成本-管理成本」下面还有子分类'),
   JSON.stringify(r.body).slice(0, 200));
r = await j(fin.cookie, 'exp/map-save', { method: 'POST', body: JSON.stringify({ id: '', note: '工资', node: 'E3-6' }) });
ok('备注重复 → EXP-0013 且把「谁生效要看谁更长」说在前面',
   r.body.code === 'EXP-0013' && r.body.message.startsWith('已经有一条「工资」了'),
   JSON.stringify(r.body).slice(0, 200));
r = await j(fin.cookie, 'exp/map-save', { method: 'POST', body: JSON.stringify({ id: '', node: 'E3-6' }) });
ok('映射备注留空 → EXP-0009 (前端 checkExpMap 同句)',
   r.body.code === 'EXP-0009' && r.body.message === '银行流水备注必填（如「技术服务费」）',
   JSON.stringify(r.body).slice(0, 160));
r = await j(fin.cookie, 'exp/map-save', { method: 'POST', body: JSON.stringify({ id: '', note: '冒烟幽灵映射' }) });
ok('映射目标没选 → EXP-0010, 且上面四句拒绝都没落库 (映射还是 10 行)',
   r.body.code === 'EXP-0010' && r.body.message === '映射到的节点必选'
   && (await expMaps()).length === mapsBefore, JSON.stringify(r.body).slice(0, 160));

console.log('\n— 备注映射与挂点写链 (L05): 新增 → 编辑 → 删除 / 只写差异 → 空操作 → 复原 —');
r = await j(fin.cookie, 'exp/map-save', { method: 'POST', body: JSON.stringify({ id: '', note: '冒烟备注映射', node: 'E3-6' }) });
const probeMap = mapOf(await expMaps(), '冒烟备注映射');
ok('新增映射 → 落库 (行编号 M<数字>、node 回 E3-6), 写返回体是整表',
   r.body.code === 'OK' && /^M\d+$/.test(probeMap?.id || '') && probeMap?.node === 'E3-6'
   && Array.isArray(r.body.data) && r.body.data.length === mapsBefore + 1, JSON.stringify(probeMap));
r = await j(fin.cookie, 'exp/map-save', { method: 'POST', body: JSON.stringify({ id: probeMap.id, note: '冒烟备注映射', node: 'E4-1' }) });
ok('带 id 保存 = 覆写同一行 (行数不增) 且目标节点已换',
   r.body.code === 'OK' && (await expMaps()).length === mapsBefore + 1
   && mapOf(await expMaps(), '冒烟备注映射')?.node === 'E4-1',
   JSON.stringify(mapOf(await expMaps(), '冒烟备注映射')));
r = await j(fin.cookie, 'exp/map-save', { method: 'POST', body: JSON.stringify({ id: 'M999999', note: '冒烟幽灵映射', node: 'E3-6' }) });
ok('拿着别处删掉的行编号再保存 → EXP-0014 而不是悄悄建单',
   r.body.code === 'EXP-0014' && !mapOf(await expMaps(), '冒烟幽灵映射'),
   JSON.stringify(r.body).slice(0, 140));
r = await j(fin.cookie, 'exp/map-remove', { method: 'POST', body: JSON.stringify({ id: probeMap.id }) });
ok('删除映射 → 回到原来的 10 行 (删了只少一条补认建议, 不动存量流水)',
   r.body.code === 'OK' && (await expMaps()).length === mapsBefore
   && !mapOf(await expMaps(), '冒烟备注映射'), JSON.stringify({ n: (await expMaps()).length }));

const logsBefore = (await expHook()).logs.length;
const otherHook = t0.find(x => x.id !== hookBefore.settle && /^E\d+-\d+$/.test(x.id))?.id || 'E2-1';
r = await j(fin.cookie, 'exp/hook-save', { method: 'POST', body: JSON.stringify({ settle: otherHook, salary: hookBefore.salary }) });
const moved = await expHook();
ok(`结算挂点改成 ${otherHook} → 库里是新值、另一枚原样、留痕多一行且 what 是「结算挂点：全路径 → 全路径」带操作人`,
   r.body.code === 'OK' && moved.settle === otherHook && moved.salary === hookBefore.salary
   && moved.logs.length === logsBefore + 1 && moved.logs[0].what.startsWith('结算挂点：')
   && moved.logs[0].what.includes(' → ') && !!moved.logs[0].who && !!moved.logs[0].at,
   JSON.stringify(moved.logs[0]));
r = await j(fin.cookie, 'exp/hook-save', { method: 'POST', body: JSON.stringify({ settle: otherHook, salary: hookBefore.salary }) });
ok('同一组值再存一次 = 空操作 (不补留痕 —— 空留痕会被后人当成真口径变更去追)',
   r.body.code === 'OK' && (await expHook()).logs.length === logsBefore + 1,
   JSON.stringify({ before: logsBefore, now: (await expHook()).logs.length }));
r = await j(fin.cookie, 'exp/hook-save', { method: 'POST', body: JSON.stringify({ settle: otherHook }) });
ok('挂点缺键 (没带 salary) → EXP-0015 回（空）; 两枚先整体校验再写, 一枚都不落',
   r.body.code === 'EXP-0015' && r.body.message.includes('（空）')
   && (await expHook()).salary === hookBefore.salary, JSON.stringify(r.body).slice(0, 160));
r = await j(fin.cookie, 'exp/hook-save', { method: 'POST', body: JSON.stringify({ settle: 'ZZ', salary: hookBefore.salary }) });
ok('挂点指向不存在的编码 → EXP-0015 点名是哪枚挂点, 库里现值不动',
   r.body.code === 'EXP-0015' && r.body.message.startsWith('结算挂点指向的节点不存在：ZZ')
   && (await expHook()).settle === otherHook, JSON.stringify(r.body).slice(0, 160));
r = await j(fin.cookie, 'exp/hook-save', { method: 'POST', body: JSON.stringify({ settle: hookBefore.settle, salary: hookBefore.salary }) });
const backHook = await expHook();
ok('存回本段开头读到的两枚现值 → 挂点复原 (库里多出的两行留痕属预期, 完全复位跑 db/reset-dev.sh)',
   r.body.code === 'OK' && backHook.settle === hookBefore.settle && backHook.salary === hookBefore.salary,
   JSON.stringify({ settle: backHook.settle, salary: backHook.salary, logs: backHook.logs.length }));

console.log('\n— 支出分类的功能点闸 (L05): 财务持 act:exp.tree / act:exp.map, 项目负责人三条写都 403 —');
r = await j(pm.cookie, 'exp/tree-add', { method: 'POST', body: JSON.stringify({ pid: '', name: '越权档' }) });
ok('pm (角色 3 无 act:exp.tree) 调 tree-add → HTTP 403 AUTH-403 (不是 200 的业务码)',
   r.status === 403 && r.body.code === 'AUTH-403', `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 140)}`);
r = await j(pm.cookie, 'exp/map-save', { method: 'POST', body: JSON.stringify({ id: '', note: '越权备注', node: 'E3-6' }) });
ok('pm 调 map-save → 403 (映射吃另一枚点 act:exp.map, 与 tree 分得开)',
   r.status === 403 && r.body.code === 'AUTH-403', `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 140)}`);
r = await j(pm.cookie, 'exp/hook-save', { method: 'POST', body: JSON.stringify({ settle: 'E2-1', salary: 'E1-1' }) });
const pmTree = (await tables(pm.cookie)).expTree;
ok('pm 调 hook-save → 403, 但三读键照样发给他 (分类树人人可看, 只是不能改)',
   r.status === 403 && Array.isArray(pmTree) && pmTree.length === treeBefore
   && !!((await tables(pm.cookie)).costHook || {}).settle,
   `HTTP ${r.status} 读键长度 ${Array.isArray(pmTree) ? pmTree.length : '缺'}`);
const strays = ((await expTree()).concat(await expMaps())).filter(
  x => (x.name || '').startsWith('越权') || (x.note || '').startsWith('越权'));
ok('被 403 挡下的三条写都没有留下半行 (树里无越权档、映射里无越权备注)',
   strays.length === 0, JSON.stringify(strays));


console.log('\n— 银行流水三写链 (L06): 手工录入 / 确认为退款并剔除 / 无单据核销, 每步从读端点重读 —');
// 本段登记上线线 L06 新立的三枚端点 (/api/bank/flow-add · flow-exclude · writeoff 的「无单据」kind)。
// 「已剔除」不在状态列里 —— V19 bank_flow.excluded 记原因码 (2=退款), state 由读侧现算,
// 且优先于核销态; 剔除与核销互斥是双向闸 (剔已核销 FIN-0009 · 核已剔 FIN-0008)。
// 三枚端点都没有删除入口 (本仓前端也没有), 所以本段落下的流水行与核销关系留在库里 ——
// 与 L05 挂点留痕同款, 完全复位跑 db/reset-dev.sh。
const flows = async () => (await tables(fin.cookie)).bankFlows || [];
const flowOf = (list, id) => list.find(x => x.id === id);
const f0 = await flows();
ok('V19 seed 流水 15 条在库且全为待核销 (bank_flow_match 不种: state/writeOffTo/proj 三键全现算)',
   f0.length === 15 && f0.every(x => x.state === '待核销' && x.writeOffTo === '' && x.proj === ''),
   JSON.stringify({ n: f0.length }));

const addBody = (o) => JSON.stringify({ date: '2026-10-02', dir: '支出', amount: '1234.50',
  payer: '冒烟对手方', account: '嘉创工商银行', summary: '冒烟手工流水', ...o });
r = await j(fin.cookie, 'bank/flow-add', { method: 'POST', body: addBody({}) });
const addedId = r.body.data?.id;
ok('手工录入 → code=OK、行编号 BF-xxx 由服务端发、返回体就是那一行 (与读键逐键同形)',
   r.status === 200 && r.body.code === 'OK' && /^BF-\d+$/.test(addedId || '')
   && r.body.data?.account === '嘉创工商银行' && r.body.data?.dir === '支出'
   && r.body.data?.amount === 1234.5,
   `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 200)}`);
const addedRow = flowOf(await flows(), addedId);
ok('写后从读端点重读: 新行在库里、待核销、分类留空 (detailNode/source 双空 = 走未归类池而不是「其他」)',
   addedRow?.summary === '冒烟手工流水' && addedRow?.state === '待核销'
   && addedRow?.detailNode === '' && addedRow?.source === '', JSON.stringify(addedRow));
r = await j(fin.cookie, 'bank/flow-add', { method: 'POST', body: addBody({ summary: '' }) });
ok('摘要留空 → FIN-0010 且回前端同句 (日期/户名/摘要/账户四个必填一个都不放过)',
   r.body.code === 'FIN-0010' && r.body.message === '交易日期、对方户名、摘要与对公账户为必填',
   JSON.stringify(r.body).slice(0, 160));
r = await j(fin.cookie, 'bank/flow-add', { method: 'POST', body: addBody({ amount: '0' }) });
ok('金额 0 → FIN-0012 把「0 元行归解析流程剔除」说在前面 (手工录入不是清洗掉的重复行的入口)',
   r.body.code === 'FIN-0012' && r.body.message.startsWith('金额必须大于 0'),
   JSON.stringify(r.body).slice(0, 160));
r = await j(fin.cookie, 'bank/flow-add', { method: 'POST', body: addBody({ account: '某某野账户' }) });
ok('账户简称对不上 → FIN-0002 逐字 (V19 bank_account_id NOT NULL, 反查不到就没法落行)',
   r.body.code === 'FIN-0002' && r.body.message === '适用账户不存在 —— 账户简称要与「银行账户」里的一字不差',
   JSON.stringify(r.body).slice(0, 160));
r = await j(fin.cookie, 'bank/flow-add', { method: 'POST', body: addBody({ date: '2026-10-2' }) });
const afterGuards = await flows();
ok('日期脏值 → FIN-0013「交易日期格式须为 YYYY-MM-DD」, 且上面四句拒绝都没落库 (只多本段那 1 行)',
   r.body.code === 'FIN-0013' && r.body.message === '交易日期格式须为 YYYY-MM-DD'
   && afterGuards.length === f0.length + 1, JSON.stringify({ n: afterGuards.length }));

r = await j(fin.cookie, 'bank/flow-exclude', { method: 'POST', body: JSON.stringify({ flowId: addedId }) });
ok('确认为退款并剔除 → OK 且返回行 state 当场是「已剔除」(落的是 excluded 原因码, 状态不落列)',
   r.body.code === 'OK' && r.body.data?.state === '已剔除'
   && flowOf(await flows(), addedId)?.state === '已剔除', JSON.stringify(r.body).slice(0, 160));
r = await j(fin.cookie, 'bank/flow-exclude', { method: 'POST', body: JSON.stringify({ flowId: addedId }) });
ok('再剔一次 → FIN-0009 逐字 (一次性、不可撤销 —— 解析流程的候选池刷新后不该回收已表态的行)',
   r.body.code === 'FIN-0009' && r.body.message === '这笔流水已经处理过了 —— 只有待核销的支出流水能被剔除',
   JSON.stringify(r.body).slice(0, 160));
r = await j(fin.cookie, 'bank/flow-add', { method: 'POST', body: addBody({ dir: '收入', summary: '冒烟收入档' }) });
const incomeId = r.body.data?.id;
r = await j(fin.cookie, 'bank/flow-exclude', { method: 'POST', body: JSON.stringify({ flowId: incomeId }) });
ok('收入流水走剔除 → FIN-0009 (剔除只作用于支出侧, 收入不进出支出口径)',
   r.body.code === 'FIN-0009', JSON.stringify(r.body).slice(0, 140));
r = await j(fin.cookie, 'bank/flow-exclude', { method: 'POST', body: JSON.stringify({ flowId: 'BF-9999' }) });
ok('编号对不上 → FIN-0006「流水不存在或已删除」',
   r.body.code === 'FIN-0006' && r.body.message === '流水不存在或已删除', JSON.stringify(r.body).slice(0, 140));
r = await j(fin.cookie, 'bank/writeoff', {
  method: 'POST', body: JSON.stringify({ flowId: addedId, kind: '无单据', docId: '', proj: '', basis: '冒烟', amount: '' }) });
ok('已剔除的流水再核销 → FIN-0008 逐字「剔除与核销互斥」(两向都拦, 不是只拦一边)',
   r.body.code === 'FIN-0008' && r.body.message === '这笔流水已在解析流程中剔除 —— 剔除与核销互斥',
   JSON.stringify(r.body).slice(0, 160));

const projCode = ((await tables(adm.cookie)).projects || [])[0]?.id || '';
r = await j(fin.cookie, 'bank/flow-add', { method: 'POST', body: addBody({ amount: '2000', payer: '冒烟对手乙', summary: '冒烟无单据核销档' }) });
const woId = r.body.data?.id;
r = await j(fin.cookie, 'bank/writeoff', {
  method: 'POST', body: JSON.stringify({ flowId: woId, kind: '无单据', docId: '', proj: projCode, basis: '与对方电话核对, 月末批', amount: '' }) });
ok(`无单据核销 + 手工指定项目 (${projCode}) → OK、state「已核销」、proj 回项目 code、writeOffTo 出空`,
   r.body.code === 'OK' && r.body.data?.state === '已核销' && r.body.data?.proj === projCode
   && r.body.data?.writeOffTo === '', JSON.stringify(r.body.data));
const woRow = flowOf(await flows(), woId);
ok('写后从读端点重读同一行三键一致 (alloc 里 projectId 必须是数字, 被全局 Jackson 转字符串读侧就认不出)',
   woRow?.state === '已核销' && woRow?.proj === projCode && woRow?.writeOffTo === '', JSON.stringify(woRow));
r = await j(fin.cookie, 'bank/writeoff', {
  method: 'POST', body: JSON.stringify({ flowId: woId, kind: '无单据', docId: '', proj: projCode, basis: '再来一次', amount: '' }) });
ok('重复核销 → FIN-0007 逐字 (uk_bank_flow_match_live 由应用层先拦成人话, 不吐 23505)',
   r.body.code === 'FIN-0007' && r.body.message === '该流水已核销 —— 一笔支出流水最多核销一张单据',
   JSON.stringify(r.body).slice(0, 160));
r = await j(fin.cookie, 'bank/flow-add', { method: 'POST', body: addBody({ payer: '冒烟对手丙', summary: '冒烟空挂核销档' }) });
const bareId = r.body.data?.id;
r = await j(fin.cookie, 'bank/writeoff', {
  method: 'POST', body: JSON.stringify({ flowId: bareId, kind: '无单据', docId: '', proj: '', basis: '非项目支出', amount: '' }) });
ok('无单据空挂 (不指定项目) → 照样落账且 proj 出空 = 「非项目支出」语义 (alloc 空数组, mode 落兜底)',
   r.body.code === 'OK' && r.body.data?.state === '已核销' && r.body.data?.proj === ''
   && flowOf(await flows(), bareId)?.proj === '', JSON.stringify(r.body.data));
// docId 必填这条要单独拿一笔「待核销」的新流水测: 上面 bareId 已在本段核销过,
// 再挂会先撞 FIN-0007 (一流水一活关系) 而走不到 docId 校验, 故另起一行。
r = await j(fin.cookie, 'bank/flow-add', { method: 'POST', body: addBody({ payer: '冒烟对手丁', summary: '冒烟docId必填档' }) });
const docIdId = r.body.data?.id;
r = await j(fin.cookie, 'bank/writeoff', {
  method: 'POST', body: JSON.stringify({ flowId: docIdId, kind: '结算付款', docId: '', proj: projCode, basis: '', amount: '10' }) });
ok('两链核销的 docId 仍必填 → FIN-0014「关联单据编号为必填」(只有「无单据」这一 kind 放行空单号)',
   r.body.code === 'FIN-0014' && r.body.message === '关联单据编号为必填'
   && flowOf(await flows(), docIdId)?.state === '待核销', JSON.stringify(r.body).slice(0, 160));

console.log('\n— 银行流水三写的功能点闸 (L06): flow-add/flow-exclude 吃 act:bank.import, writeoff 吃 act:flow.match —');
r = await j(pm.cookie, 'bank/flow-add', { method: 'POST', body: addBody({ payer: '越权对手', summary: '越权流水' }) });
ok('pm (角色 3 两枚点都没有) 调 flow-add → HTTP 403 AUTH-403 (不是 200 的业务码)',
   r.status === 403 && r.body.code === 'AUTH-403', `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 140)}`);
r = await j(pm.cookie, 'bank/flow-exclude', { method: 'POST', body: JSON.stringify({ flowId: woId }) });
ok('pm 调 flow-exclude → 403, 库里那行仍是本段剔掉的「已剔除」(越权改不了状态)',
   r.status === 403 && r.body.code === 'AUTH-403'
   && flowOf(await flows(), addedId)?.state === '已剔除', `HTTP ${r.status}`);
r = await j(pm.cookie, 'bank/writeoff', {
  method: 'POST', body: JSON.stringify({ flowId: incomeId, kind: '无单据', docId: '', proj: '', basis: '越权', amount: '' }) });
const pmFlows = (await tables(pm.cookie)).bankFlows;
ok('pm 调 writeoff → 403, 但 bankFlows 读键照样发给他 (流水人人可看, 只是不能改)',
   r.status === 403 && Array.isArray(pmFlows) && pmFlows.length === (await flows()).length,
   `HTTP ${r.status} 读键长度 ${Array.isArray(pmFlows) ? pmFlows.length : '缺'}`);
const flowStrays = (await flows()).filter(x => (x.payer || '').startsWith('越权') || (x.summary || '').startsWith('越权'));
ok('被 403 挡下的三条写都没留下半行 (无越权流水、收入档也还挂在库里未剔)',
   flowStrays.length === 0 && !!flowOf(await flows(), incomeId), JSON.stringify(flowStrays));

console.log('\n— 公司账户两写链 (L07): 新增/编辑 / 删除, 每步从读端点重读 —');
// 本段登记上线线 L07 新立的两枚端点 (/api/coacct/save · remove, 吃 act:coacct.edit)。
// 读键 coAccounts 9 户种子 = 前端 CO_ACCOUNTS 快照 (fin.sql); 账号唯一按归一化比
// (去空格横线), 删除被流水引用 (主体·银行 判, 本仓流水无对方账号列) 拦成长句。
// 本段落下的「冒烟公司账户」行段内自清 (remove), 被 COA-0006 拦下的那行删除本就非法 ——
// 留在库里属预期, 完全复位跑 db/reset-dev.sh。
const coAccts = async () => (await tables(fin.cookie)).coAccounts || [];
const coOf = (list, id) => list.find(x => x.id === id);
const c0 = await coAccts();
ok('V18 co_account 首批种子 9 户在库 (CA1..CA9, 两枚还款账户, 与前端 CO_ACCOUNTS 快照同源)',
   c0.length === 9 && c0.filter(x => x.kind === '还款账户').length === 2
   && coOf(c0, 'CA1')?.acctNo === '1101 2340 0900 2231', JSON.stringify({ n: c0.length }));
const stampNo = '冒烟 ' + Date.now().toString(36);
// 新增腿挂 镇江嘉创 · 浦发银行 —— seed 15 条流水零挂浦发, 是「无引用可删」腿的正确载体
const saveBody = (o) => JSON.stringify({ id: '', payer: '镇江嘉创', bank: '浦发银行',
  acctNo: stampNo, kind: '普通账户', ...o });
r = await j(fin.cookie, 'coacct/save', { method: 'POST', body: saveBody({}) });
const newId = (r.body?.data || []).find(x => x.acctNo === stampNo)?.id ?? null;   // 读序 id 倒序, 新行不在末尾, 按 stamp 定位
ok('save 新增 → OK, 返回体=写后整键且新行带「新建」首条留痕 (to=主体 · 银行 · 账号)',
   r.body.code === 'OK' && !!newId
   && coOf(r.body.data, newId)?.logs?.[0]?.field === '新建', `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 140)}`);
ok('新增行从读端点重读还在 (真落库, 不是回显)',
   !!coOf(await coAccts(), newId), `id=${newId}`);
r = await j(fin.cookie, 'coacct/save', { method: 'POST', body: saveBody({ payer: '' }) });
ok('save 主体留空 → COA-0001「公司主体不能为空」(两轨同一句, 不落行)',
   r.body.code === 'COA-0001', JSON.stringify(r.body).slice(0, 120));
r = await j(fin.cookie, 'coacct/save', { method: 'POST', body: saveBody({ acctNo: '1101 2340 0900 2231' }) });
ok('save 账号与种子 CA1 归一化同串 → COA-0004「该银行账号已存在」(空格变体也拦)',
   r.body.code === 'COA-0004', JSON.stringify(r.body).slice(0, 120));
r = await j(fin.cookie, 'coacct/save', { method: 'POST',
  body: JSON.stringify({ id: newId, payer: '镇江嘉创', bank: '浦发银行', acctNo: stampNo, kind: '还款账户' }) });
ok('save 编辑同行改类型 → OK 且留痕两行里新的一行是「账户类型: 普通账户 → 还款账户」',
   r.body.code === 'OK' && coOf(r.body.data, newId)?.logs?.[0]?.field === '账户类型'
   && coOf(r.body.data, newId)?.logs?.[0]?.from === '普通账户', JSON.stringify(r.body).slice(0, 140));
r = await j(fin.cookie, 'coacct/save', { method: 'POST',
  body: JSON.stringify({ id: 'CA9999', payer: 'x', bank: 'y', acctNo: 'z', kind: '普通账户' }) });
ok('save 编号定位不到 → COA-0005 (拿着别处删掉的行再保存不悄悄建单)',
   r.body.code === 'COA-0005', JSON.stringify(r.body).slice(0, 120));
r = await j(fin.cookie, 'coacct/remove', { method: 'POST', body: JSON.stringify({ id: newId }) });
ok('remove 无引用行 → OK, 重读已不在 (软删: deleted=true, 留痕历史保留)',
   r.body.code === 'OK' && !coOf(await coAccts(), newId), `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 140)}`);
const refAcct = '冒烟引用 ' + Date.now().toString(36);
r = await j(fin.cookie, 'coacct/save', { method: 'POST',
  body: JSON.stringify({ id: '', payer: '镇江嘉创', bank: '工商银行', acctNo: refAcct, kind: '普通账户' }) });
const refId = (r.body?.data || []).find(x => x.acctNo === refAcct)?.id ?? null;   // 同上, 按 stamp 定位
r = await j(fin.cookie, 'coacct/remove', { method: 'POST', body: JSON.stringify({ id: refId }) });
ok('remove 被流水引用 (L06 落的冒烟流水挂 镇江嘉创 · 工商银行) → COA-0006 长句拦',
   r.body.code === 'COA-0006' && (r.body.message || '').startsWith('已有流水挂在这个 镇江嘉创 · 工商银行'),
   JSON.stringify(r.body).slice(0, 160));
r = await j(pm.cookie, 'coacct/save', { method: 'POST', body: saveBody({ acctNo: '越权 ' + stampNo }) });
ok('pm (角色 3 无 coacct.edit 点) 调 save → HTTP 403 AUTH-403 (不是 200 的业务码)',
   r.status === 403 && r.body.code === 'AUTH-403', `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 140)}`);
const coStrays = (await coAccts()).filter(x => (x.acctNo || '').startsWith('越权'));
ok('被 403 挡下的写没留下半行 (无越权账户档)', coStrays.length === 0, JSON.stringify(coStrays));

console.log('\n— 消息中心单条已读 (L08): /msg/read 只动自己的行, 个人自助无闸口 —');
// publish 挂 notice 点 (admin 基线); 冒烟公告照 L07 段惯例带「冒烟」前缀, reset-dev.sh 复位可清
r = await j(adm.cookie, 'msg/publish', { method: 'POST', body: JSON.stringify({ title: '冒烟单条已读 ' + Date.now().toString(36), body: 'L08 冒烟' }) });
ok('admin 发布冒烟公告 → OK (全员广播)', r.body.code === 'OK' && (r.body.data?.inserted || 0) > 0,
   JSON.stringify(r.body).slice(0, 140));
const pmMsgs = async () => (await tables(pm.cookie)).messages || [];
const target = (await pmMsgs()).find(x => (x.title || '').startsWith('冒烟单条已读'));
ok('pm 视角收到冒烟公告且未读 (messages 读端点, receiver 过滤)',
   !!target && target.read === false, JSON.stringify(target || {}).slice(0, 140));
r = await j(pm.cookie, 'msg/read', { method: 'POST', body: JSON.stringify({ id: target?.id }) });
ok('msg/read 单条已读 → OK {updated:1} (无 status 行首次建行)',
   r.body.code === 'OK' && r.body.data?.updated === 1, `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 140)}`);
ok('已读态从读端点重读还在 (真落库, 不是回显)',
   (await pmMsgs()).find(x => x.id === target?.id)?.read === true);
r = await j(pm.cookie, 'msg/read', { method: 'POST', body: JSON.stringify({ id: target?.id }) });
ok('msg/read 已读行再点 → 幂等 {updated:0}', r.body.code === 'OK' && r.body.data?.updated === 0,
   JSON.stringify(r.body).slice(0, 140));
r = await j(pm.cookie, 'msg/read', { method: 'POST', body: JSON.stringify({ id: 424242424 }) });
ok('msg/read 定位不到 → MSG-0002「消息不存在」(不悄悄装成功)',
   r.status === 200 && r.body.code === 'MSG-0002', JSON.stringify(r.body).slice(0, 140));
const admMsg = ((await tables(adm.cookie)).messages || []).find(x => (x.title || '').startsWith('冒烟单条已读'));
r = await j(pm.cookie, 'msg/read', { method: 'POST', body: JSON.stringify({ id: admMsg?.id }) });
ok('msg/read 别人的行 (admin 自己那行) → MSG-0002 (视角隔离不泄露存在)',
   r.body.code === 'MSG-0002', JSON.stringify(r.body).slice(0, 140));
ok('fin 视角同一条冒烟公告仍未读 (单条已读不波及他人; publish 每人一行 → fin 的行 id 不同, 按标题找)',
   ((await tables(fin.cookie)).messages || []).find(x => (x.title || '').startsWith('冒烟单条已读'))?.read === false);

console.log('\n— 结算单付款备注 (L09): PATCH /settle/bill-paynote 写列+留痕, 无改动幂等 —');
// fin=zhoumin (角色 5 挂 act:bill.note); 备注/留痕改动落在 seed 待付款单 SB-2608-S004 上, reset-dev.sh 复位可清
const payBillOf = async () => ((await tables(fin.cookie)).settleBills || []).find(x => x.id === 'SB-2608-S004');
ok('seed 待付款单 SB-2608-S004 就位 (status=待付款)', (await payBillOf())?.state === '待付款');
r = await j(fin.cookie, 'settle/bill-paynote', { method: 'PATCH', body: JSON.stringify({ id: 'SB-2608-S004', note: '冒烟付款备注' }) });
ok('bill-paynote 改备注 → OK, 返回行 payNote 已写',
   r.body.code === 'OK' && r.body.data?.payNote === '冒烟付款备注', `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 140)}`);
ok('返回行 payNoteLogs 追加一条 (from — → to)', (r.body.data?.payNoteLogs || []).some(l => l.from === '—' && l.to === '冒烟付款备注'));
ok('备注从读端点重读还在 (真落库, 不是回显)', (await payBillOf())?.payNote === '冒烟付款备注');
r = await j(fin.cookie, 'settle/bill-paynote', { method: 'PATCH', body: JSON.stringify({ id: 'SB-2608-S004', note: '冒烟付款备注' }) });
const noopLen = (r.body.data?.payNoteLogs || []).length;
r = await j(fin.cookie, 'settle/bill-paynote', { method: 'PATCH', body: JSON.stringify({ id: 'SB-2608-S004', note: '' }) });
ok('同值再点幂等 (留痕不重复); 清空后列归空、留痕 to 记「—」',
   noopLen === 1 && r.body.code === 'OK' && r.body.data?.payNote === '' && (r.body.data?.payNoteLogs || []).length === 2,
   JSON.stringify(r.body).slice(0, 160));
r = await j(fin.cookie, 'settle/bill-paynote', { method: 'PATCH', body: JSON.stringify({ id: 'SB-0000-404', note: 'x' }) });
ok('单号不存在 → STL-0001', r.status === 200 && r.body.code === 'STL-0001', JSON.stringify(r.body).slice(0, 140));

console.log('\n— 附件通道与审批附件 (L10): /file/upload biz=flow 白名单开档 + /flow/launch files 对象数组真落库 —');
// flow.launch 挂 flow.apply 点 (admin 基线过闸); 冒烟实例与上传件带「冒烟」前缀, reset-dev.sh 复位可清
const l10bytes = Buffer.from('PDF-FAKE-for-L10-smoke');
const l10form = new FormData();
l10form.append('biz', 'flow');
l10form.append('file', new Blob([l10bytes], { type: 'application/pdf' }), '冒烟报价单.pdf');
const l10up = await fetch(B + 'file/upload', { method: 'POST', headers: { cookie: adm.cookie }, body: l10form, signal: AbortSignal.timeout(15000) });
const l10upBody = await l10up.json().catch(() => ({}));
const l10path = l10upBody?.data?.path || '';
ok('file/upload biz=flow → OK 且 path 形如 flow/yyyymm/12hex_原名.pdf (白名单第 5 域)',
   l10up.status === 200 && l10upBody.code === 'OK' && /^flow\/\d{6}\/[0-9a-f]{12}_.+\.pdf$/.test(l10path),
   `HTTP ${l10up.status} ${JSON.stringify(l10upBody).slice(0, 140)}`);
const l10down = await fetch(B + 'file/download?path=' + encodeURIComponent(l10path), { headers: { cookie: adm.cookie }, signal: AbortSignal.timeout(15000) });
ok('下载同一 path 回原字节 (E5 通道闭环)',
   l10down.status === 200 && (await l10down.text()) === 'PDF-FAKE-for-L10-smoke', `HTTP ${l10down.status}`);
r = await j(adm.cookie, 'flow/launch', { method: 'POST', body: JSON.stringify({ code: 'FM-BUY',
   data: { cat: '办公用品', item: '冒烟附件单', amount: 300, needAt: '2026-12-31', reason: 'L10 冒烟' },
   files: [{ name: '冒烟报价单.pdf', size: l10bytes.length, type: 'application/pdf', path: l10path }] }) });
ok('flow/launch files 带对象数组 → OK, 返回行 files[0].path 同值 (L10 前是纯文件名)',
   r.body.code === 'OK' && r.body.data?.files?.[0]?.path === l10path,
   `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 160)}`);
const l10InstId = r.body.data?.id;
ok('实例从读端点重读 files[0].path 还在 (真落库 data JSONB, 不是回显)',
   ((await tables(adm.cookie)).flowInsts || []).find(x => x.id === l10InstId)?.files?.[0]?.path === l10path);
{
   const f = new FormData(); f.append('biz', 'supplier');
   f.append('file', new Blob([Buffer.from('L11-SMOKE-BYTES')], { type: 'application/pdf' }), '冒烟执照.pdf');
   const resp = await fetch(B + 'file/upload', { method: 'POST', headers: { cookie: adm.cookie }, body: f, signal: AbortSignal.timeout(15000) });
   const body = await resp.json().catch(() => ({}));
   const supPath = body?.data?.path || '';
   ok('file/upload biz=supplier → OK 且 path 形如 supplier/yyyymm/12hex_原名.pdf (白名单第 6 域, L11)',
      body.code === 'OK' && /^supplier\/\d{6}\/[0-9a-f]{12}_.+\.pdf$/.test(supPath),
      JSON.stringify(body).slice(0, 140));
   const down = await fetch(B + 'file/download?path=' + encodeURIComponent(supPath), { headers: { cookie: adm.cookie }, signal: AbortSignal.timeout(15000) });
   ok('supplier 域下载回原字节 (sup_file.path 落库腿随 SupplierChangeTest/探针)',
      down.status === 200 && (await down.text()) === 'L11-SMOKE-BYTES', `HTTP ${down.status}`);
}
{
   const f = new FormData(); f.append('biz', 'sup_file');
   f.append('file', new Blob([Buffer.from('x')], { type: 'text/plain' }), 'x.txt');
   const resp = await fetch(B + 'file/upload', { method: 'POST', headers: { cookie: adm.cookie }, body: f, signal: AbortSignal.timeout(15000) });
   const body = await resp.json().catch(() => ({}));
   ok('白名单外 biz 仍拒 FILE-0005 (表名 sup_file 不是域, L11 开的域叫 supplier)', body.code === 'FILE-0005',
      JSON.stringify(body).slice(0, 140));
}

console.log('\n— 附件上传写闸 (L14): /file/upload 出 NO_GATE 挂六点, 非 admin 基线凭业务点过闸 —');
{
   // 财务 zhoumin (base=finance) 持 act:reim.apply (seed 角色5「发起报销必须上传发票」) —— 该点即上传资格判据
   const f = new FormData(); f.append('biz', 'reim');
   f.append('file', new Blob([Buffer.from('L14-SMOKE-BYTES')], { type: 'application/pdf' }), '冒烟发票.pdf');
   const resp = await fetch(B + 'file/upload', { method: 'POST', headers: { cookie: fin.cookie }, body: f, signal: AbortSignal.timeout(15000) });
   const body = await resp.json().catch(() => ({}));
   const l14path = body?.data?.path || '';
   ok('file/upload biz=reim 以 finance 基线 (非 admin) → OK 且 path 形如 reim/yyyymm/12hex_原名.pdf (六点任一命中过闸, L14 前是 bases=["*"] 登录即传)',
      resp.status === 200 && body.code === 'OK' && /^reim\/\d{6}\/[0-9a-f]{12}_.+\.pdf$/.test(l14path),
      `HTTP ${resp.status} ${JSON.stringify(body).slice(0, 160)}`);
   const down = await fetch(B + 'file/download?path=' + encodeURIComponent(l14path), { headers: { cookie: fin.cookie }, signal: AbortSignal.timeout(15000) });
   ok('同一 path 下载回原字节 (L14 只收紧上传闸, 下载链与 biz 白名单语义不动)',
      down.status === 200 && (await down.text()) === 'L14-SMOKE-BYTES', `HTTP ${down.status}`);
}


console.log('\n— 统一文件预览 (Preview): /file/preview 原生 pdf inline 原字节 —');
{
   const f = new FormData(); f.append('biz', 'settle');
   f.append('file', new Blob([Buffer.from('PV-SMOKE-BYTES')], { type: 'application/pdf' }), '冒烟预览件.pdf');
   const resp = await fetch(B + 'file/upload', { method: 'POST', headers: { cookie: adm.cookie }, body: f, signal: AbortSignal.timeout(15000) });
   const body = await resp.json().catch(() => ({}));
   const pvPath = body?.data?.path || '';
   const pv = await fetch(B + 'file/preview?path=' + encodeURIComponent(pvPath), { headers: { cookie: adm.cookie }, signal: AbortSignal.timeout(15000) });
   ok('file/preview 原生 pdf → 200 inline application/pdf 原字节 (统一预览服务接管, 与 download 同闸)',
      pv.status === 200 && (pv.headers.get('content-disposition') || '').includes('inline')
         && (pv.headers.get('content-type') || '').includes('application/pdf')
         && (await pv.text()) === 'PV-SMOKE-BYTES',
      `HTTP ${pv.status}`);
}

console.log('\n— 结算补单链 (L12): bill-generate 首张+同月-B 不撞号 / bill-approve / mark-result 失败 / repay / withdraw —');
// 首张: seed SA-2607-002 (sup5 西安数联, 已结算未挂单; coef=80 → amount_total=39920, L12/批2·2 新口径)
const l12admT = await tables(adm.cookie);
const l12Seed = (l12admT.settleApplies || []).find(x => x.id === 'SA-2607-002');
ok('seed SA-2607-002 就位且 coef 口径金额=39,920 (批2·2 seed 修正)',
   !!l12Seed && l12Seed.state === '已结算' && JSON.stringify(l12Seed.lines?.[0] || {}).includes('"coef":80'),
   JSON.stringify(l12Seed).slice(0, 160));
// ADR 0019 / 0020：每组收款账户和框架协议独立选择，成单保存快照。
const l12Agreement = (l12admT.suppliers || []).find(x => x.id === 'S-0005')
  ?.agreements?.find(a => a.def);
r = await j(adm.cookie, 'settle/bill-generate', { method: 'POST', body: JSON.stringify({
   sup: 'S-0005',
   groupAccounts: [{ payMonth: '2026-07', payer: '镇江嘉创', acct: '6210000000004432',
     agreementId: l12Agreement?.id }] }) });
ok('bill-generate 首张 → SB-2607-S0005, state=待财务审批, 金额=Σ amount_total (39,920) + 四要素快照',
   r.body.code === 'OK' && r.body.data?.created?.[0]?.id === 'SB-2607-S0005'
   && r.body.data?.created?.[0]?.state === '待财务审批' && r.body.data?.created?.[0]?.amount === '39920.00'
   && 'bankNo' in (r.body.data?.created?.[0] || {}) && 'holder' in (r.body.data?.created?.[0] || {}),
   `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 200)}`);
ok('成单固定所选框架协议号和签署日期',
   !!l12Agreement && r.body.data?.created?.[0]?.agreementNo === l12Agreement.agreementNo
   && r.body.data.created[0].agreementSignedOn === l12Agreement.signedOn);
ok('首张挂单 + 拆批随成单 (mid+end=amount, BR-STL-16.4)',
   Number(r.body.data?.created?.[0]?.mid || 0) + Number(r.body.data?.created?.[0]?.end || 0) === 39920,
   JSON.stringify(r.body.data?.created?.[0]).slice(0, 160));
// 结算单 Word 模板下载 (2026-11-25 刀): 二进制直出, 不走 envelope
const l12doc = await fetch(B + 'settle/bill-doc?id=' + encodeURIComponent('SB-2607-S0005'),
   { headers: { cookie: adm.cookie }, signal: AbortSignal.timeout(15000) });
const l12docBytes = new Uint8Array(await l12doc.arrayBuffer());
ok('settle/bill-doc → docx 二进制 (PK 头 + wordprocessingml)',
   l12doc.status === 200 && /wordprocessingml/.test(l12doc.headers.get('content-type') || '')
   && l12docBytes[0] === 0x50 && l12docBytes[1] === 0x4b,
   `HTTP ${l12doc.status} type=${l12doc.headers.get('content-type')} len=${l12docBytes.length}`);
// 再造一张同月已结算申请 (adm 基线代点四节点, 商务格 U07 对 admin 豁免)
r = await j(adm.cookie, 'settle/create', { method: 'POST', body: JSON.stringify({
   proj: l12Seed.proj, sup: 'S-0005', month: '2026-07', payMonth: '2026-07', payer: '镇江嘉创',
   way: '月末全付', lines: [{ type: '冒烟补单链', unit: '条', qty: 1000, price: 10, coef: 90, bonus: 0, note: '' }] }) });
const l12Apply2 = r.body.data?.id;
ok('create 收 lines[].coef=90 → OK (批2·2 写侧)', r.body.code === 'OK' && !!l12Apply2,
   `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 160)}`);
for (let i = 0; i < 4; i++) {
   r = await j(adm.cookie, 'settle/pass', { method: 'POST', body: JSON.stringify({ id: l12Apply2 }) });
}
ok('新申请四节点全过 → 已结算 (pass×4)', r.body.code === 'OK' && r.body.data?.state === '已结算',
   `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 160)}`);
// 同月补第二张 → -B 不撞号 (批2·3 部分唯一索引豁免补单 + 发号 -B 判重)
r = await j(adm.cookie, 'settle/bill-generate', { method: 'POST', body: JSON.stringify({ sup: 'S-0005' }) });
ok('同一月补第二张 → SB-2607-S0005-B 不撞号 (本行验收核心腿)',
   r.body.code === 'OK' && r.body.data?.created?.[0]?.id === 'SB-2607-S0005-B'
   && r.body.data?.created?.[0]?.state === '待财务审批',
   `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 200)}`);
// bill-approve: 通过绑账户 / 退回释放申请
r = await j(adm.cookie, 'settle/bill-approve', { method: 'POST', body: JSON.stringify({
   id: 'SB-2607-S0005', pass: true, bank: '建设银行西安分行', acct: '6210****4432' }) });
ok('bill-approve 通过 → 待供应商上传确认 + 收款账户绑定 (批的时候绑)',
   r.body.code === 'OK' && r.body.data?.state === '待供应商上传确认' && r.body.data?.acct === '6210****4432',
   `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 160)}`);
// bill-withdraw 登记 (2026-11-27): 仅待财务审批窗口 —— 此单已过财务审批, 走状态闸 STL-0002
// (happy path 由集成测试 SettleBillWithdrawTest 覆盖, 冒烟不复造可撤态避免扰动后续补单腿)
r = await j(adm.cookie, 'settle/bill-withdraw', { method: 'POST', body: JSON.stringify({ id: 'SB-2607-S0005' }) });
ok('bill-withdraw 非待财务审批态 → STL-0002', r.body.code === 'STL-0002', JSON.stringify(r.body).slice(0, 140));
r = await j(adm.cookie, 'settle/bill-approve', { method: 'POST', body: JSON.stringify({
   id: 'SB-2607-S0005-B', pass: false, note: '冒烟退回重发' }) });
ok('bill-approve 退回 → 已退回且申请释放 (applies 清空, 可重新发起)',
   r.body.code === 'OK' && r.body.data?.state === '已退回' && (r.body.data?.applies || []).length === 0,
   `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 160)}`);
// mark-result 失败 / repay (落在 seed 待付款单 SB-2608-S004 上, repay 后终态=seed 初态)
r = await j(fin.cookie, 'settle/bill-mark-result', { method: 'POST', body: JSON.stringify({
   id: 'SB-2608-S004', ok: false, note: '冒烟退票' }) });
ok('bill-mark-result 失败 → 支付失败且不落成本快照 (costAt/costNode 空)',
   r.body.code === 'OK' && r.body.data?.state === '支付失败' && r.body.data?.costAt === '' && r.body.data?.costNode === '',
   `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 160)}`);
r = await j(fin.cookie, 'settle/bill-repay', { method: 'POST', body: JSON.stringify({ id: 'SB-2608-S004', note: ' ' }) });
ok('bill-repay 原因必填 → STL-0008', r.body.code === 'STL-0008', JSON.stringify(r.body).slice(0, 140));
r = await j(fin.cookie, 'settle/bill-repay', { method: 'POST', body: JSON.stringify({
   id: 'SB-2608-S004', note: '冒烟更正后重新排入批次' }) });
ok('bill-repay → 回待付款 (终态=seed 初态, 留痕属预期)', r.body.code === 'OK' && r.body.data?.state === '待付款',
   `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 160)}`);
// withdraw: 待商务审批 + 发起人本人 → 草稿
r = await j(adm.cookie, 'settle/create', { method: 'POST', body: JSON.stringify({
   proj: l12Seed.proj, sup: 'S-0005', month: '2026-08', payMonth: '2026-08', payer: '镇江嘉创',
   way: '月中全付', lines: [{ type: '冒烟撤回链', unit: '条', qty: 10, price: 5, bonus: 0, note: '' }] }) });
const l12Wd = r.body.data?.id;
r = await j(adm.cookie, 'settle/withdraw', { method: 'POST', body: JSON.stringify({ id: l12Wd }) });
ok('withdraw 待商务审批单 → 草稿 + steps 尾「PM 撤回」(F77)',
   r.body.code === 'OK' && r.body.data?.state === '草稿'
   && (r.body.data?.steps || []).slice(-1)[0]?.node === 'PM 撤回',
   `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 200)}`);
r = await j(adm.cookie, 'settle/withdraw', { method: 'POST', body: JSON.stringify({ id: l12Wd }) });
ok('已撤回 (草稿) 再撤 → STL-0002', r.body.code === 'STL-0002', JSON.stringify(r.body).slice(0, 140));
// coef 越界 (0~100 契约文案)
r = await j(adm.cookie, 'settle/create', { method: 'POST', body: JSON.stringify({
   proj: l12Seed.proj, sup: 'S-0005', month: '2026-08', payMonth: '2026-08', payer: '镇江嘉创',
   way: '月中全付', lines: [{ type: '标注', unit: '条', qty: 10, price: 1, coef: 101, bonus: 0, note: '' }] }) });
ok('create coef=101 → STL-0011 且回契约人话', r.body.code === 'STL-0011'
   && r.body.message === '「标注」的系数要在 0~100 之间', JSON.stringify(r.body).slice(0, 160));

console.log('\n— 会计科目只读端点 (L19): /acctsubject 由纯 mock 接真, 只读零残留 —');
{
  const r = await j(fin.cookie, 'acct/subjects');
  const s = r.body.data?.subjects || [], m = r.body.data?.expMaps || [];
  ok('acct/subjects → 63 科目 + 26 映射 (V35 种子从端点出口)',
     r.body.code === 'OK' && s.length === 63 && m.length === 26,
     `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 160)}`);
  ok('leaf 服务端推导 (1002 银行存款=明细 / 1221 其他应收款=汇总) + E5-1 映射形状',
     s.find(x => x.code === '1002')?.leaf === true
     && s.find(x => x.code === '1221')?.leaf === false
     && m.find(x => x.node === 'E5-1')?.debit === '2221.01'
     && m.find(x => x.node === 'E5-1')?.credit === '1002',
     JSON.stringify(r.body.data || {}).slice(0, 160));
}

console.log('\n— 固定资产写链 (L20): save 手输编号 / remove 拦截 / repairClose 403 / import 只建不覆盖 (手工流转端点已退役, AS5 audit 下线, AS6 warn 配置归集成测试) —');
{
  // 本段登记资产写端点 (/api/asset/save·remove·repairClose·import; save/remove/import/warn 两点任一命中
  // 树点 act:asset.edit [admin/gm/hr] ∪ 若依 finance:assetEdit [admin/finance]; repairClose 独挂
  // asset.repairClose [暂仅 admin]; audit 已随 AS5 下线; 手工流转 /api/asset/flow 2026-10-20 退役)。
  // 种子 5 台账+6 流转随 V35 migration (reset-dev.sh 不重放资产两表 —— seed 无 asset.sql),
  // 故本段全部用「新建且零日志」的档, 用完即删零残留; repairClose 的 200 写链会留 append-only 日志
  // (无法自清), 归 AssetRepairCloseChainTest 临时库覆盖, 冒烟只发 pm 的 403 负断言腿。
  const items = async () => (await tables(adm.cookie)).assetItems || [];
  const logs = async () => (await tables(adm.cookie)).assetLogs || [];
  const i0 = await items();
  ok('V35 资产种子 5 台账+6 流转在库 (assetItems/assetLogs 两键, 编号三格式照抄原站脏数据)',
     i0.length === 5 && (await logs()).length === 6
     && i0.some(x => x.id === 'ZC-2026-001') && i0.some(x => x.id === '01-01-2026-00001'),
     JSON.stringify({ items: i0.length, logs: (await logs()).length }));
  const saveBody = JSON.stringify({ id: '', code: 'SMOKE-ASSET-1', name: '冒烟资产·删除腿', org: 'ZGS', cat: 'BJBDN', model: '', sn: '',
    buyOn: '2026-10-04', price: 100, lease: false, leaseTo: '', useTo: '', place: '', dept: '', project: '', note: '' });
  r = await j(adm.cookie, 'asset/save', { method: 'POST', body: saveBody });
  ok('save 新建 → OK, 编号人工化: 手输编号原样落库 (编号「SMOKE-ASSET-1」即新行 id, 服务端判重不再发号)',
     r.body.code === 'OK' && (r.body?.data?.assetItems || []).some(x => x.id === 'SMOKE-ASSET-1'), `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 160)}`);
  ok('新行从读端点重读还在 (真落库): by=建档人显示名',
     (await items()).find(x => x.id === 'SMOKE-ASSET-1')?.by === adm.me.nickname, 'id=SMOKE-ASSET-1');
  r = await j(adm.cookie, 'asset/save', { method: 'POST', body: saveBody.replace('冒烟资产·删除腿', '') });
  ok('save 名称留空 → AST-0001「名称不能为空」(两轨同一句, 不落行)',
     r.body.code === 'AST-0001', JSON.stringify(r.body).slice(0, 120));
  r = await j(adm.cookie, 'asset/save', { method: 'POST', body: saveBody.replace('"code":"SMOKE-ASSET-1"', '"code":""') });
  ok('save 编号留空 → AST-0023「编号不能为空」(编号人工化三闸之一, 服务端不再发号)',
     r.body.code === 'AST-0023', JSON.stringify(r.body).slice(0, 120));
  r = await j(adm.cookie, 'asset/save', { method: 'POST', body: saveBody.replace('冒烟资产·删除腿', '冒烟资产·重号腿') });
  ok('save 编号与库里那件重 → AST-0025 (编号「X」已经有一件了 —— 已删除的旧档也占号，请换一个)',
     r.body.code === 'AST-0025', JSON.stringify(r.body).slice(0, 140));
  r = await j(adm.cookie, 'asset/save', { method: 'POST', body: saveBody.replace('"org":"ZGS"', '"org":""') });
  ok('save 公司留空 → AST-0002',
     r.body.code === 'AST-0002', JSON.stringify(r.body).slice(0, 120));
  r = await j(adm.cookie, 'asset/remove', { method: 'POST', body: JSON.stringify({ id: 'SMOKE-ASSET-1' }) });
  ok('remove 零日志档 → OK 软删 (AS5 后只剩流转一条硬闸), 读端点重读已不在',
     r.body.code === 'OK' && !(await items()).some(x => x.id === 'SMOKE-ASSET-1'), `HTTP ${r.status}`);
  r = await j(adm.cookie, 'asset/save', { method: 'POST', body: saveBody.replace('冒烟资产·删除腿', '冒烟资产·软删占号腿') });
  ok('软删行占号: 重录同号 SMOKE-ASSET-1 → AST-0025 (已删除的旧档也占号), 不落行零残留',
     r.body.code === 'AST-0025' && !(await items()).some(x => x.name === '冒烟资产·软删占号腿'), JSON.stringify(r.body).slice(0, 140));
  r = await j(pm.cookie, 'asset/repairClose', { method: 'POST', body: JSON.stringify({ assetCode: 'AS0001', note: '越权' }) });
  ok('pm (无 asset.repairClose, 暂仅 admin) 调 asset/repairClose → HTTP 403 AUTH-403, 日志零增长 (append-only 200 链归集成测试)',
     r.status === 403 && r.body.code === 'AUTH-403' && (await logs()).length === 6,
     `HTTP ${r.status} ${JSON.stringify(r.body).slice(0, 140)}`);
  r = await j(adm.cookie, 'asset/import', { method: 'POST', body: JSON.stringify({ csv: '资产编号,使用部门\nX-1,总公司' }) });
  ok('import 模板找不到「名称」列 → AST-0012 (请用「导出台账」得到的表格作为模板)',
     r.body.code === 'AST-0012', JSON.stringify(r.body).slice(0, 140));
  r = await j(adm.cookie, 'asset/import', { method: 'POST', body: JSON.stringify({ csv: '资产编号,使用部门,名称,类别\nB-1,总公司,坏类别档,飞行器\n' }) });
  ok('import 坏行整行不导 (类别不在字典) → created=0 + issues 带回人话, 零残留',
     r.body.code === 'OK' && r.body.data?.created === 0 && (r.body.data?.issues || []).length === 1
       && (r.body.data.issues[0].why || '').includes('不在字典里'), JSON.stringify(r.body).slice(0, 200));
  r = await j(adm.cookie, 'asset/import', { method: 'POST', body: JSON.stringify({ csv: '资产编号,使用部门,名称,类别\n,总公司,缺号机,显示器\n' }) });
  ok('import 编号列必读: 缺号行进 issues 跳行 (编号人工化), created=0 零残留',
     r.body.code === 'OK' && r.body.data?.created === 0 && (r.body.data?.issues || []).length === 1
       && (r.body.data.issues[0].why || '').includes('编号'), JSON.stringify(r.body).slice(0, 200));
  const iN = await items();
  ok('资产段零残留: 台账回到种子 5 枚 / 日志 6 条 (冒烟档用完即删, 可反复跑)',
     iN.length === 5 && (await logs()).length === 6, JSON.stringify({ items: iN.length, logs: (await logs()).length }));
}

console.log('\n— supplier self 白名单 (L22): 供应商视角各域读端点整段收窄, 只读零残留 —');
// cruz (seed role4, sup_contact.user_id=联系人9 反查 sid=S-0007); 断言全只读, 复位零影响
// (workflows/menuTree 键已无独立读端点, 断言不再覆盖)
const l22acc = await login('cruz', PASS_);
const l22T = await tables(l22acc.cookie);
ok('supplier 视角 suppliers 只见自己档 (sid 权威链 sup_contact.user_id 反查)',
   (l22T.suppliers || []).length === 1 && l22T.suppliers[0]?.id === 'S-0007',
   JSON.stringify((l22T.suppliers || []).map(x => x.id)));
ok('supplier 视角 projects 只发参与项目 (parties 含 S-0007; cruz 零参与 = 空数组)',
   Array.isArray(l22T.projects) && l22T.projects.length === 0, JSON.stringify((l22T.projects || []).map(x => x.id)));
ok('supplier 视角白名单外整键不发 (rows=null): coAccounts/customers/bankFlows/expTree/costHook',
   ['coAccounts', 'customers', 'bankFlows', 'expTree', 'costHook'].every(k => l22T[k] == null),
   JSON.stringify(Object.fromEntries(['coAccounts', 'customers', 'bankFlows', 'expTree', 'costHook']
     .map(k => [k, l22T[k] == null ? 'null' : typeof l22T[k]]))));
ok('supplier 视角白名单原样键在: settleApplies 行内归属 + messages 数组 + DICT 字典对象',
   Array.isArray(l22T.settleApplies) && l22T.settleApplies.every(x => x.sup === 'S-0007')
     && Array.isArray(l22T.messages)
     && l22T.DICT !== null && typeof l22T.DICT === 'object',
   JSON.stringify({ applies: (l22T.settleApplies || []).length, dict: typeof l22T.DICT }));

console.log('\n— 公司资料域读端点 (KB3): GET /api/kbfiles 壳形状 + supplier 整键不发 —');
{
   const kAdm = await j(adm.cookie, 'kbfiles');
   ok('kbfiles admin → 200 OK, rows 数组 + hiddenColumns 在 (壳形状 {rows,hiddenColumns})',
      kAdm.status === 200 && kAdm.body.code === 'OK' && Array.isArray(kAdm.body.data?.rows)
      && kAdm.body.data?.hiddenColumns != null,
      `HTTP ${kAdm.status} ${JSON.stringify(kAdm.body).slice(0, 140)}`);
   const kSup = await j(l22acc.cookie, 'kbfiles');
   ok('kbfiles supplier 基线整键不发 (rows=null, readAcl denyBases=[supplier], V66 收回授勾同判据)',
      kSup.status === 200 && kSup.body.data?.rows === null,
      `HTTP ${kSup.status} ${JSON.stringify(kSup.body).slice(0, 140)}`);
}

console.log('\n— 公司资料写端点 (KB4): POST /api/kbfile/save + /assign 下载分配 + DELETE /api/kbfile/delete 双语义 —');
{
   // admin 持 upload 点: 新增 → 编辑 (files 后补) → 删 admin 自己建的 (双语义腿一)
   const kSave = await j(adm.cookie, 'kbfile/save', { method: 'POST',
      body: JSON.stringify({ title: 'KB4 冒烟资料', cat: '制度定稿' }) });
   ok('kbfile/save admin 新增 → OK + row.id/createdAt 在 (写后整行回显)',
      kSave.status === 200 && kSave.body.code === 'OK' && kSave.body.data?.row?.id != null
      && kSave.body.data?.row?.createdAt != null,
      `HTTP ${kSave.status} ${JSON.stringify(kSave.body).slice(0, 140)}`);
   const kid = kSave.body.data?.row?.id;
   const kEdit = await j(adm.cookie, 'kbfile/save', { method: 'POST',
      body: JSON.stringify({ id: kid, title: 'KB4 冒烟资料(修订)', cat: '制度定稿',
         note: '冒烟后补', files: [{ path: 'kbfile/202610/deadbeefdead_smoke.pdf',
            name: '冒烟件.pdf', size: 1, type: 'application/pdf' }] }) });
   ok('kbfile/save admin 编辑 (id 非空) → OK + files 全量新数组回显',
      kEdit.status === 200 && kEdit.body.code === 'OK'
      && kEdit.body.data?.row?.files?.[0]?.name === '冒烟件.pdf',
      `HTTP ${kEdit.status} ${JSON.stringify(kEdit.body).slice(0, 140)}`);
   // 下载分配 (任务计划 2026-12-15): 双空 = 回全员; 写后整行回显 assign/canDownload 两新键
   const kAssign = await j(adm.cookie, 'kbfile/assign', { method: 'POST',
      body: JSON.stringify({ id: kid, deptIds: [], userIds: [] }) });
   ok('kbfile/assign admin 双空分配 (回全员) → OK + row.assign/canDownload 在',
      kAssign.status === 200 && kAssign.body.code === 'OK'
      && kAssign.body.data?.row?.assign != null && kAssign.body.data?.row?.canDownload === true,
      `HTTP ${kAssign.status} ${JSON.stringify(kAssign.body).slice(0, 140)}`);
   const kDel = await j(adm.cookie, 'kbfile/delete?id=' + kid, { method: 'DELETE' });
   ok('kbfile/delete admin 删自己的行 (双语义腿一, 无需 deleteAny) → OK',
      kDel.status === 200 && kDel.body.code === 'OK',
      `HTTP ${kDel.status} ${JSON.stringify(kDel.body).slice(0, 140)}`);
   // l22acc (supplier 之外的无点内部账号? cruz 挂 business) 删不存在的行: 行存在性先于双语义 → KBF-0003
   const kDelGhost = await j(l22acc.cookie, 'kbfile/delete?id=999999', { method: 'DELETE' });
   ok('kbfile/delete 无点账号删不存在行 → KBF-0003 (端点无静态闸, 方法内行存在性先行)',
      kDelGhost.status === 200 && kDelGhost.body.code === 'KBF-0003',
      `HTTP ${kDelGhost.status} ${JSON.stringify(kDelGhost.body).slice(0, 140)}`);
}

console.log('\n— 公司资料树 (任务计划 2026-12-16): GET /api/kbfiletree 读键 + dir 三写 + tree-file 两写 —');
{
   // 读键壳形状 + supplier 整键不发 (denyBases=[supplier], 同 kbfiles 判据); 探针名带时间戳可反复跑
   const tName = '上线探针冒烟树' + Date.now();
   const tAdm = await j(adm.cookie, 'kbfiletree');
   const tSup = await j(l22acc.cookie, 'kbfiletree');
   ok('kbfiletree admin → 200 OK 壳形状 {rows,hiddenColumns}; supplier 基线整键不发 (rows=null)',
      tAdm.status === 200 && tAdm.body.code === 'OK' && Array.isArray(tAdm.body.data?.rows)
      && tAdm.body.data?.hiddenColumns != null && tSup.body.data?.rows === null,
      `HTTP ${tAdm.status} ${JSON.stringify(tAdm.body).slice(0, 140)}`);
   // dir-add: 写后返整树 (与读键 rows 逐字同形, 前端整键覆写); 新目录 id 最大在尾, 按名定位免踩既有行
   const tAdd = await j(adm.cookie, 'kbfile/dir-add', { method: 'POST',
      body: JSON.stringify({ name: tName }) });
   const tDir = (tAdd.body.data || []).find(d => d.name === tName);
   const tDirId = tDir?.id;
   ok('kbfile/dir-add admin 新增根目录 → OK + 写后整树含新目录 (id/parentId/name/files 四键)',
      tAdd.status === 200 && tAdd.body.code === 'OK' && tDirId != null
      && tDir?.parentId === null && Array.isArray(tDir?.files),
      `HTTP ${tAdd.status} ${JSON.stringify(tAdd.body).slice(0, 140)}`);
   const tRen = await j(adm.cookie, 'kbfile/dir-rename', { method: 'POST',
      body: JSON.stringify({ id: tDirId, name: tName + '(改)' }) });
   ok('kbfile/dir-rename admin 改名 → OK + 写后整树该行新名',
      tRen.status === 200 && tRen.body.code === 'OK'
      && (tRen.body.data || []).find(d => d.id === tDirId)?.name === tName + '(改)',
      `HTTP ${tRen.status} ${JSON.stringify(tRen.body).slice(0, 140)}`);
   // tree-file-add: 只收上传通道落盘后的元数据 (冒烟用探针 path, 盘上无件, 删除容忍缺件)
   const tFile = await j(adm.cookie, 'kbfile/tree-file-add', { method: 'POST',
      body: JSON.stringify({ dirId: tDirId, files: [{ path: 'kbfile/202610/deadbeefdead_tree.pdf',
         name: '冒烟树件.pdf', size: 1, type: 'application/pdf' }] }) });
   const tFileId = (tFile.body.data || []).find(d => d.id === tDirId)?.files?.[0]?.id;
   ok('kbfile/tree-file-add admin 登记 1 件 → OK + 写后整树该目录 files=1 (name=原文件名)',
      tFile.status === 200 && tFile.body.code === 'OK' && tFileId != null
      && (tFile.body.data || []).find(d => d.id === tDirId)?.files?.[0]?.name === '冒烟树件.pdf',
      `HTTP ${tFile.status} ${JSON.stringify(tFile.body).slice(0, 140)}`);
   // 根目录密码 (2026-12-17 追加): admin 设密 → 普通员工见 locked/files 空 → 错密 → 正密解锁 → 清密
   const tPwd = await j(adm.cookie, 'kbfile/dir-set-pwd', { method: 'POST',
      body: JSON.stringify({ id: tDirId, password: 'smoke2026' }) });
   ok('kbfile/dir-set-pwd admin 根目录设密码 → OK + 该行 hasPassword=true locked=false (创建人免密)',
      tPwd.status === 200 && tPwd.body.code === 'OK'
      && (tPwd.body.data || []).find(d => d.id === tDirId)?.hasPassword === true
      && (tPwd.body.data || []).find(d => d.id === tDirId)?.locked === false,
      `HTTP ${tPwd.status} ${JSON.stringify(tPwd.body).slice(0, 140)}`);
   const tPmLk = await j(pm.cookie, 'kbfiletree');
   const tPmDir = (tPmLk.body.data?.rows || []).find(d => d.id === tDirId);
   ok('kbfiletree 普通员工看锁根 → locked=true files 空 (服务端截断), createdByName 有值',
      tPmDir?.locked === true && (tPmDir?.files || []).length === 0
      && typeof tPmDir?.createdByName === 'string' && tPmDir.createdByName.length > 0,
      JSON.stringify(tPmDir || {}).slice(0, 140));
   const tWrong = await j(pm.cookie, 'kbfile/dir-unlock', { method: 'POST',
      body: JSON.stringify({ id: tDirId, password: 'wrong-1' }) });
   ok('kbfile/dir-unlock 错密码 → KBF-0020', tWrong.body.code === 'KBF-0020',
      JSON.stringify(tWrong.body).slice(0, 120));
   const tUnlock = await j(pm.cookie, 'kbfile/dir-unlock', { method: 'POST',
      body: JSON.stringify({ id: tDirId, password: 'smoke2026' }) });
   ok('kbfile/dir-unlock 正密码 → OK + 解锁视图该目录 files=1 locked=false',
      tUnlock.status === 200 && tUnlock.body.code === 'OK'
      && (tUnlock.body.data || []).find(d => d.id === tDirId)?.locked === false
      && ((tUnlock.body.data || []).find(d => d.id === tDirId)?.files || []).length === 1,
      `HTTP ${tUnlock.status} ${JSON.stringify(tUnlock.body).slice(0, 140)}`);
   const tSupUnlock = await j(l22acc.cookie, 'kbfile/dir-unlock', { method: 'POST',
      body: JSON.stringify({ id: tDirId, password: 'smoke2026' }) });
   ok('kbfile/dir-unlock supplier → AUTH-403 (防绕过读键 denyBases)',
      tSupUnlock.body.code === 'AUTH-403', JSON.stringify(tSupUnlock.body).slice(0, 120));
   const tClr = await j(adm.cookie, 'kbfile/dir-clear-pwd', { method: 'POST',
      body: JSON.stringify({ id: tDirId }) });
   ok('kbfile/dir-clear-pwd admin 清密码 → OK + hasPassword=false',
      tClr.status === 200 && tClr.body.code === 'OK'
      && (tClr.body.data || []).find(d => d.id === tDirId)?.hasPassword === false,
      `HTTP ${tClr.status} ${JSON.stringify(tClr.body).slice(0, 140)}`);
   // tree-file-remove 双语义: admin 删自己传的 (腿一, 无需 deleteAny); 行+盘双删 (盘缺件容忍)
   const tDel = await j(adm.cookie, 'kbfile/tree-file-remove', { method: 'POST',
      body: JSON.stringify({ id: tFileId }) });
   ok('kbfile/tree-file-remove admin 删自己的文件 (双语义腿一) → OK + 写后整树该目录 files 空',
      tDel.status === 200 && tDel.body.code === 'OK'
      && ((tDel.body.data || []).find(d => d.id === tDirId)?.files || []).length === 0,
      `HTTP ${tDel.status} ${JSON.stringify(tDel.body).slice(0, 140)}`);
   // dir-remove: 空目录物理删, 探针零残留 (冒烟档用完即删, 可反复跑)
   const tRm = await j(adm.cookie, 'kbfile/dir-remove', { method: 'POST',
      body: JSON.stringify({ id: tDirId }) });
   ok('kbfile/dir-remove admin 空目录物理删 → OK + 写后整树不含探针目录 (零残留)',
      tRm.status === 200 && tRm.body.code === 'OK'
      && !(tRm.body.data || []).some(d => d.id === tDirId),
      `HTTP ${tRm.status} ${JSON.stringify(tRm.body).slice(0, 140)}`);
}

console.log('\n— KB5 FileController 扩轨: 上传按 biz 分闸 + /file/preview inline 预览 —');
{
   // 分闸腿一: cruz (supplier 基线, 持 supplier.selfEdit) 过静态闸但方法内精判拒 —— 200 + AUTH-403 信封
   const f5 = new FormData(); f5.append('biz', 'kbfile');
   f5.append('file', new Blob([Buffer.from('KB5-SMOKE-BYTES')], { type: 'application/pdf' }), '冒烟资料.pdf');
   const crossResp = await fetch(B + 'file/upload', { method: 'POST', headers: { cookie: l22acc.cookie }, body: f5, signal: AbortSignal.timeout(15000) });
   const crossBody = await crossResp.json().catch(() => ({}));
   ok('file/upload biz=kbfile 以 supplier 基线 (持 supplier.selfEdit 过静态闸) → 方法内分闸 AUTH-403 (kbfile 域要 kbfile.upload, 不串域)',
      crossResp.status === 200 && crossBody.code === 'AUTH-403',
      `HTTP ${crossResp.status} ${JSON.stringify(crossBody).slice(0, 140)}`);
   // 分闸腿二: admin 有点 → 落 kbfile/ 目录
   const f5a = new FormData(); f5a.append('biz', 'kbfile');
   f5a.append('file', new Blob([Buffer.from('KB5-ADMIN-BYTES')], { type: 'application/pdf' }), '冒烟公司资料.pdf');
   const kbUp = await fetch(B + 'file/upload', { method: 'POST', headers: { cookie: adm.cookie }, body: f5a, signal: AbortSignal.timeout(15000) });
   const kbUpBody = await kbUp.json().catch(() => ({}));
   const kbPath = kbUpBody?.data?.path || '';
   ok('file/upload biz=kbfile admin (kbfile.upload) → OK 且 path 形如 kbfile/yyyymm/12hex_原名.pdf (BIZ 白名单第 7 域)',
      kbUp.status === 200 && kbUpBody.code === 'OK' && /^kbfile\/\d{6}\/[0-9a-f]{12}_.+\.pdf$/.test(kbPath),
      `HTTP ${kbUp.status} ${JSON.stringify(kbUpBody).slice(0, 140)}`);
   // preview: kbfile 域登录即可读 (Q6 全员可读) —— inline 头 + 原字节, 与 download attachment 相区分
   const kbPrev = await fetch(B + 'file/preview?path=' + encodeURIComponent(kbPath), { headers: { cookie: l22acc.cookie }, signal: AbortSignal.timeout(15000) });
   ok('file/preview kbfile 件以 supplier 基线 → 200 inline + 原字节 (归属闸扩域: kbfile 登录即可读, 无点要求)',
      kbPrev.status === 200 && (kbPrev.headers.get('content-disposition') || '').includes('inline')
      && (await kbPrev.text()) === 'KB5-ADMIN-BYTES',
      `HTTP ${kbPrev.status} CD=${kbPrev.headers.get('content-disposition')}`);
   const kbDown = await fetch(B + 'file/download?path=' + encodeURIComponent(kbPath), { headers: { cookie: l22acc.cookie }, signal: AbortSignal.timeout(15000) });
   ok('file/download 同一 kbfile 件 → attachment (下载行为不因 preview 端点变化)',
      kbDown.status === 200 && (kbDown.headers.get('content-disposition') || '').includes('attachment'),
      `HTTP ${kbDown.status} CD=${kbDown.headers.get('content-disposition')}`);
   // zip 打包下载 (2026-12-16 公司资料分配测后改单): 真件入行 → GET file/zip 一包 → 删行清理
   const zipRow = await j(adm.cookie, 'kbfile/save', { method: 'POST',
      body: JSON.stringify({ title: 'KB5 zip 冒烟资料', cat: '制度定稿',
         files: [{ path: kbPath, name: '冒烟公司资料.pdf', size: 15, type: 'application/pdf' }] }) });
   const zipId = zipRow.body.data?.row?.id;
   const zipResp = await fetch(B + 'file/zip?biz=kbfile&id=' + zipId, { headers: { cookie: l22acc.cookie }, signal: AbortSignal.timeout(15000) });
   ok('file/zip biz=kbfile 未分配行 → 200 application/zip attachment (SPI 域闸与单件同源)',
      zipResp.status === 200 && (zipResp.headers.get('content-type') || '').includes('application/zip')
      && (zipResp.headers.get('content-disposition') || '').includes('attachment'),
      `HTTP ${zipResp.status} CT=${zipResp.headers.get('content-type')}`);
   await j(adm.cookie, 'kbfile/delete?id=' + zipId, { method: 'DELETE' });
   // 旧六域闸零变化: supplier 件 preview 判该域写点 —— cruz 持 supplier.selfEdit 放行 (六域判法不动)
   const f5s = new FormData(); f5s.append('biz', 'supplier');
   f5s.append('file', new Blob([Buffer.from('KB5-SUP-BYTES')], { type: 'application/pdf' }), '冒烟执照KB5.pdf');
   const supUp = await fetch(B + 'file/upload', { method: 'POST', headers: { cookie: adm.cookie }, body: f5s, signal: AbortSignal.timeout(15000) });
   const supUpBody = await supUp.json().catch(() => ({}));
   const supPath = supUpBody?.data?.path || '';
   const supPrev = await fetch(B + 'file/preview?path=' + encodeURIComponent(supPath), { headers: { cookie: l22acc.cookie }, signal: AbortSignal.timeout(15000) });
   ok('file/preview supplier 件以 cruz (持 supplier.selfEdit) → 200 inline (旧六域 preview 与 download 同闸不放松)',
      supPrev.status === 200 && (supPrev.headers.get('content-disposition') || '').includes('inline'),
      `HTTP ${supPrev.status} CD=${supPrev.headers.get('content-disposition')}`);
}

console.log('\n— 委托授权 (V161 demo 链): wangtingwei = 吴主管 (hr 载体 team 三点 ∧ SEED-TECH.leader_emp_id) 查成员 / 可授 / 换绑李四 → employee —');
{
  // 本段登记 team 域三端点 (GET team/members · team/assignable-roles · POST team/rebind-role;
  // 读 = 圈人点闸自查 [非持 act:team.assign → AUTH-403] + leader 子树并集, 写 = @RequiresPoint team.assign)。
  // demo 链由 V161 4b/4c 播种: hr 载体 ⊇ employee 载体 (正例点集判据), employee delegatable:true;
  // 重放语义: 首遍把李四真换到 employee (oper_log 落「角色: 旧→新」), 再遍同角色 = 无变更幂等 OK。
  const wt = await login('wangtingwei', PASS_);
  const mem = await j(wt.cookie, 'team/members');
  const rows = mem.body.data?.rows || [];
  ok('team/members wangtingwei (持点 ∧ leader) → 200, 行含李四 (seed_apr02, 技术部路径) 与本人',
     mem.status === 200 && mem.body.code === 'OK'
     && rows.some(r => r.username === 'seed_apr02' && r.nickname === '李四'
         && String(r.deptPath || '').includes('技术部'))
     && rows.some(r => r.username === 'wangtingwei'),
     `HTTP ${mem.status} ${JSON.stringify(mem.body).slice(0, 160)}`);
  const roles = await j(wt.cookie, 'team/assignable-roles');
  const roleRows = roles.body.data?.rows || [];
  ok('team/assignable-roles → employee 在列 (delegatable:true ∧ 点集 ⊆ hr), 敏感族角色 (sysadmin 等) 不在',
     roles.status === 200 && roleRows.some(r => r.key === 'employee')
     && roleRows.every(r => !['admin', 'gm', 'hr'].includes(r.key)),
     `HTTP ${roles.status} ${JSON.stringify(roles.body).slice(0, 160)}`);
  const li4 = rows.find(r => r.username === 'seed_apr02');
  const emp = roleRows.find(r => r.key === 'employee');
  const re = await j(wt.cookie, 'team/rebind-role', { method: 'POST',
     body: JSON.stringify({ userId: li4?.userId, roleId: emp?.id }) });
  ok('team/rebind-role 李四 → employee (首遍真换绑, 再遍同角色幂等) → OK',
     re.status === 200 && re.body.code === 'OK',
     `HTTP ${re.status} ${JSON.stringify(re.body).slice(0, 160)}`);
  const denied = await j(pm.cookie, 'team/members');
  ok('team/members 无点账号 (pm 基线不持 team.assign) → AUTH-403 信封 (圈人读闸自查)',
     denied.status === 200 && denied.body.code === 'AUTH-403',
     `HTTP ${denied.status} ${JSON.stringify(denied.body).slice(0, 120)}`);
}

console.log('\n— 任务中心 (V188/V189): GET /api/tasks 三视图 + 下发→完成/撤回当事人闸 —');
{
  // 任务行没有删除端点 (设计如此): 本段收尾把自建行推到完成/撤回终态, 提醒计划随终态作废,
  // 行留痕属预期 (同结算申请段「跑后留痕属预期」)。关键字带本次运行时间戳 → 列表与统计卡
  // 断言只落在本段自建行, 反复跑互不干扰。下发一次 = 每人一行 (同批共享 batchNo)。
  const tag = '冒烟任务' + Date.now();
  const two = (n) => String(n).padStart(2, '0');
  const d3 = new Date(Date.now() + 3 * 86400e3);
  const due = `${d3.getFullYear()}-${two(d3.getMonth() + 1)}-${two(d3.getDate())} `
    + `${two(d3.getHours())}:${two(d3.getMinutes())}`;
  const kw = (extra) => 'tasks?keyword=' + encodeURIComponent(tag) + extra;

  // 选人控件数据源 (登录即可读): 候选表反查 pm/fin 的 sys_user.id (登录回执 me 不带 id)
  const cand = await j(pm.cookie, 'approval/candidates');
  const people = cand.body.data?.rows || [];
  const meId = people.find(x => x.displayName === pm.me.nickname)?.id;
  const targetId = people.find(x => x.enabled && x.displayName === fin.me.nickname)?.id;
  ok('approval/candidates pm → 登录即可读 (任务选人控件同源): 行含 id/displayName/enabled',
     cand.status === 200 && cand.body.code === 'OK' && people.length > 0
       && people.every(x => x.id != null && x.displayName != null && typeof x.enabled === 'boolean'),
     `HTTP ${cand.status} ${JSON.stringify(cand.body).slice(0, 140)}`);

  const empty = await j(pm.cookie, kw('&tab=init'));
  ok('GET /api/tasks 壳 {rows,hiddenColumns,counts}: 未命中关键字 → 零行 + 三卡归零',
     empty.status === 200 && empty.body.code === 'OK' && Array.isArray(empty.body.data?.rows)
       && empty.body.data.rows.length === 0 && empty.body.data.hiddenColumns != null
       && empty.body.data.counts?.pending === 0 && empty.body.data.counts?.dueSoon === 0
       && empty.body.data.counts?.overdue === 0,
     `HTTP ${empty.status} ${JSON.stringify(empty.body).slice(0, 160)}`);

  const badTab = await j(pm.cookie, 'tasks?tab=bogus');
  const badStatus = await j(pm.cookie, 'tasks?status=9');
  ok('GET /api/tasks 不认识的 tab / status → TASK-1019 (不静默回落成某视图)',
     badTab.body.code === 'TASK-1019' && badStatus.body.code === 'TASK-1019',
     JSON.stringify([badTab.body.code, badStatus.body.code]));

  // 下发: 一人一行; 提醒规则「截止前 2 天」的 fire_at 在 1 天后 (未过期 → 计划行落地)
  const send = await j(pm.cookie, 'task/dispatch', { method: 'POST', body: JSON.stringify({
    title: tag, description: '冒烟下发', priority: '3', dueAt: due,
    assigneeIds: [String(targetId)], reminders: [{ position: '1', value: '2', unit: '3' }] }) });
  const taskId = send.body.data?.rows?.[0]?.id;
  const row0 = send.body.data?.rows?.[0] || {};
  ok('task/dispatch pm → 目标人 → OK 一行回执 (进行中 / 紧急 / 批号 TK-* / 双方姓名快照 / self=false)',
     send.status === 200 && send.body.code === 'OK' && send.body.data?.rows?.length === 1
       && row0.status === 1 && row0.statusText === '进行中' && row0.priority === 3
       && row0.initiatorName === pm.me.nickname && row0.assigneeName === fin.me.nickname
       && row0.self === false && /^TK-\d+$/.test(row0.batchNo || ''),
     `HTTP ${send.status} ${JSON.stringify(send.body).slice(0, 200)}`);
  ok('task/dispatch 提醒计划随行带出 (「截止前 2 天」一条, 文案服务端合成, 未发出)',
     row0.reminders?.length === 1 && row0.reminders[0].text === '截止前 2 天'
       && row0.reminders[0].sent === false && !!row0.reminders[0].fireAt,
     JSON.stringify(row0.reminders));

  const recvView = await j(fin.cookie, kw('&tab=recv'));
  ok('目标人 tab=recv 看到这条 + 统计卡随视图 (未完成 1 / 临期 0 / 逾期 0)',
     (recvView.body.data?.rows || []).some(r => r.id === taskId)
       && recvView.body.data?.counts?.pending === 1 && recvView.body.data?.counts?.dueSoon === 0
       && recvView.body.data?.counts?.overdue === 0,
     JSON.stringify(recvView.body.data?.counts));

  // 当事人闸: 完成认目标人, 撤回/编辑认发起人 —— admin 也不免 (与功能点无关)
  const c1 = await j(pm.cookie, 'task/complete', { method: 'POST',
    body: JSON.stringify({ id: String(taskId), note: '越权完成' }) });
  const r1 = await j(fin.cookie, 'task/retract', { method: 'POST',
    body: JSON.stringify({ id: String(taskId), reason: '越权撤回' }) });
  const e1 = await j(fin.cookie, 'task/edit', { method: 'POST',
    body: JSON.stringify({ id: String(taskId), title: tag + '越权改' }) });
  ok('越权三向: 非目标人完成 TASK-1009 / 非发起人撤回 TASK-1008 / 非发起人编辑 TASK-1011',
     c1.body.code === 'TASK-1009' && r1.body.code === 'TASK-1008' && e1.body.code === 'TASK-1011',
     JSON.stringify([c1.body.code, r1.body.code, e1.body.code]));

  const done = await j(fin.cookie, 'task/complete', { method: 'POST',
    body: JSON.stringify({ id: String(taskId), note: '冒烟完成备注' }) });
  const doneRow = done.body.data?.rows?.[0] || {};
  ok('task/complete 目标人 → OK (已完成 / 备注落库 / 已完成时刻 / 未发提醒计划随终态作废)',
     done.body.code === 'OK' && doneRow.status === 2 && doneRow.statusText === '已完成'
       && doneRow.completeNote === '冒烟完成备注' && !!doneRow.completedAt
       && (doneRow.reminders || []).length === 0,
     `HTTP ${done.status} ${JSON.stringify(done.body).slice(0, 200)}`);
  const afterDone = await j(pm.cookie, kw('&tab=init&status=2'));
  ok('完成后发起人 tab=init&status=2 → 1 行, 统计卡未完成归零 (统计卡不随状态筛选)',
     afterDone.body.code === 'OK' && afterDone.body.data?.rows?.length === 1
       && afterDone.body.data.counts.pending === 0,
     JSON.stringify(afterDone.body.data?.counts));
  const c2 = await j(fin.cookie, 'task/complete', { method: 'POST',
    body: JSON.stringify({ id: String(taskId) }) });
  const r2 = await j(pm.cookie, 'task/retract', { method: 'POST',
    body: JSON.stringify({ id: String(taskId) }) });
  ok('终态后一切动作拒: 再完成 / 再撤回 → TASK-1010 (完成是终态, 无验收无撤销)',
     c2.body.code === 'TASK-1010' && r2.body.code === 'TASK-1010',
     JSON.stringify([c2.body.code, r2.body.code]));

  // 组下发 = 每人一份独立任务 (同一批号): 目标人 + 自己各一行 → 整批撤回
  const batch = await j(pm.cookie, 'task/dispatch', { method: 'POST', body: JSON.stringify({
    title: tag + '批', assigneeIds: [String(targetId), String(meId)], reminders: [] }) });
  const bRows = batch.body.data?.rows || [];
  const batchNo = bRows[0]?.batchNo;
  ok('task/dispatch 组下发 → 2 行同批 (batchTotal=2, 自己那行 self=true; 无截止时间 = 零提醒计划)',
     batch.body.code === 'OK' && bRows.length === 2 && bRows.every(r => r.batchNo === batchNo)
       && bRows.every(r => r.batchTotal === 2 && (r.reminders || []).length === 0)
       && bRows.filter(r => r.self === true).length === 1,
     JSON.stringify(bRows.map(r => ({ id: r.id, self: r.self, total: r.batchTotal }))));

  // 整批撤回按「我发起的」收窄: 非发起人拿同一批号查不到行 → TASK-1018 (不泄露批次存在性)
  const bDenied = await j(fin.cookie, 'task/retract', { method: 'POST',
    body: JSON.stringify({ batchNo, reason: '越权' }) });
  const bBack = await j(pm.cookie, 'task/retract', { method: 'POST',
    body: JSON.stringify({ batchNo, reason: '冒烟整批撤回' }) });
  const bBackRows = bBack.body.data?.rows || [];
  ok('task/retract batchNo: 非发起人 → TASK-1018 / 发起人 → 整批 2 行已撤回 + 原因',
     bDenied.body.code === 'TASK-1018' && bBack.body.code === 'OK' && bBackRows.length === 2
       && bBackRows.every(r => r.status === 3 && r.statusText === '已撤回'
           && r.retractReason === '冒烟整批撤回'),
     JSON.stringify([bDenied.body.code, bBack.body.code, bBackRows.map(r => r.status)]));
  const bAgain = await j(pm.cookie, 'task/retract', { method: 'POST',
    body: JSON.stringify({ batchNo }) });
  ok('task/retract 同一批再撤 → TASK-1018 (该批次没有可撤回的任务)',
     bAgain.body.code === 'TASK-1018', JSON.stringify(bAgain.body).slice(0, 140));

  // 入参闸: 空标题 / 没选人 / 目标人不存在 (整单拒) / 提醒规则越界 / 期望时间格式
  const g1 = await j(pm.cookie, 'task/dispatch', { method: 'POST',
    body: JSON.stringify({ title: ' ', assigneeIds: [String(targetId)] }) });
  const g2 = await j(pm.cookie, 'task/dispatch', { method: 'POST',
    body: JSON.stringify({ title: tag, assigneeIds: [] }) });
  const g3 = await j(pm.cookie, 'task/dispatch', { method: 'POST',
    body: JSON.stringify({ title: tag, assigneeIds: ['999999'] }) });
  const g4 = await j(pm.cookie, 'task/dispatch', { method: 'POST', body: JSON.stringify({
    title: tag, dueAt: due, assigneeIds: [String(targetId)],
    reminders: [{ position: '1', value: '0', unit: '3' }] }) });
  const g5 = await j(pm.cookie, 'task/dispatch', { method: 'POST',
    body: JSON.stringify({ title: tag, dueAt: '2026-13-45', assigneeIds: [String(targetId)] }) });
  ok('task/dispatch 入参闸: TASK-1001 / TASK-1004 / TASK-1005 / TASK-1014 / TASK-1006',
     g1.body.code === 'TASK-1001' && g2.body.code === 'TASK-1004' && g3.body.code === 'TASK-1005'
       && g4.body.code === 'TASK-1014' && g5.body.code === 'TASK-1006',
     JSON.stringify([g1.body.code, g2.body.code, g3.body.code, g4.body.code, g5.body.code]));
  const noHalf = await j(pm.cookie, kw('&tab=init'));
  ok('入参闸零残留: 关键字视图只剩 3 行终态 (1 完成 + 2 撤回), 无一进行中半批行',
     (noHalf.body.data?.rows || []).length === 3
       && noHalf.body.data.rows.every(r => r.status !== 1),
     JSON.stringify((noHalf.body.data?.rows || []).map(r => r.status)));

  // 「全部任务」= 功能点 act:task.manage (读键 task 只管键发不发, 视图开不开是点的事)
  const allDenied = await j(biz.cookie, 'tasks?tab=all');
  const allOk = await j(adm.cookie, 'tasks?tab=all');
  ok('tab=all: 商务 (无 act:task.manage) → TASK-1015 / admin (V189 授权) → OK',
     allDenied.body.code === 'TASK-1015' && allOk.body.code === 'OK'
       && Array.isArray(allOk.body.data?.rows),
     JSON.stringify([allDenied.body.code, allOk.body.code]));

  const supList = await j(l22acc.cookie, 'tasks?tab=recv');
  ok('supplier 基线整键不发: rows=null 且 counts=null (denyBases=[supplier], 不发数字)',
     supList.status === 200 && supList.body.code === 'OK' && supList.body.data?.rows === null
       && supList.body.data?.counts === null,
     `HTTP ${supList.status} ${JSON.stringify(supList.body).slice(0, 160)}`);
}


console.log('\n— 工作汇报 (V203/V286): GET /api/work-report 三视图 + 提交→覆盖 + 日报结算读 —');
{
  // 纯台账无删除端点 (设计如此): 提交跑后留痕属预期。周期 = 当日 17:50 – 次日 17:50
  // (服务端解析, 端点不收日期 —— 交错周期暗道不存在); 同周期重复提交 = 覆盖 (id 不变)。
  // 汇报对象 id 用 approval/candidates 反查 (选人控件同源, 登录即可读)。
  const cand = await j(adm.cookie, 'approval/candidates');
  const people = cand.body.data?.rows || [];
  const adminId = people.find(x => x.enabled && x.displayName === adm.me.nickname)?.id;
  const pmId = people.find(x => x.enabled && x.displayName === pm.me.nickname)?.id;

  const today = await j(adm.cookie, 'work-report?tab=today');
  ok('GET /api/work-report?tab=today → OK 壳 {rows,context}: 周期文案 + 是否已交 + 默认汇报对象 + 窗口状态行',
     today.status === 200 && today.body.code === 'OK' && Array.isArray(today.body.data?.rows)
       && typeof today.body.data?.context?.submitted === 'boolean'
       && !!today.body.data?.context?.periodText
       && typeof today.body.data?.context?.windowState === 'string'
       && typeof today.body.data?.context?.dueDateText === 'string',
     `HTTP ${today.status} ${JSON.stringify(today.body).slice(0, 140)}`);

  const bad1 = await j(adm.cookie, 'work-report/submit', { method: 'POST',
    body: JSON.stringify({ today: ' ' }) });
  const bad2 = await j(adm.cookie, 'work-report/submit', { method: 'POST',
    body: JSON.stringify({ today: '冒烟日报', receiverIds: [] }) });
  ok('submit 入参闸: REPORT-1001 今日工作留空 / REPORT-1003 没选汇报对象',
     bad1.body.code === 'REPORT-1001' && bad2.body.code === 'REPORT-1003',
     JSON.stringify([bad1.body.code, bad2.body.code]));

  const sub1 = await j(adm.cookie, 'work-report/submit', { method: 'POST', body: JSON.stringify({
    today: '冒烟日报 ' + Date.now(), plan: '明天再说', others: '',
    receiverIds: [String(pmId)] }) });
  const id1 = sub1.body.data?.id;
  ok('submit admin → 首交 OK (行带周期/汇报对象快照)',
     sub1.body.code === 'OK' && !!id1 && sub1.body.data?.receivers?.[0]?.id === pmId,
     JSON.stringify(sub1.body).slice(0, 160));
  const sub2 = await j(adm.cookie, 'work-report/submit', { method: 'POST', body: JSON.stringify({
    today: '冒烟日报覆盖 ' + Date.now(), receiverIds: [String(pmId)] }) });
  ok('submit 同周期重复提交 → 覆盖 (id 不变, 内容换新)',
     sub2.body.code === 'OK' && sub2.body.data?.id === id1
       && String(sub2.body.data?.today || '').startsWith('冒烟日报覆盖'),
     JSON.stringify(sub2.body).slice(0, 160));

  // 提交通知链路 (V211 刀补): 重复提交每次都通知 —— 收件侧 /api/messages 可见
  // (log 留痕的落库断言在 WorkReportFlowTest 集成测试, 留痕表无 HTTP 面)
  const notices = await j(pm.cookie, 'messages');
  const noticeRows = (notices.body.data?.rows || []).filter(r => r.type === 'report_submitted');
  ok('提交通知落库可见: pm /api/messages 收 report_submitted ≥2 条 (link=/reports, 内容带提交人)',
     notices.body.code === 'OK' && noticeRows.length >= 2
       && noticeRows.every(r => r.link === '/reports')
       && noticeRows.every(r => String(r.title || '').length > 0
         && String(r.body || '').includes('提交了')),
     JSON.stringify(noticeRows.slice(0, 2)).slice(0, 200));

  const cfg = await j(adm.cookie, 'work-report/receiver-cfg', { method: 'POST',
    body: JSON.stringify({ receiverIds: [String(pmId)] }) });
  const today2 = await j(adm.cookie, 'work-report?tab=today');
  ok('receiver-cfg 保存后 today 上下文带默认汇报对象',
     cfg.body.code === 'OK' && today2.body.data?.context?.receiverCfg?.[0]?.id === pmId,
     JSON.stringify(today2.body.data?.context).slice(0, 160));

  const mine = await j(adm.cookie, 'work-report?tab=mine');
  ok('tab=mine → 我的提交历史含当期行',
     mine.body.code === 'OK' && (mine.body.data?.rows || []).some(r => r.id === id1),
     JSON.stringify(mine.body).slice(0, 140));

  const rcv = await j(pm.cookie, 'work-report?tab=received');
  ok('tab=received → 汇报对象 (pm) 收到 admin 的当期行',
     rcv.body.code === 'OK' && (rcv.body.data?.rows || []).some(r => r.id === id1),
     JSON.stringify(rcv.body).slice(0, 140));

  // 2026-12-24 升个人中心一级菜单配套: 全员/部门视图 (部门范围走角色权限配置) 与白名单管理面
  const allRead = await j(adm.cookie, 'work-report?tab=all&page=1&size=20');
  ok('GET /api/work-report?tab=all → 分页壳 rows{total,page,size,rows} + access 旗标 (admin 恒通)',
     allRead.body.code === 'OK'
       && typeof allRead.body.data?.access?.canViewAll === 'boolean'
       && typeof allRead.body.data?.access?.canViewDept === 'boolean'
       && typeof allRead.body.data?.access?.deptAll === 'boolean'
       && Array.isArray(allRead.body.data?.access?.deptIds)
       && typeof allRead.body.data?.rows?.total === 'number'
       && Array.isArray(allRead.body.data?.rows?.rows)
       && allRead.body.data.rows.rows.every(r => typeof r.departmentName === 'string')
       && allRead.body.data.rows.rows.some(r => r.id === id1),
     JSON.stringify(allRead.body).slice(0, 180));
  const pmAll = await j(pm.cookie, 'work-report?tab=all');
  ok('tab=all 权限点闸: pm 无 report.viewAll → REPORT-1020',
     pmAll.body.code === 'REPORT-1020', JSON.stringify(pmAll.body.code));
  const pmDept = await j(pm.cookie, 'work-report?tab=dept');
  ok('tab=dept 未授权 → REPORT-1021', pmDept.body.code === 'REPORT-1021', JSON.stringify(pmDept.body.code));
  const adminDept = await j(adm.cookie, 'work-report?tab=dept&page=1&size=20');
  ok('tab=dept admin: deptAll=true 全部门可查 + 可带 departmentId 筛选',
     adminDept.body.code === 'OK' && adminDept.body.data?.access?.deptAll === true
       && Array.isArray(adminDept.body.data?.rows?.rows),
     JSON.stringify(adminDept.body).slice(0, 160));

  const wl = await j(adm.cookie, 'work-report/whitelist');
  const wlCands = await j(adm.cookie, 'work-report/whitelist-candidates');
  const wlEmp = (wlCands.body.data?.rows || [])[0]?.employeeId;
  ok('GET /work-report/whitelist + 候选 → OK 壳 rows 数组', wl.body.code === 'OK'
     && Array.isArray(wl.body.data?.rows)
     && wlCands.body.code === 'OK' && Array.isArray(wlCands.body.data?.rows), 
     JSON.stringify(wl.body).slice(0, 140));
  if (wlEmp) {
    await j(adm.cookie, 'work-report/whitelist/remove', { method: 'POST',
      body: JSON.stringify({ employeeId: String(wlEmp) }) }); // 清上次冒烟残留 (非白名单 1025 无害)
    const wlAdd = await j(adm.cookie, 'work-report/whitelist/add', { method: 'POST',
      body: JSON.stringify({ employeeId: String(wlEmp), reason: '冒烟' }) });
    const wlRem = await j(adm.cookie, 'work-report/whitelist/remove', { method: 'POST',
      body: JSON.stringify({ employeeId: String(wlEmp) }) });
    ok('POST /work-report/whitelist/add|remove → OK', wlAdd.body.code === 'OK' && wlRem.body.code === 'OK',
       JSON.stringify([wlAdd.body.code, wlRem.body.code]));
  } else {
    ok('白名单候选员工非空 (冒烟夹具)', false, 'whitelist-candidates 空');
  }

  const statsGone = await j(adm.cookie, 'work-report?tab=stats');
  ok('旧全员统计 tab=stats 已下线 → 查询参数拒 REPORT-1007',
     statsGone.body.code === 'REPORT-1007', JSON.stringify(statsGone.body.code));

  const settleGroups = await j(adm.cookie, 'attendance/groups/options');
  const settleGroupId = String((settleGroups.body.data?.rows || [])[0]?.id || '1');
  const settle = await j(adm.cookie,
    `report-settle?year=2026&month=10&groupId=${encodeURIComponent(settleGroupId)}`);
  const settleRow = (settle.body.data?.rows || [])[0];
  ok('GET /api/report-settle → OK 壳 rows[0] = 组周期月视图 {year,month,status,rows[]}',
     settle.body.code === 'OK' && settleRow?.year === 2026 && settleRow?.month === 10
       && Array.isArray(settleRow?.rows),
     `HTTP ${settle.status} ${JSON.stringify(settle.body).slice(0, 160)}`);
  const settleDenied = await j(pm.cookie,
    `report-settle?year=2026&month=10&groupId=${encodeURIComponent(settleGroupId)}`);
  ok('日报结算查看点: pm (无 report.settle.view) → REPORT-1019',
     settleDenied.body.code === 'REPORT-1019', JSON.stringify(settleDenied.body.code));
  const recalcBefore = await j(adm.cookie, 'work-report/settle/recalc', { method: 'POST',
    body: JSON.stringify({ groupId: settleGroupId, year: 2026, month: 10 }) });
  ok('POST /api/work-report/settle/recalc 早于起算月 → REPORT-1012',
     recalcBefore.body.code === 'REPORT-1012', JSON.stringify(recalcBefore.body.code));

  const supList = await j(l22acc.cookie, 'work-report?tab=mine');
  ok('supplier 基线整键不发: rows/context/access 三格 null (denyBases=[supplier], 不发数字)',
     supList.status === 200 && supList.body.code === 'OK' && supList.body.data?.rows === null
       && supList.body.data?.context === null && supList.body.data?.access === null,
     `HTTP ${supList.status} ${JSON.stringify(supList.body).slice(0, 160)}`);
}

console.log('\n— 员工标签已挂名单读端点 (杂项修复刀2): GET /org/employee-labels/{id}/employees —');
{
  // 挂人抽屉打开预勾选用; 只读零残留。查无/非数字 id 折空集 (不抛), 现有标签回 {rows: [...]}。
  const labels = await j(adm.cookie, 'org/employee-labels');
  const first = (labels.body.data?.rows || [])[0];
  ok('employee-labels 列表可读 (取首标签做夹具)', labels.body.code === 'OK' && !!first,
     `HTTP ${labels.status} ${JSON.stringify(labels.body).slice(0, 160)}`);
  if (first) {
    const bound = await j(adm.cookie, `org/employee-labels/${first.id}/employees`);
    ok('已挂名单端点 → {rows:[id...]} 形状', bound.body.code === 'OK'
       && Array.isArray(bound.body.data?.rows),
       `HTTP ${bound.status} ${JSON.stringify(bound.body).slice(0, 160)}`);
  }
  const nonNum = await j(adm.cookie, 'org/employee-labels/abc/employees');
  ok('非数字 id → 空 rows (不 500)', nonNum.body.code === 'OK'
     && Array.isArray(nonNum.body.data?.rows) && nonNum.body.data.rows.length === 0,
     `HTTP ${nonNum.status} ${JSON.stringify(nonNum.body).slice(0, 160)}`);
  const missing = await j(adm.cookie, 'org/employee-labels/99999999/employees');
  ok('不存在标签 → 空 rows (查无即空)', missing.body.code === 'OK'
     && Array.isArray(missing.body.data?.rows) && missing.body.data.rows.length === 0,
     `HTTP ${missing.status} ${JSON.stringify(missing.body).slice(0, 160)}`);
}

console.log('\n— 实时事件流 (SSE, 实时事件刀): GET /api/events 建连收首帧 —');
{
  // 只验连通与首帧: 事件不带内容 (前端收信号自行重拉), 冒烟不等任何业务事件
  const anon = await fetch(B + 'events', { signal: AbortSignal.timeout(8000) }).catch(() => null);
  ok('匿名 GET /api/events → 401 (会话鉴权, 不进 controller)',
     anon?.status === 401, `HTTP ${anon?.status}`);
  const resp = await fetch(B + 'events', {
    headers: { cookie: adm.cookie },
    signal: AbortSignal.timeout(8000),
  });
  const reader = resp.body?.getReader();
  let text = '';
  let readErr = '';
  const decoder = new TextDecoder();
  // 读首块; 注释帧与后续心跳可能分块到达, 最多续读 3 次避免抖动
  try {
    for (let i = 0; reader && i < 3 && !text.startsWith(':'); i++) {
      const chunk = await reader.read();
      if (chunk.done) break;
      text += decoder.decode(chunk.value, { stream: true });
    }
  } catch (e) {
    readErr = String(e?.message || e);  // 超时/断流: 记进断言附注, 不吞成空白
  }
  await reader?.cancel().catch(() => {});  // 读到首帧即主动断开, 不留长连
  ok('SSE /api/events 建连并收到首帧 (注释行 : connected)',
     resp.status === 200 && text.startsWith(':'),
     `HTTP ${resp.status} first=${JSON.stringify(text.slice(0, 40))}${readErr ? ' err=' + readErr : ''}`);
}

// ============================================================================
// 环节计价配置大改 (V297, 2026-12-15 落地): 配置面聚合读 + 六个写端点登记
//   读: GET /api/pricingConfig (ReadGate 过闸) → rows {customerStages,factors,templates}
//   写: POST /api/pricingConfig/{customerStageSave,customerStageDel,factorSave,factorDel,
//       templateSave,templateDel} (权限点复用 dict)
// ============================================================================
console.log('\n— V297 环节计价配置面 (客户环节字典 / 因子池 / 组合模板库) —');
r = await j(adm.cookie, 'pricingConfig');
ok('GET /api/pricingConfig 读通: rows 三键齐全, 种子两因子 (data_type/unit) + 默认模板在位',
   r.status === 200 && r.body.code === 'OK'
     && Array.isArray(r.body.data?.rows?.customerStages)
     && Array.isArray(r.body.data?.rows?.factors)
     && Array.isArray(r.body.data?.rows?.templates)
     && (r.body.data.rows.factors || []).some(f => f.code === 'data_type')
     && (r.body.data.rows.templates || []).some(t => t.name === '数据类型×单位'),
   JSON.stringify(r.body).slice(0, 200));

r = await j(adm.cookie, 'pricingConfig/factorSave', { method: 'POST', body: { code: 'smoke_f', label: '冒烟因子', dictType: 'unit' } });
const smokeFactor = (r.body.data?.factors || []).find(f => f.code === 'smoke_f');
ok('POST /api/pricingConfig/factorSave 新增因子 → 返全量快照含 smoke_f',
   r.status === 200 && r.body.code === 'OK' && !!smokeFactor, JSON.stringify(r.body).slice(0, 160));
r = await j(adm.cookie, 'pricingConfig/factorSave', { method: 'POST', body: { id: smokeFactor?.id, code: 'smoke_f_x', label: '冒烟因子', dictType: 'unit' } });
ok('因子 code 稳定标识不可改 → PRJ-0053', r.body.code === 'PRJ-0053', JSON.stringify(r.body).slice(0, 160));
r = await j(adm.cookie, 'pricingConfig/factorDel', { method: 'POST', body: { id: smokeFactor?.id } });
ok('POST /api/pricingConfig/factorDel 删未引用因子 → OK',
   r.body.code === 'OK', JSON.stringify(r.body).slice(0, 160));

r = await j(adm.cookie, 'pricingConfig/customerStageSave', { method: 'POST', body: { name: '冒烟客户环节', stages: ['标注'] } });
const smokeStage = (r.body.data?.customerStages || []).find(x => x.name === '冒烟客户环节');
ok('POST /api/pricingConfig/customerStageSave 新增客户环节 → 返快照含该项',
   r.body.code === 'OK' && !!smokeStage, JSON.stringify(r.body).slice(0, 160));

r = await j(adm.cookie, 'pricingConfig/templateSave', { method: 'POST', body: { name: '冒烟模板', factorCodes: ['data_type'] } });
const smokeTpl = (r.body.data?.templates || []).find(t => t.name === '冒烟模板');
ok('POST /api/pricingConfig/templateSave 新增组合模板 → 返快照含该项',
   r.body.code === 'OK' && !!smokeTpl, JSON.stringify(r.body).slice(0, 160));

// 烟测不留痕: 逆依赖序清理 (模板 → 客户环节)
await j(adm.cookie, 'pricingConfig/templateDel', { method: 'POST', body: { id: smokeTpl?.id } });
r = await j(adm.cookie, 'pricingConfig/customerStageDel', { method: 'POST', body: { id: smokeStage?.id } });
ok('POST /api/pricingConfig/customerStageDel 删未引用客户环节 → OK (烟测不留痕)',
   r.body.code === 'OK', JSON.stringify(r.body).slice(0, 160));
console.log('\n— 企微客户群群发 (V296): 两端点写闸 + 入参闸 (不真建群发任务) —');
{
  // 只冒烟「闸 + 入参」两面, 不打真企微: 建群发任务是有外部副作用的写动作 (任务落企微侧,
  // 群主客户端收到待发送提示), 冒烟不该造真任务; 真调验收走收工后手工 curl (计划 D12)。
  // 入参闸在校验层先于通道判定, 故凭据配没配都零外呼。
  const anon = await fetch(B + 'wecom/broadcast', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ chatIdList: ['wrSmoke'], sender: 'owner1', content: '冒烟' }),
    signal: AbortSignal.timeout(15000),
  }).catch(() => null);
  ok('匿名 POST /api/wecom/broadcast → 401 (security 链拒)', anon?.status === 401, `HTTP ${anon?.status}`);

  const denied = await j(biz.cookie, 'wecom/broadcast', { method: 'POST',
    body: JSON.stringify({ chatIdList: ['wrSmoke'], sender: 'owner1', content: '冒烟' }) });
  ok('无 act:wecom.broadcast 点 (商务) → 403 + AUTH-403 (写闸 fail-closed)',
     denied.status === 403 && denied.body.code === 'AUTH-403',
     `HTTP ${denied.status} ${JSON.stringify(denied.body).slice(0, 120)}`);
  const deniedResult = await j(biz.cookie, 'wecom/broadcast/result', { method: 'POST',
    body: JSON.stringify({ msgid: 'SMOKE' }) });
  ok('回查端点建查同点管: 无点 → 403', deniedResult.status === 403, `HTTP ${deniedResult.status}`);
  const deniedGroups = await j(biz.cookie, 'wecom/groups', { method: 'POST' });
  ok('群列表端点同点管: 无点 → 403', deniedGroups.status === 403, `HTTP ${deniedGroups.status}`);
  const anonGroups = await fetch(B + 'wecom/groups', { method: 'POST', signal: AbortSignal.timeout(15000) })
    .catch(() => null);
  ok('匿名 POST /api/wecom/groups → 401 (security 链拒)', anonGroups?.status === 401, `HTTP ${anonGroups?.status}`);
  const deniedRefresh = await j(biz.cookie, 'wecom/groups/refresh', { method: 'POST' });
  ok('群列表刷新端点同点管: 无点 → 403', deniedRefresh.status === 403, `HTTP ${deniedRefresh.status}`);
  const anonRefresh = await fetch(B + 'wecom/groups/refresh', { method: 'POST', signal: AbortSignal.timeout(15000) })
    .catch(() => null);
  ok('匿名 POST /api/wecom/groups/refresh → 401 (security 链拒)', anonRefresh?.status === 401, `HTTP ${anonRefresh?.status}`);

  const bad = await j(adm.cookie, 'wecom/broadcast', { method: 'POST',
    body: JSON.stringify({ chatIdList: ['wrSmoke'], sender: 'owner1', content: ' ' }) });
  const badMsgid = await j(adm.cookie, 'wecom/broadcast/result', { method: 'POST',
    body: JSON.stringify({ msgid: '' }) });
  ok('admin 过闸后入参闸: 内容空 / msgid 空 → COMMON-0001 (校验先于通道, 零外呼)',
     bad.body.code === 'COMMON-0001' && badMsgid.body.code === 'COMMON-0001',
     JSON.stringify([bad.body.code, badMsgid.body.code]));

  const tooLong = await j(adm.cookie, 'wecom/broadcast', { method: 'POST',
    body: JSON.stringify({ chatIdList: ['wrSmoke'], sender: 'owner1', content: 'a'.repeat(4001) }) });
  ok('内容超 4000 UTF-8 字节 → WECOM-0004 (超长拒不自拆)',
     tooLong.body.code === 'WECOM-0004', JSON.stringify(tooLong.body).slice(0, 120));
}


console.log('\n— 主数据删除申请 (V327): 三域受控端点写闸 + 不存在档拒绝 (不真删) —');
{
  const c1 = await j(adm.cookie, 'customer/delete-apply', { method: 'POST',
    body: JSON.stringify({ id: '0', reason: 'smoke' }) });
  ok('POST /api/customer/delete-apply 不存在档 → CUS-0002',
     c1.body.code === 'CUS-0002', JSON.stringify(c1.body).slice(0, 120));
  const p1 = await j(adm.cookie, 'project/delete-apply', { method: 'POST',
    body: JSON.stringify({ id: 'SMOKE-NONE', reason: 'smoke' }) });
  ok('POST /api/project/delete-apply 不存在档 → PRJ-0001',
     p1.body.code === 'PRJ-0001', JSON.stringify(p1.body).slice(0, 120));
  const pb1 = await j(adm.cookie, 'project/detail-bases-save', { method: 'POST',
    body: JSON.stringify({ id: 'SMOKE-NONE', detailId: '1', items: [] }) });
  ok('POST /api/project/detail-bases-save 不存在档 → PRJ-0001',
     pb1.body.code === 'PRJ-0001', JSON.stringify(pb1.body).slice(0, 120));
  const s1 = await j(adm.cookie, 'supplier/delete-apply', { method: 'POST',
    body: JSON.stringify({ id: 'S-9999', reason: 'smoke' }) });
  ok('POST /api/supplier/delete-apply 不存在档 → SUP-0002',
     s1.body.code === 'SUP-0002', JSON.stringify(s1.body).slice(0, 120));
  const denied = await j(pm.cookie, 'customer/delete-apply', { method: 'POST',
    body: JSON.stringify({ id: '0', reason: 'smoke' }) });
  ok('PM 无 customer.delete 点 → 403 AUTH-403 (写闸 fail-closed)',
     denied.status === 403 && denied.body.code === 'AUTH-403',
     `HTTP ${denied.status} ${JSON.stringify(denied.body).slice(0, 100)}`);
}

console.log('\n— AI 个人密钥 (刀1): create → Bearer /me 成功 → revoke → /me 401 —');
{
  const created = await j(adm.cookie, 'aiKeys/create', { method: 'POST',
    body: JSON.stringify({ name: '冒烟密钥', ttlDays: 90 }) });
  const rawKey = created.body.data?.key || '';
  ok('POST /api/aiKeys/create 会话自助建钥 → OK + 明文形状 oak_47',
     created.body.code === 'OK' && /^oak_[A-Za-z0-9_-]{43}$/.test(rawKey),
     JSON.stringify(created.body).slice(0, 120));
  const meOk = await fetch(B + 'ai/v1/me', {
    headers: { Authorization: 'Bearer ' + rawKey }, signal: AbortSignal.timeout(15000),
  }).then(async r => ({ status: r.status, body: await r.json().catch(() => ({})) }));
  ok('Bearer 密钥调 GET /api/ai/v1/me → 200 SUCCESS',
     meOk.status === 200 && meOk.body.status === 'SUCCESS' && meOk.body.code === 'OK',
     `HTTP ${meOk.status} ${JSON.stringify(meOk.body).slice(0, 120)}`);
  const aiAuth = { 'Content-Type': 'application/json', Authorization: 'Bearer ' + rawKey };
  const opts = await fetch(B + 'ai/v1/projects/options', {
    headers: aiAuth, signal: AbortSignal.timeout(15000),
  }).then(async r => ({ status: r.status, body: await r.json().catch(() => ({})) }));
  ok('Bearer 密钥调 GET /api/ai/v1/projects/options → 200 SUCCESS',
     opts.status === 200 && opts.body.status === 'SUCCESS' && opts.body.code === 'OK',
     `HTTP ${opts.status} ${JSON.stringify(opts.body).slice(0, 120)}`);
  const prevMiss = await fetch(B + 'ai/v1/projects/preview', {
    method: 'POST', headers: aiAuth,
    body: JSON.stringify({ items: [{ sourceRef: 's1', name: 'x' }] }),
    signal: AbortSignal.timeout(15000),
  }).then(async r => ({ status: r.status, body: await r.json().catch(() => ({})) }));
  ok('POST /api/ai/v1/projects/preview 缺必填条目 → 200 NEEDS_INPUT AI-0010',
     prevMiss.status === 200 && prevMiss.body.status === 'NEEDS_INPUT'
       && prevMiss.body.code === 'AI-0010' && prevMiss.body.data?.needsInput === 1,
     `HTTP ${prevMiss.status} ${JSON.stringify(prevMiss.body).slice(0, 120)}`);
  const batchNoKey = await fetch(B + 'ai/v1/projects/batch-create', {
    method: 'POST', headers: aiAuth,
    body: JSON.stringify({ items: [{ sourceRef: 's1', name: 'x' }] }),
    signal: AbortSignal.timeout(15000),
  }).then(async r => ({ status: r.status, body: await r.json().catch(() => ({})) }));
  ok('POST /api/ai/v1/projects/batch-create 无 Idempotency-Key → 200 NEEDS_INPUT AI-0003',
     batchNoKey.status === 200 && batchNoKey.body.status === 'NEEDS_INPUT'
       && batchNoKey.body.code === 'AI-0003' && batchNoKey.body.data === null,
     `HTTP ${batchNoKey.status} ${JSON.stringify(batchNoKey.body).slice(0, 120)}`);
  const schForm = new FormData();
  schForm.append('groupId', '0');
  schForm.append('month', '2027-01');
  const schPrev = await fetch(B + 'ai/v1/attendance/schedule/preview', {
    method: 'POST', headers: { Authorization: 'Bearer ' + rawKey }, body: schForm,
    signal: AbortSignal.timeout(15000),
  }).then(async r => ({ status: r.status, body: await r.json().catch(() => ({})) }));
  ok('POST /api/ai/v1/attendance/schedule/preview 缺文件 → 200 NEEDS_INPUT AI-0020',
     schPrev.status === 200 && schPrev.body.status === 'NEEDS_INPUT'
       && schPrev.body.code === 'AI-0020',
     `HTTP ${schPrev.status} ${JSON.stringify(schPrev.body).slice(0, 120)}`);
  const schForm2 = new FormData();
  schForm2.append('groupId', '0');
  schForm2.append('month', '2027-01');
  const schImpNoKey = await fetch(B + 'ai/v1/attendance/schedule/import', {
    method: 'POST', headers: { Authorization: 'Bearer ' + rawKey }, body: schForm2,
    signal: AbortSignal.timeout(15000),
  }).then(async r => ({ status: r.status, body: await r.json().catch(() => ({})) }));
  ok('POST /api/ai/v1/attendance/schedule/import 无 Idempotency-Key → 200 NEEDS_INPUT AI-0003',
     schImpNoKey.status === 200 && schImpNoKey.body.status === 'NEEDS_INPUT'
       && schImpNoKey.body.code === 'AI-0003' && schImpNoKey.body.data === null,
     `HTTP ${schImpNoKey.status} ${JSON.stringify(schImpNoKey.body).slice(0, 120)}`);
  const getMiss = await fetch(B + 'ai/v1/projects/smoke-no-such-code', {
    headers: aiAuth, signal: AbortSignal.timeout(15000),
  }).then(async r => ({ status: r.status, body: await r.json().catch(() => ({})) }));
  ok('GET /api/ai/v1/projects/smoke-no-such-code → 200 NEEDS_INPUT AI-0011',
     getMiss.status === 200 && getMiss.body.status === 'NEEDS_INPUT'
       && getMiss.body.code === 'AI-0011' && getMiss.body.data === null,
     `HTTP ${getMiss.status} ${JSON.stringify(getMiss.body).slice(0, 120)}`);
  const custMiss = await fetch(B + 'ai/v1/customers/resolve', {
    method: 'POST', headers: aiAuth,
    body: JSON.stringify({ items: [{ sourceRef: 's1', name: '冒烟不存在客户' }] }),
    signal: AbortSignal.timeout(15000),
  }).then(async r => ({ status: r.status, body: await r.json().catch(() => ({})) }));
  ok('POST /api/ai/v1/customers/resolve 不存在名 → 200 NEEDS_INPUT AI-0009 + NOT_FOUND',
     custMiss.status === 200 && custMiss.body.status === 'NEEDS_INPUT'
       && custMiss.body.code === 'AI-0009' && custMiss.body.data?.items?.[0]?.status === 'NOT_FOUND',
     `HTTP ${custMiss.status} ${JSON.stringify(custMiss.body).slice(0, 120)}`);
  const empMiss = await fetch(B + 'ai/v1/employees/resolve', {
    method: 'POST', headers: aiAuth,
    body: JSON.stringify({ items: [{ sourceRef: 's1', name: '冒烟不存在员工' }] }),
    signal: AbortSignal.timeout(15000),
  }).then(async r => ({ status: r.status, body: await r.json().catch(() => ({})) }));
  ok('POST /api/ai/v1/employees/resolve 不存在名 → 200 NEEDS_INPUT AI-0009 + NOT_FOUND',
     empMiss.status === 200 && empMiss.body.status === 'NEEDS_INPUT'
       && empMiss.body.code === 'AI-0009' && empMiss.body.data?.items?.[0]?.status === 'NOT_FOUND',
     `HTTP ${empMiss.status} ${JSON.stringify(empMiss.body).slice(0, 120)}`);
  const demandPreviewBad = await fetch(B + 'ai/v1/demands/preview', {
    method: 'POST', headers: aiAuth,
    body: JSON.stringify({ title: ' ', description: 'x', category: '默认' }),
    signal: AbortSignal.timeout(15000),
  }).then(async r => ({ status: r.status, body: await r.json().catch(() => ({})) }));
  ok('POST /api/ai/v1/demands/preview 缺标题 → 200 NEEDS_INPUT AI-0016',
     demandPreviewBad.status === 200 && demandPreviewBad.body.status === 'NEEDS_INPUT'
       && demandPreviewBad.body.code === 'AI-0016' && demandPreviewBad.body.data?.submittable === false,
     `HTTP ${demandPreviewBad.status} ${JSON.stringify(demandPreviewBad.body).slice(0, 120)}`);
  const demandSubmitNoKey = await fetch(B + 'ai/v1/demands/submit', {
    method: 'POST', headers: aiAuth,
    body: JSON.stringify({ title: 'x', description: 'y', category: '默认' }),
    signal: AbortSignal.timeout(15000),
  }).then(async r => ({ status: r.status, body: await r.json().catch(() => ({})) }));
  ok('POST /api/ai/v1/demands/submit 无 Idempotency-Key → 200 NEEDS_INPUT AI-0003',
     demandSubmitNoKey.status === 200 && demandSubmitNoKey.body.status === 'NEEDS_INPUT'
       && demandSubmitNoKey.body.code === 'AI-0003' && demandSubmitNoKey.body.data === null,
     `HTTP ${demandSubmitNoKey.status} ${JSON.stringify(demandSubmitNoKey.body).slice(0, 120)}`);
  const demandGetMiss = await fetch(B + 'ai/v1/demands/XQ-00000000-999', {
    headers: aiAuth, signal: AbortSignal.timeout(15000),
  }).then(async r => ({ status: r.status, body: await r.json().catch(() => ({})) }));
  ok('GET /api/ai/v1/demands/XQ-00000000-999 → 200 NEEDS_INPUT AI-0017',
     demandGetMiss.status === 200 && demandGetMiss.body.status === 'NEEDS_INPUT'
       && demandGetMiss.body.code === 'AI-0017' && demandGetMiss.body.data === null,
     `HTTP ${demandGetMiss.status} ${JSON.stringify(demandGetMiss.body).slice(0, 120)}`);
  const opOverview = await fetch(B + 'ai/v1/operating/overview?month=2026-11', {
    headers: aiAuth, signal: AbortSignal.timeout(15000),
  }).then(async r => ({ status: r.status, body: await r.json().catch(() => ({})) }));
  ok('GET /api/ai/v1/operating/overview → 200 SUCCESS (同 OA 读键收窄链)',
     opOverview.status === 200 && opOverview.body.status === 'SUCCESS'
       && opOverview.body.code === 'OK',
     `HTTP ${opOverview.status} ${JSON.stringify(opOverview.body).slice(0, 120)}`);
  const opForecast = await fetch(B + 'ai/v1/operating/forecast', {
    headers: aiAuth, signal: AbortSignal.timeout(15000),
  }).then(async r => ({ status: r.status, body: await r.json().catch(() => ({})) }));
  ok('GET /api/ai/v1/operating/forecast → 200 SUCCESS',
     opForecast.status === 200 && opForecast.body.status === 'SUCCESS'
       && opForecast.body.code === 'OK',
     `HTTP ${opForecast.status} ${JSON.stringify(opForecast.body).slice(0, 120)}`);
  const opDetailMissing = await fetch(B + 'ai/v1/operating/detail', {
    headers: aiAuth, signal: AbortSignal.timeout(15000),
  }).then(async r => ({ status: r.status, body: await r.json().catch(() => ({})) }));
  ok('GET /api/ai/v1/operating/detail 缺项目 → 200 NEEDS_INPUT AI-0003',
     opDetailMissing.status === 200 && opDetailMissing.body.status === 'NEEDS_INPUT'
       && opDetailMissing.body.code === 'AI-0003' && opDetailMissing.body.data === null,
     `HTTP ${opDetailMissing.status} ${JSON.stringify(opDetailMissing.body).slice(0, 120)}`);
  const opConfirm = await fetch(B + 'ai/v1/operating/confirm', {
    method: 'POST', headers: aiAuth,
    body: JSON.stringify({ action: 'customerSettlement', project: 'smoke', amount: '1' }),
    signal: AbortSignal.timeout(15000),
  }).then(async r => ({ status: r.status, body: await r.json().catch(() => ({})) }));
  ok('POST /api/ai/v1/operating/confirm 敏感金额 → 403 AI-0018 (须 OA 人工确认)',
     opConfirm.status === 403 && opConfirm.body.status === 'FORBIDDEN'
       && opConfirm.body.code === 'AI-0018' && opConfirm.body.data === null,
     `HTTP ${opConfirm.status} ${JSON.stringify(opConfirm.body).slice(0, 120)}`);
  const projResolve = await fetch(B + 'ai/v1/projects/resolve', {
    method: 'POST', headers: aiAuth, body: JSON.stringify({ keyword: '冒烟不存在项目' }),
    signal: AbortSignal.timeout(15000),
  }).then(async r => ({ status: r.status, body: await r.json().catch(() => ({})) }));
  ok('POST /api/ai/v1/projects/resolve → 200 SUCCESS + items',
     projResolve.status === 200 && projResolve.body.status === 'SUCCESS'
       && projResolve.body.code === 'OK' && Array.isArray(projResolve.body.data?.items),
     `HTTP ${projResolve.status} ${JSON.stringify(projResolve.body).slice(0, 120)}`);
  const settleList = await fetch(B + 'ai/v1/settle/applies?project=smoke-no-such', {
    headers: aiAuth, signal: AbortSignal.timeout(15000),
  }).then(async r => ({ status: r.status, body: await r.json().catch(() => ({})) }));
  ok('GET /api/ai/v1/settle/applies → 200 SUCCESS + rows',
     settleList.status === 200 && settleList.body.status === 'SUCCESS'
       && settleList.body.code === 'OK' && Array.isArray(settleList.body.data?.rows),
     `HTTP ${settleList.status} ${JSON.stringify(settleList.body).slice(0, 120)}`);
  const brPreview = await fetch(B + 'ai/v1/settle/applies/return-preview', {
    method: 'POST', headers: aiAuth,
    body: JSON.stringify({ reason: '冒烟', communicatedWithSupplier: false,
      items: [{ id: 'SA-000000-999', expectedStatus: 2, expectedVersion: 1 }] }),
    signal: AbortSignal.timeout(15000),
  }).then(async r => ({ status: r.status, body: await r.json().catch(() => ({})) }));
  ok('POST /api/ai/v1/settle/applies/return-preview 不存在单号 → 200 NEEDS_INPUT AI-0019',
     brPreview.status === 200 && brPreview.body.status === 'NEEDS_INPUT'
       && brPreview.body.code === 'AI-0019'
       && brPreview.body.data?.units?.[0]?.items?.[0]?.blockCode === 'NOT_FOUND',
     `HTTP ${brPreview.status} ${JSON.stringify(brPreview.body).slice(0, 160)}`);
  const brBatchNoKey = await fetch(B + 'ai/v1/settle/applies/return-batch', {
    method: 'POST', headers: aiAuth,
    body: JSON.stringify({ reason: '冒烟', communicatedWithSupplier: false,
      items: [{ id: 'SA-000000-999', expectedStatus: 2, expectedVersion: 1 }] }),
    signal: AbortSignal.timeout(15000),
  }).then(async r => ({ status: r.status, body: await r.json().catch(() => ({})) }));
  ok('POST /api/ai/v1/settle/applies/return-batch 无 Idempotency-Key → 200 NEEDS_INPUT AI-0003',
     brBatchNoKey.status === 200 && brBatchNoKey.body.status === 'NEEDS_INPUT'
       && brBatchNoKey.body.code === 'AI-0003' && brBatchNoKey.body.data === null,
     `HTTP ${brBatchNoKey.status} ${JSON.stringify(brBatchNoKey.body).slice(0, 120)}`);
  const oaBrPrev = await j(adm.cookie, 'settle/biz-return-preview', { method: 'POST',
    body: JSON.stringify({ reason: '冒烟', communicatedWithSupplier: false,
      items: [{ id: 'SA-000000-999' }] }) });
  ok('POST /api/settle/biz-return-preview 不存在单号 → OK blockedCount=1',
     oaBrPrev.body.code === 'OK' && oaBrPrev.body.data?.blockedCount === 1,
     JSON.stringify(oaBrPrev.body).slice(0, 160));
  const oaBrBatch = await j(adm.cookie, 'settle/biz-return-batch', { method: 'POST',
    body: JSON.stringify({ reason: '冒烟', communicatedWithSupplier: false,
      items: [{ id: 'SA-000000-999' }] }) });
  ok('POST /api/settle/biz-return-batch 不存在单号 → OK ALL_SKIPPED',
     oaBrBatch.body.code === 'OK' && oaBrBatch.body.data?.result === 'ALL_SKIPPED',
     JSON.stringify(oaBrBatch.body).slice(0, 160));
  const demandHandlerBad = await j(adm.cookie, 'system/demandDefaultHandlerSave', {
    method: 'POST', body: JSON.stringify({ userId: '999999999' }) });
  ok('POST /api/system/demandDefaultHandlerSave 非启用管理员 → SYS-0068',
     demandHandlerBad.body.code === 'SYS-0068',
     JSON.stringify(demandHandlerBad.body).slice(0, 120));
  const revoked = await j(adm.cookie, 'aiKeys/revoke', { method: 'POST',
    body: JSON.stringify({ id: created.body.data?.id }) });
  ok('POST /api/aiKeys/revoke 撤销 → OK', revoked.body.code === 'OK',
     JSON.stringify(revoked.body).slice(0, 120));
  const meAfter = await fetch(B + 'ai/v1/me', {
    headers: { Authorization: 'Bearer ' + rawKey }, signal: AbortSignal.timeout(15000),
  }).then(async r => ({ status: r.status, body: await r.json().catch(() => ({})) }));
  ok('撤销后 Bearer 调 /me → 401 AI-0001',
     meAfter.status === 401 && meAfter.body.code === 'AI-0001',
     `HTTP ${meAfter.status} ${JSON.stringify(meAfter.body).slice(0, 120)}`);
}


console.log('\n— 销项发票 OCR 登记/更正/结算关联 (reconcile ticket 04) —');
const arCust = String(custOf(myProject, admT).id);
const arProj = myProject.id;
const arNo = `SMOKE-INV-${Date.now()}`;
let arLaunch = await j(fin.cookie, 'ar/invoice-launch', { method: 'POST',
  body: JSON.stringify({
    customer: arCust, proj: arProj, invoiceNo: arNo, issuedOn: '2026-11-15', dueOn: '2026-12-20',
    type: '专票', tax: '6%', deduct: '全额抵扣', amount: 106,
    amountExcl: '100.00', taxAmount: '6.00',
    buyerName: '冒烟客户', buyerTaxId: '91110000MA0000001A',
    sellerName: '冒烟开票主体', sellerTaxId: '91110000000000002B',
    attachment: { name: 'smoke-invoice.pdf', size: 1024, type: 'application/pdf', path: 'ar/smoke/smoke-invoice.pdf' },
    ocrRaw: { invoiceNo: arNo, issuedOn: '2026-11-01', amount: '100.00' },
  }) });
ok('POST /api/ar/invoice-launch → 真实票号/票面日登记 + 同额应收 + OCR 原值差异',
   arLaunch.body.code === 'OK' && arLaunch.body.data?.inv?.no === arNo
     && arLaunch.body.data?.inv?.linkStatus === '待关联结算'
     && arLaunch.body.data?.inv?.amount === '106.00'
     && arLaunch.body.data?.ar?.invoice === arNo
     && arLaunch.body.data?.ar?.due === '2026-12-20'
     && !!arLaunch.body.data?.inv?.source?.diff?.issuedOn,
   JSON.stringify(arLaunch.body).slice(0, 240));
const arInvId = arLaunch.body.data?.inv?.id;
let arUpd = await j(fin.cookie, 'ar/invoice-update', { method: 'POST',
  body: JSON.stringify({ id: arInvId, amount: 100000, reason: '冒烟更正金额' }) });
ok('POST /api/ar/invoice-update → 更正金额并记录版本',
   arUpd.body.code === 'OK' && arUpd.body.data?.amount === '100000.00'
     && Number(arUpd.body.data?.version) === 2,
   JSON.stringify(arUpd.body).slice(0, 240));
const arUpdBad = await j(fin.cookie, 'ar/invoice-update', { method: 'POST',
  body: JSON.stringify({ id: arInvId, amount: 120000 }) });
ok('POST /api/ar/invoice-update 缺原因 → AR-0013',
   arUpdBad.body.code === 'AR-0013', JSON.stringify(arUpdBad.body).slice(0, 160));
const arDup = await j(fin.cookie, 'ar/invoice-launch', { method: 'POST',
  body: JSON.stringify({
    customer: arCust, proj: arProj, invoiceNo: arNo, issuedOn: '2026-11-15', dueOn: '2026-12-20',
    type: '专票', tax: '6%', deduct: '全额抵扣', amount: 106,
  }) });
ok('POST /api/ar/invoice-launch 重复票号 → AR-0007',
   arDup.body.code === 'AR-0007', JSON.stringify(arDup.body).slice(0, 160));
const arSettle = await j(adm.cookie, `settleCustomer?project=${encodeURIComponent(arProj)}&month=2026-10`);
const arSettleId = arSettle.body.data?.rows?.periods?.[0]?.id;
const arLink = await j(fin.cookie, 'ar/invoice-link', { method: 'POST',
  body: JSON.stringify({ id: arInvId, settleIds: arSettleId ? [arSettleId] : [] }) });
ok('POST /api/ar/invoice-link → 关联本项目客户结算期并回读关联明细',
   arLink.body.code === 'OK' && arLink.body.data?.linkStatus === '已关联'
     && Array.isArray(arLink.body.data?.links) && arLink.body.data.links.length === 1,
   JSON.stringify({ code: arLink.body.code, msg: arLink.body.message, data: arLink.body.data?.links }).slice(0, 200));

console.log('\n— 客户回款单笔/批量确认与到账记录 (reconcile ticket 05) —');
const arId = arLaunch.body.data?.ar?.id;
let arPay = await j(fin.cookie, 'ar/confirm-pay', { method: 'POST',
  body: JSON.stringify({ id: arId, receivedOn: '2026-12-01' }) });
ok('POST /api/ar/confirm-pay 按实际到账日确认回款',
   arPay.body.code === 'OK' && arPay.body.data?.state === '已回款'
     && arPay.body.data?.gotAt === '2026-12-01',
   JSON.stringify(arPay.body).slice(0, 200));
const arPayBad = await j(fin.cookie, 'ar/confirm-pay', { method: 'POST',
  body: JSON.stringify({ id: arId, receivedOn: '2026-12-02' }) });
ok('POST /api/ar/confirm-pay 已回款重复确认 → AR-0002',
   arPayBad.body.code === 'AR-0002', JSON.stringify(arPayBad.body).slice(0, 160));
const arReceipts = await j(fin.cookie, `receipts?receivable=${encodeURIComponent(arId || '')}`);
ok('GET /api/receipts 到账记录读口含实际到账月/项目/金额',
   arReceipts.body.code === 'OK' && Array.isArray(arReceipts.body.data?.rows)
     && arReceipts.body.data.rows.some((x) => x.receivableId === arId
       && x.receivedMonth === '2026-12' && x.amount === '100000.00'),
   JSON.stringify(arReceipts.body).slice(0, 220));
const arManualA = await j(fin.cookie, 'ar/manual-entry', { method: 'POST',
  body: JSON.stringify({ customer: arCust, proj: arProj, amount: 10.11, invoice: 'SMOKE-HAND-1', due: '2026-12-20' }) });
const arManualB = await j(fin.cookie, 'ar/manual-entry', { method: 'POST',
  body: JSON.stringify({ customer: arCust, proj: arProj, amount: 20.22, invoice: 'SMOKE-HAND-2', due: '2026-12-20' }) });
const arBatchIds = [arManualA.body.data?.id, arManualB.body.data?.id].filter(Boolean);
let arBatch = await j(fin.cookie, 'ar/confirm-pay-batch', { method: 'POST',
  body: JSON.stringify({ ids: arBatchIds, receivedOn: '2026-12-02', transferAmount: '30.33' }) });
ok('POST /api/ar/confirm-pay-batch 同客户跨单批量确认 → 各单独立归集',
   arBatch.body.code === 'OK' && arBatch.body.data?.updated === 2
     && arBatch.body.data?.totalAmount === '30.33'
     && Array.isArray(arBatch.body.data?.receipts) && arBatch.body.data.receipts.length === 2,
   JSON.stringify(arBatch.body).slice(0, 240));
const arBatchBad = await j(fin.cookie, 'ar/confirm-pay-batch', { method: 'POST',
  body: JSON.stringify({ ids: arBatchIds, receivedOn: '2026-12-03', transferAmount: '30.33' }) });
ok('POST /api/ar/confirm-pay-batch 重复批量确认 → AR-0002',
   arBatchBad.body.code === 'AR-0002', JSON.stringify(arBatchBad.body).slice(0, 160));

console.log('\n— 业务时间线 (ticket 02) —');
const tl = await j(fin.cookie, 'bizTimeline');
ok('GET /api/bizTimeline 壳 {rows, hiddenColumns}',
   tl.body.code === 'OK' && Array.isArray(tl.body.data?.rows)
     && tl.body.data?.hiddenColumns && typeof tl.body.data.hiddenColumns === 'object',
   JSON.stringify(tl.body).slice(0, 160));
const tlBad = await j(fin.cookie, 'bizTimeline?event=NOPE');
ok('业务时间线非法事件类型 → TRL-0007', tlBad.body.code === 'TRL-0007',
   JSON.stringify(tlBad.body).slice(0, 120));

console.log('\n— 逐票结算开票差异核对与确认快照 (reconcile ticket 07) —');
const rdList = await j(fin.cookie, `reconInvoiceDiffs?invoice=${encodeURIComponent(arInvId || '')}`);
const rdRow = rdList.body.data?.rows?.[0];
ok('GET /api/reconInvoiceDiffs 逐票差异行 (未关联/非零差额 → 待确认·待处理)',
   rdList.body.code === 'OK' && !!rdRow && typeof rdRow.checkStatus === 'string'
     && typeof rdRow.progressStatus === 'string' && typeof rdRow.diffAmount === 'string',
   JSON.stringify(rdList.body).slice(0, 200));
const rdExplain = await j(fin.cookie, 'reconcile/diff-explain', { method: 'POST',
  body: JSON.stringify({ invoiceId: arInvId, note: '冒烟核对差异说明' }) });
ok('POST /api/reconcile/diff-explain 差异说明 → 待确认/处理中',
   rdExplain.body.code === 'OK' && rdExplain.body.data?.progressStatus === '处理中'
     && rdExplain.body.data?.explanation === '冒烟核对差异说明',
   JSON.stringify(rdExplain.body).slice(0, 200));
const rdBasis = rdExplain.body.data?.basisVersion;
const rdConfirm = await j(fin.cookie, 'reconcile/diff-confirm', { method: 'POST',
  body: JSON.stringify({ invoiceId: arInvId, basisVersion: rdBasis, reason: '冒烟财务确认差异', conclusion: '接受差异' }) });
ok('POST /api/reconcile/diff-confirm 财务确认 → 已确认/已确认 + 确认快照',
   rdConfirm.body.code === 'OK' && rdConfirm.body.data?.checkStatus === '已确认'
     && rdConfirm.body.data?.progressStatus === '已确认'
     && Array.isArray(rdConfirm.body.data?.snapshots) && rdConfirm.body.data.snapshots.length >= 1
     && rdConfirm.body.data?.confirmedConclusion === '接受差异',
   JSON.stringify(rdConfirm.body).slice(0, 240));
const rdRecheck = await j(fin.cookie, 'reconcile/diff-recheck', { method: 'POST',
  body: JSON.stringify({ invoiceId: arInvId }) });
ok('POST /api/reconcile/diff-recheck 重新核对回读最新行',
   rdRecheck.body.code === 'OK' && rdRecheck.body.data?.checkStatus === '已确认'
     && Number(rdRecheck.body.data?.basisVersion) === Number(rdBasis),
   JSON.stringify(rdRecheck.body).slice(0, 200));
if (arLink.body.code === 'OK' && arSettleId) {
  const arUnlink = await j(fin.cookie, 'ar/invoice-unlink', { method: 'POST',
    body: JSON.stringify({ id: arInvId, settleIds: [arSettleId], reason: '冒烟解除关联' }) });
  const rdAfterUnlink = await j(fin.cookie, `reconInvoiceDiffs?invoice=${encodeURIComponent(arInvId || '')}`);
  ok('POST /api/ar/invoice-unlink 解除关联 → 差异回到待关联结算/待办',
     arUnlink.body.code === 'OK'
       && rdAfterUnlink.body.data?.rows?.[0]?.checkStatus === '待关联结算'
       && rdAfterUnlink.body.data?.rows?.[0]?.progressStatus === '待办',
     JSON.stringify(rdAfterUnlink.body).slice(0, 200));
}

console.log('\n— 跨月对账异常与待办中心 (reconcile ticket 10) —');
const rexList = await j(fin.cookie, 'reconcileExceptions?month=2026-11');
ok('GET /api/reconcileExceptions 壳 {rows, hiddenColumns}',
   rexList.body.code === 'OK' && Array.isArray(rexList.body.data?.rows)
     && rexList.body.data?.hiddenColumns && typeof rexList.body.data.hiddenColumns === 'object',
   JSON.stringify(rexList.body).slice(0, 200));
const rexRow = rexList.body.data?.rows?.[0];
ok('对账异常中心列表含待办/异常分类行',
   !!rexRow && typeof rexRow.key === 'string' && typeof rexRow.kind === 'string'
     && typeof rexRow.category === 'string',
   JSON.stringify(rexRow || {}).slice(0, 200));
const rexMonth = await j(fin.cookie, 'reconcileExceptions?month=2027-01');
const rexKeys = (r) => (r.body.data?.rows || []).map((x) => x.key).join('|');
ok('换查询月仍保留历史未处理事项与处理记录',
   rexMonth.body.code === 'OK' && rexKeys(rexMonth) === rexKeys(rexList),
   JSON.stringify({ before: rexKeys(rexList).slice(0, 120), after: rexKeys(rexMonth).slice(0, 120) }));
const rexDetail = await j(fin.cookie,
  `reconcileExceptionDetail?key=${encodeURIComponent(rexRow?.key || '')}&month=2026-11`);
ok('GET /api/reconcileExceptionDetail 单行含历史事件/快照/时间线',
   rexDetail.body.code === 'OK' && Array.isArray(rexDetail.body.data?.rows)
     && rexDetail.body.data.rows.length === 1
     && Array.isArray(rexDetail.body.data.rows[0]?.events)
     && Array.isArray(rexDetail.body.data.rows[0]?.snapshots)
     && Array.isArray(rexDetail.body.data.rows[0]?.timeline),
   JSON.stringify(rexDetail.body).slice(0, 220));
const rexBad = await j(fin.cookie, 'reconcileExceptions?kind=NOPE');
ok('对账异常中心非法筛选 → RCN-0011', rexBad.body.code === 'RCN-0011',
   JSON.stringify(rexBad.body).slice(0, 160));

console.log('\n— 报销费用归属月与其他应付 (ticket 02) —');
{
  const reimList = await j(fin.cookie, 'reimbursements');
  const reimRow = (reimList.body.data?.rows || []).find((r) => r.id);
  ok('GET /api/reimbursements 行携带 occurredOn / attributionMonth',
     reimList.body.code === 'OK' && !!reimRow
       && 'occurredOn' in reimRow && 'attributionMonth' in reimRow,
     JSON.stringify(reimRow || {}).slice(0, 180));
  const attrBad = await j(fin.cookie, 'reim/attribution-month', {
    method: 'POST', body: JSON.stringify({ id: reimRow?.id || '', attributionMonth: '2026-13' }) });
  ok('POST /api/reim/attribution-month 非法归属月 → REIM-0004', attrBad.body.code === 'REIM-0004',
     JSON.stringify(attrBad.body).slice(0, 160));
  const attrDenied = await j(pm.cookie, 'reim/attribution-month', {
    method: 'POST', body: JSON.stringify({ id: reimRow?.id || '', attributionMonth: '2026-11' }) });
  ok('无 reim.finance 点调整归属月 → 403', attrDenied.status === 403,
     `HTTP ${attrDenied.status} ${JSON.stringify(attrDenied.body).slice(0, 120)}`);
}

console.log('\n— 财务直接费用、待归属与公司公共费用 (ticket 05) —');
{
  const expList = await j(fin.cookie, 'expenses');
  ok('GET /api/expenses 壳 {rows, hiddenColumns}',
     expList.body.code === 'OK' && Array.isArray(expList.body.data?.rows)
       && 'hiddenColumns' in (expList.body.data || {}),
     JSON.stringify(expList.body).slice(0, 180));
  const saved = await j(fin.cookie, 'expense/save', { method: 'POST', body: JSON.stringify({
    kind: 'project', project: myProject.id, attributionMonth: '2026-11',
    occurredOn: '2026-11-15', amount: '100', category: '设备采购', remark: '冒烟直接费用' }) });
  const expId = saved.body.data?.id || '';
  ok('POST /api/expense/save 项目专项费用登记成功 (FY 单号)',
     saved.body.code === 'OK' && String(expId).startsWith('FY'),
     JSON.stringify(saved.body).slice(0, 180));
  const attr = await j(fin.cookie, 'expense/attribute', { method: 'POST', body: JSON.stringify({
    id: expId, kind: 'public', reason: '冒烟转公司公共费用' }) });
  ok('POST /api/expense/attribute 转公司公共费用成功',
     attr.body.code === 'OK' && attr.body.data?.kindCode === 'public' && attr.body.data?.project === '',
     JSON.stringify(attr.body).slice(0, 180));
  const denied = await j(pm.cookie, 'expense/save', { method: 'POST', body: JSON.stringify({
    kind: 'pending', amount: '1' }) });
  ok('无 cost.edit 点登记费用 → 403', denied.status === 403,
     `HTTP ${denied.status} ${JSON.stringify(denied.body).slice(0, 120)}`);
}

console.log('\n— 独立询报价记录 (ticket 03): 无项目建记录 / 未成交保留 / 成交关联项目 —');
const inqBody = {
  customerName: '冒烟潜在客户', bizDate: '2026-12-01', stage: '标注', dataType: '语音转写',
  unit: '小时', queue: 'Q-01', quotePrice: '12.5', quoteAmount: '1250.00',
  conditions: [{ name: '人员资质', value: '3年以上经验' }], rawNote: '冒烟原始计价备注',
  attachments: [], source: '冒烟询价',
};
const inqOpen = await j(biz.cookie, 'inquiry/save', { method: 'POST', body: JSON.stringify(inqBody) });
ok('POST /api/inquiry/save 无项目编号新建询报价记录 → 跟进中',
   inqOpen.body.code === 'OK' && inqOpen.body.data?.status === 0
     && inqOpen.body.data?.statusText === '跟进中' && inqOpen.body.data?.projectCode === '',
   JSON.stringify(inqOpen.body).slice(0, 200));
const inqLost = await j(biz.cookie, 'inquiry/lost', { method: 'POST',
  body: JSON.stringify({ id: inqOpen.body.data?.id, reason: '冒烟未成交' }) });
ok('POST /api/inquiry/lost 标记未成交并保留原因',
   inqLost.body.code === 'OK' && inqLost.body.data?.status === 2
     && inqLost.body.data?.lostReason === '冒烟未成交',
   JSON.stringify(inqLost.body).slice(0, 200));
const inqWin = await j(biz.cookie, 'inquiry/save', { method: 'POST', body: JSON.stringify(inqBody) });
const inqLink = await j(biz.cookie, 'inquiry/link', { method: 'POST',
  body: JSON.stringify({ id: inqWin.body.data?.id, projectCode: myProject.id }) });
ok('POST /api/inquiry/link 成交后按项目编号关联项目',
   inqLink.body.code === 'OK' && inqLink.body.data?.status === 1
     && inqLink.body.data?.projectCode === myProject.id,
   JSON.stringify(inqLink.body).slice(0, 200));
const inqTrace = await j(biz.cookie, `inquiries?project=${encodeURIComponent(myProject.id)}`);
ok('GET /api/inquiries?project 项目侧回溯最初询价与计价条件',
   inqTrace.body.code === 'OK' && Array.isArray(inqTrace.body.data?.rows)
     && inqTrace.body.data.rows.some((x) => x.id === inqWin.body.data?.id
       && x.quoteAmount === '1250.00' && x.conditions?.[0]?.name === '人员资质'),
   JSON.stringify(inqTrace.body).slice(0, 220));
const inqFin = await j(fin.cookie, 'inquiries');
ok('财务可读询报价记录 (字段权限登记可见)',
   inqFin.body.code === 'OK' && Array.isArray(inqFin.body.data?.rows)
     && inqFin.body.data.rows.some((x) => x.id === inqWin.body.data?.id),
   JSON.stringify(inqFin.body).slice(0, 200));
const inqPm = await j(pm.cookie, 'inquiries');
ok('执行侧 PM 读询报价记录整键不发 (denyBases pm)',
   inqPm.body.code === 'OK' && inqPm.body.data?.rows === null,
   JSON.stringify(inqPm.body).slice(0, 160));

console.log('\n— 历史计价台账 (ticket 06): 自动沉淀 / 双侧隔离 / 导出 —');
const phBiz = await j(biz.cookie, 'pricingHistory');
ok('GET /api/pricingHistory 壳 {rows, hiddenColumns}',
   phBiz.body.code === 'OK' && Array.isArray(phBiz.body.data?.rows)
     && phBiz.body.data?.hiddenColumns && typeof phBiz.body.data.hiddenColumns === 'object',
   JSON.stringify(phBiz.body).slice(0, 200));
const phRows = phBiz.body.data?.rows || [];
const phByItem = await j(biz.cookie, 'pricingHistory?side=customer&entryKind=price_change&customerPricingId=0');
ok('GET /api/pricingHistory 可按客户计价行 customerPricingId 过滤调价记录',
   phByItem.body.code === 'OK' && Array.isArray(phByItem.body.data?.rows)
     && phByItem.body.data.rows.every((x) => x.customerPricingId === '0'),
   JSON.stringify(phByItem.body).slice(0, 160));
ok('询报价保存后自动沉淀客户侧记录 (含缺失归属标记)',
   phRows.some((x) => x.entryKind === 'inquiry_quote' && x.sourceDocCode === `INQ-${inqOpen.body.data?.id}`
     && Array.isArray(x.missing) && x.missing.includes('project')),
   JSON.stringify(phRows.slice(0, 2)).slice(0, 260));
const phPm = await j(pm.cookie, 'pricingHistory');
const phPmRows = phPm.body.data?.rows;
ok('PM 读历史计价台账仅见执行侧 (客户侧行服务端裁掉)',
   phPm.body.code === 'OK' && (phPmRows === null || (Array.isArray(phPmRows)
     && phPmRows.every((x) => x.side === 'execution'))),
   JSON.stringify(phPm.body.data || phPm.body).slice(0, 200));
const phExport = await fetch(B + 'pricingHistory/export', {
  method: 'POST',
  headers: { 'Content-Type': 'application/json', cookie: fin.cookie },
  body: JSON.stringify({}),
  signal: AbortSignal.timeout(15000),
});
const phExportBytes = new Uint8Array(await phExport.arrayBuffer());
ok('POST /api/pricingHistory/export 导出 xlsx 二进制 (PK 头)',
   phExport.status === 200 && phExportBytes[0] === 0x50 && phExportBytes[1] === 0x4b,
   `HTTP ${phExport.status} CT=${phExport.headers.get('content-type')} len=${phExportBytes.length}`);
const phDraft = await j(pm.cookie, 'pricingHistory/export', { method: 'POST', body: '{}' });
ok('无导出点 PM 调导出 → 403', phDraft.status === 403,
   `HTTP ${phDraft.status} ${JSON.stringify(phDraft.body).slice(0, 120)}`);

console.log('\n— 项目全期预估与经营核算 (ticket 07) —');
{
  const fcGet = await j(fin.cookie, `projectForecast?project=${encodeURIComponent(myProject.id)}`);
  ok('GET /api/projectForecast?project 壳 {rows, hiddenColumns} 且行含经营核算状态',
     fcGet.body.code === 'OK' && Array.isArray(fcGet.body.data?.rows)
       && !!fcGet.body.data?.hiddenColumns
       && typeof fcGet.body.data.rows[0]?.accountingState === 'string',
     JSON.stringify(fcGet.body).slice(0, 220));
  const fcOrig = await j(fin.cookie, 'projectForecast/original', { method: 'POST', body: JSON.stringify({
    project: myProject.id, kind: 'revenue', amount: '100000', unknown: false, basis: '冒烟原始预估依据' }) });
  ok('POST /api/projectForecast/original 财务录入原始预估成功',
     fcOrig.body.code === 'OK' && fcOrig.body.data?.revenueOriginalAmount === '100000.00',
     JSON.stringify(fcOrig.body).slice(0, 220));
  const fcRem = await j(fin.cookie, 'projectForecast/remaining', { method: 'POST', body: JSON.stringify({
    project: myProject.id, kind: 'revenue', amount: '500', unknown: false, basis: '冒烟剩余预估依据' }) });
  ok('POST /api/projectForecast/remaining 调整剩余预估追加历史',
     fcRem.body.code === 'OK' && fcRem.body.data?.revenueRemainingAmount === '500.00'
       && (fcRem.body.data?.revenueAdjustments || []).length >= 1,
     JSON.stringify(fcRem.body).slice(0, 220));
  const fcConfirm = await j(fin.cookie, 'projectForecast/confirm', { method: 'POST', body: JSON.stringify({
    project: myProject.id, item: 'other_expense', basis: '冒烟确认无其他费用' }) });
  ok('POST /api/projectForecast/confirm 人工确认核算项成功',
     fcConfirm.body.code === 'OK'
       && (fcConfirm.body.data?.confirmations || []).some((x) => x.item === 'other_expense'),
     JSON.stringify(fcConfirm.body).slice(0, 220));
  const fcPm = await j(pm.cookie, `projectForecast?project=${encodeURIComponent(myProject.id)}`);
  const pmRow = fcPm.body.data?.rows?.[0] || {};
  ok('PM 读项目经营核算: 收入侧字段隐藏、支出侧可见',
     fcPm.body.code === 'OK' && !('revenueOriginalAmount' in pmRow)
       && typeof pmRow.expenseLatestKnown === 'boolean',
     JSON.stringify(pmRow).slice(0, 220));
  const fcDenied = await j(pm.cookie, 'projectForecast/remaining', { method: 'POST', body: JSON.stringify({
    project: myProject.id, kind: 'revenue', amount: '1', unknown: false, basis: '无点' }) });
  ok('无 projectForecast.edit 点写预估 → 403', fcDenied.status === 403,
     `HTTP ${fcDenied.status} ${JSON.stringify(fcDenied.body).slice(0, 120)}`);
}

console.log('\n— 经营总览与多维经营分析 (ticket 08) —');
{
  const opGet = await j(fin.cookie, 'operatingOverview?month=2027-01');
  ok('GET /api/operatingOverview 壳 {rows, hiddenColumns} 且行含全期预估标识',
     opGet.body.code === 'OK' && Array.isArray(opGet.body.data?.rows)
       && typeof opGet.body.data?.hiddenColumns === 'object'
       && opGet.body.data.rows.every((x) => x.forecastScope === 'full_period'),
     JSON.stringify(opGet.body).slice(0, 220));
  const opSum = await j(fin.cookie, 'operatingSummary?month=2027-01');
  ok('GET /api/operatingSummary 四段汇总含供应商三口径与独立费用列示',
     opSum.body.code === 'OK' && !!opSum.body.data?.rows?.forecast
       && typeof opSum.body.data?.rows?.supplierPaidCash === 'string'
       && typeof opSum.body.data?.rows?.supplierActualUnpaid === 'string'
       && typeof opSum.body.data?.rows?.pendingExpenseAmount === 'string',
     JSON.stringify(opSum.body.data?.rows || opSum.body).slice(0, 220));
  const opAna = await j(fin.cookie, 'operatingAnalysis?view=projectPnl&month=2027-01');
  ok('GET /api/operatingAnalysis 多维分析行集含本期/环比/同比段',
     opAna.body.code === 'OK' && Array.isArray(opAna.body.data?.rows)
       && (opAna.body.data.rows.length === 0 || !!opAna.body.data.rows[0].current),
     JSON.stringify(opAna.body).slice(0, 220));
  const opAbn = await j(fin.cookie, 'operatingAnalysis?view=abnormal&month=2027-01');
  ok('GET /api/operatingAnalysis?view=abnormal 异常四类视图可读',
     opAbn.body.code === 'OK' && Array.isArray(opAbn.body.data?.rows),
     JSON.stringify(opAbn.body).slice(0, 200));
  const opPm = await j(pm.cookie, 'operatingOverview?month=2027-01');
  const opPmRow = opPm.body.data?.rows?.[0] || {};
  ok('PM 读经营总览: 收入预估/客户收入/项目结余隐藏, 执行侧可见',
     opPm.body.code === 'OK' && !('projectReceivable' in (opPmRow.period || {}))
       && !('revenueLatestAmount' in (opPmRow.forecast || {}))
       && typeof opPmRow.period?.supplierPayable === 'string',
     JSON.stringify(opPmRow).slice(0, 220));
  for (const path of ['operatingOverview?month=2027-01', 'operatingSummary?month=2027-01',
    'operatingAnalysis?view=projectPnl&month=2027-01']) {
    const supDenied = await j(supAcc.cookie, path);
    ok(`供应商门户读 ${path.split('?')[0]} 整键不发`,
       supDenied.body.code === 'OK' && supDenied.body.data?.rows == null,
       JSON.stringify(supDenied.body).slice(0, 160));
  }
}

console.log('\n— 经营看板个人视图与导出 (ticket 09) —');
{
  const viewSave = await j(fin.cookie, 'operatingView/save', { method: 'POST', body: JSON.stringify({
    name: '冒烟常用视图', filters: { periodType: 'month', month: '2027-01', accountingState: 'running' } }) });
  const viewId = viewSave.body.data?.id;
  ok('POST /api/operatingView/save 财务保存个人视图成功',
     viewSave.body.code === 'OK' && typeof viewId === 'string' && viewId !== '',
     JSON.stringify(viewSave.body).slice(0, 200));
  const viewList = await j(fin.cookie, 'operatingSavedViews');
  ok('GET /api/operatingSavedViews 返回本人视图且筛选条件完整',
     viewList.body.code === 'OK' && Array.isArray(viewList.body.data?.rows)
       && viewList.body.data.rows.some((x) => x.id === viewId && x.name === '冒烟常用视图'
         && x.filters?.month === '2027-01' && x.filters?.accountingState === 'running'),
     JSON.stringify(viewList.body).slice(0, 220));
  const viewPmList = await j(pm.cookie, 'operatingSavedViews');
  ok('个人视图按会话用户隔离 (PM 看不到财务视图)',
     viewPmList.body.code === 'OK' && Array.isArray(viewPmList.body.data?.rows)
       && !viewPmList.body.data.rows.some((x) => x.id === viewId),
     JSON.stringify(viewPmList.body).slice(0, 180));
  const viewCross = await j(pm.cookie, 'operatingView/delete', { method: 'POST', body: JSON.stringify({ id: viewId }) });
  ok('跨用户删除视图被拒 (AUTH-403)',
     viewCross.body.code === 'AUTH-403', JSON.stringify(viewCross.body).slice(0, 160));
  const viewRename = await j(fin.cookie, 'operatingView/save', { method: 'POST', body: JSON.stringify({
    id: viewId, name: '冒烟改名视图', filters: { periodType: 'month', month: '2027-01' } }) });
  ok('POST /api/operatingView/save 重命名成功',
     viewRename.body.code === 'OK' && viewRename.body.data?.name === '冒烟改名视图',
     JSON.stringify(viewRename.body).slice(0, 180));
  const viewDel = await j(fin.cookie, 'operatingView/delete', { method: 'POST', body: JSON.stringify({ id: viewId }) });
  ok('POST /api/operatingView/delete 删除成功', viewDel.body.code === 'OK',
     JSON.stringify(viewDel.body).slice(0, 160));
  const opExport = await fetch(B + 'operating/export', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', cookie: fin.cookie },
    body: JSON.stringify({ view: 'overview', periodType: 'month', month: '2027-01' }),
    signal: AbortSignal.timeout(15000),
  });
  const opExportBytes = new Uint8Array(await opExport.arrayBuffer());
  ok('POST /api/operating/export 导出 xlsx 二进制 (PK 头)',
     opExport.status === 200 && opExportBytes[0] === 0x50 && opExportBytes[1] === 0x4b,
     `HTTP ${opExport.status} len=${opExportBytes.length}`);
  const opExportPm = await fetch(B + 'operating/export', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', cookie: pm.cookie },
    body: JSON.stringify({ view: 'overview', periodType: 'month', month: '2027-01' }),
    signal: AbortSignal.timeout(15000),
  });
  ok('无导出点 PM 调经营导出 → 403', opExportPm.status === 403, `HTTP ${opExportPm.status}`);
}

console.log('\n— 基地经营域核心读/写/导出端到端冒烟 (base-operating) —');
{
  const boBases = await j(adm.cookie, 'base-operating/bases');
  ok('GET /api/base-operating/bases 壳 {rows, hiddenColumns} 可读',
     boBases.body.code === 'OK' && Array.isArray(boBases.body.data?.rows),
     JSON.stringify(boBases.body).slice(0, 180));
  const boBasesSup = await j(supAcc.cookie, 'base-operating/bases');
  ok('供应商门户读 /api/base-operating/bases 整键不发',
     boBasesSup.body.code === 'OK' && boBasesSup.body.data?.rows == null,
     JSON.stringify(boBasesSup.body).slice(0, 160));

  const boCats = await j(adm.cookie, 'base-operating/expense/categories');
  ok('GET /api/base-operating/expense/categories 返回预设分类 (不含自营工资)',
     boCats.body.code === 'OK' && Array.isArray(boCats.body.data?.rows)
       && boCats.body.data.rows.length >= 8
       && !boCats.body.data.rows.some((c) => c.name === '自营工资'),
     JSON.stringify(boCats.body).slice(0, 180));
  const boCatsPm = await j(pm.cookie, 'base-operating/expense/categories');
  ok('无基地经营权 PM 查支出分类 → BASEOP-1007',
     boCatsPm.body.code === 'BASEOP-1007', JSON.stringify(boCatsPm.body).slice(0, 160));

  const boLedger = await j(adm.cookie, 'base-operating/ledger');
  ok('GET /api/base-operating/ledger 返回台账行与汇总壳',
     boLedger.body.code === 'OK' && Array.isArray(boLedger.body.data?.rows)
       && typeof boLedger.body.data?.summary === 'object',
     JSON.stringify(boLedger.body).slice(0, 180));
  const boAdjList = await j(adm.cookie, 'base-operating/adjustment/list');
  ok('GET /api/base-operating/adjustment/list 可读',
     boAdjList.body.code === 'OK' && Array.isArray(boAdjList.body.data?.rows),
     JSON.stringify(boAdjList.body).slice(0, 180));
  const boLedgerExport = await j(adm.cookie, 'base-operating/ledger/export', {
    method: 'POST', body: JSON.stringify({}),
  });
  ok('POST /api/base-operating/ledger/export 返回 CSV 载荷',
     boLedgerExport.body.code === 'OK' && typeof boLedgerExport.body.data?.csvText === 'string',
     JSON.stringify(boLedgerExport.body).slice(0, 180));
  const boLedgerExportDenied = await j(pm.cookie, 'base-operating/ledger/export', {
    method: 'POST', body: JSON.stringify({}),
  });
  ok('无基地查看点 PM 导出经营台账 → 403', boLedgerExportDenied.status === 403,
     `HTTP ${boLedgerExportDenied.status}`);

  const boApTodo = await j(adm.cookie, 'base-operating/expense/ap-todo');
  ok('GET /api/base-operating/expense/ap-todo 可读',
     boApTodo.body.code === 'OK' && Array.isArray(boApTodo.body.data?.rows),
     JSON.stringify(boApTodo.body).slice(0, 160));
  const boPayrollItems = await j(adm.cookie, 'base-operating/payroll/items');
  ok('GET /api/base-operating/payroll/items 可读',
     boPayrollItems.body.code === 'OK' && Array.isArray(boPayrollItems.body.data?.rows),
     JSON.stringify(boPayrollItems.body).slice(0, 160));
  const boIntSettle = await j(adm.cookie, 'base-operating/internal-settlement/list');
  ok('GET /api/base-operating/internal-settlement/list 可读',
     boIntSettle.body.code === 'OK' && Array.isArray(boIntSettle.body.data?.rows),
     JSON.stringify(boIntSettle.body).slice(0, 160));

  const boAttNoBase = await j(adm.cookie, 'base-operating/attendance/groups');
  ok('GET /api/base-operating/attendance/groups 缺 baseId → BASEOP-1003',
     boAttNoBase.body.code === 'BASEOP-1003', JSON.stringify(boAttNoBase.body).slice(0, 160));
  const enabledBase = (boBases.body.data?.rows || []).find((b) => b.operatingEnabled);
  if (enabledBase) {
    const boAttGroups = await j(adm.cookie, `base-operating/attendance/groups?baseId=${enabledBase.id}`);
    ok('GET /api/base-operating/attendance/groups?baseId= 可读',
       boAttGroups.body.code === 'OK' && Array.isArray(boAttGroups.body.data?.rows?.rows),
       JSON.stringify(boAttGroups.body).slice(0, 160));
    const boTasks = await j(adm.cookie, `base-operating/tasks/list?baseId=${enabledBase.id}`);
    ok('GET /api/base-operating/tasks/list?baseId= 可读',
       boTasks.body.code === 'OK' && Array.isArray(boTasks.body.data?.rows),
       JSON.stringify(boTasks.body).slice(0, 160));
    const boExpList = await j(adm.cookie, `base-operating/expense/list?baseId=${enabledBase.id}`);
    ok('GET /api/base-operating/expense/list?baseId= 可读',
       boExpList.body.code === 'OK' && Array.isArray(boExpList.body.data?.rows),
       JSON.stringify(boExpList.body).slice(0, 160));
  }
  const boSelfTasks = await j(adm.cookie, 'base-operating/self-tasks');
  ok('GET /api/base-operating/self-tasks 可读',
     boSelfTasks.body.code === 'OK' && Array.isArray(boSelfTasks.body.data?.rows),
     JSON.stringify(boSelfTasks.body).slice(0, 160));
  const boSelfLogs = await j(adm.cookie, 'base-operating/self-tasks/daily-logs?taskId=1&date=2026-12-01');
  ok('GET /api/base-operating/self-tasks/daily-logs 可读',
     boSelfLogs.body.code === 'OK' && Array.isArray(boSelfLogs.body.data?.rows),
     JSON.stringify(boSelfLogs.body).slice(0, 160));
}

console.log('\n— 员工花名册表头统一筛选与交叉分面 (table-header-filter) —');
{
  const rList = await j(adm.cookie, 'personnel/roster?page=1&size=10&sortKey=empNo&sortDir=asc');
  ok('GET /api/personnel/roster 排序查询可读',
     rList.body.code === 'OK' && Array.isArray(rList.body.data?.rows?.rows),
     JSON.stringify(rList.body).slice(0, 160));
  const rFacet = await j(adm.cookie, 'personnel/roster/facets?facetCol=status');
  ok('GET /api/personnel/roster/facets 交叉分面可读',
     rFacet.body.code === 'OK' && Array.isArray(rFacet.body.data?.rows?.items),
     JSON.stringify(rFacet.body).slice(0, 160));
  const rBad = await j(adm.cookie, 'personnel/roster/facets?facetCol=unknownCol');
  ok('GET /api/personnel/roster/facets 非法列拦截 → TF-1002',
     rBad.body.code === 'TF-1002',
     JSON.stringify(rBad.body).slice(0, 160));
}

console.log('\n— 考勤与基地经营考勤表头筛选与交叉分面 (table-header-filter) —');
{
  for (const path of [
    'attendance/punches/facets?facetCol=punchTypeText',
    'attendance/dailies/facets?facetCol=statusText',
    'attendance/monthlies/facets?facetCol=confirmStatusText',
    'attendance/leave-balances/facets?facetCol=leaveType',
    'attendance/groups/facets?facetCol=attType',
    'attendance/shifts/facets?facetCol=shiftType',
    'attendance/card-points/facets?facetCol=name',
    'attendance/card-wifis/facets?facetCol=ssid',
  ]) {
    const res = await j(adm.cookie, path);
    ok(`GET /api/${path} 交叉分面可读`,
       res.body.code === 'OK' && Array.isArray(res.body.data?.rows?.items),
       JSON.stringify(res.body).slice(0, 160));
  }
}

console.log('\n— 审批中心三分页表头统一筛选与交叉分面 (table-header-filter) —');
{
  const aTodo = await j(adm.cookie, 'approval/todo/facets?facetCol=formTypeText');
  ok('GET /api/approval/todo/facets 交叉分面可读',
     aTodo.body.code === 'OK' && Array.isArray(aTodo.body.data?.rows?.items),
     JSON.stringify(aTodo.body).slice(0, 160));
  const aMine = await j(adm.cookie, 'approval/mine/facets?facetCol=status');
  ok('GET /api/approval/mine/facets 交叉分面可读',
     aMine.body.code === 'OK' && Array.isArray(aMine.body.data?.rows?.items),
     JSON.stringify(aMine.body).slice(0, 160));
  const aHandled = await j(adm.cookie, 'approval/handled/facets?facetCol=actionText');
  ok('GET /api/approval/handled/facets 交叉分面可读',
     aHandled.body.code === 'OK' && Array.isArray(aHandled.body.data?.rows?.items),
     JSON.stringify(aHandled.body).slice(0, 160));
  const aBad = await j(adm.cookie, 'approval/todo/facets?facetCol=unknownCol');
  ok('GET /api/approval/todo/facets 非法列拦截 → TF-1002',
     aBad.body.code === 'TF-1002',
     JSON.stringify(aBad.body).slice(0, 160));
}

console.log('\n— 全域表头交叉分面覆盖补齐 (demand / work-report / org / personnel / contract / recruit / social / adminass / payroll / base-operating) —');
{
  const rosterFirst = await j(adm.cookie, 'personnel/roster?page=1&size=1');
  const firstEmpId = rosterFirst.body.data?.rows?.rows?.[0]?.id;
  const boBases = await j(adm.cookie, 'base-operating/bases');
  const enabledBase = (boBases.body.data?.rows || []).find((b) => b.operatingEnabled);
  const payGroups = await j(adm.cookie, 'payroll/groups/options');
  const payGroupId = payGroups.body.data?.rows?.[0]?.id;
  const confGroups = await j(adm.cookie, 'payroll-confidential/groups/options');
  const confGroupId = confGroups.body.data?.rows?.[0]?.id;

  const facetPaths = [
    'demand/facets?facetCol=status',
    'work-report/facets?tab=all&facetCol=reporterName',
    'org/positions/facets?facetCol=status',
    'personnel/employees/facets?facetCol=empName',
    'personnel/intent/list/facets?facetCol=empName',
    'personnel/intent/give-up-list/facets?facetCol=empName',
    'personnel/transfer/records/facets?facetCol=employeeName',
    'personnel/leave/on-leave-list/facets?facetCol=empName',
    'personnel/recycle/facets?facetCol=empName',
    'personnel/employee/hr-history/facets?facetCol=content',
    'personnel/employee/probations/facets?facetCol=empName',
    'personnel/transfer/ledger/facets?tab=entry&facetCol=empName',
    'personnel/contract/signed/facets?facetCol=empName',
    'personnel/contract/records/facets?facetCol=empName',
    'personnel/contract/not-signed/facets?facetCol=empName',
    'personnel/contract/need-terminate/facets?facetCol=empName',
    'econtract/contracts/facets?facetCol=contractNo',
    'recruitment/candidates/facets?facetCol=name',
    'recruitment/jobs/facets?facetCol=title',
    'recruitment/interviews/facets?facetCol=way',
    'recruitment/offers/facets?facetCol=status',
    'recruitment/talentpools/facets?facetCol=status',
    'social/records/facets?facetCol=empName',
    'adminasset/assets/facets?facetCol=assetName',
    'payroll/items/facets?facetCol=name',
    'payroll/templates/facets?facetCol=name',
    'payroll/monthlies/facets?facetCol=status',
    'payroll/monthly-grid/facets?facetCol=status',
    'payroll/archives/facets?facetCol=employeeName',
    'payroll/settlements/facets?facetCol=employeeName',
    'payroll/pay-batches/facets?facetCol=status',
    'payroll/slip-batches/facets?facetCol=status',
    'payroll/op-logs/facets?facetCol=module',
    'payroll-confidential/items/facets?facetCol=name',
    'payroll-confidential/templates/facets?facetCol=name',
    'payroll-confidential/monthlies/facets?facetCol=status',
    'payroll-confidential/monthly-grid/facets?facetCol=status',
    'payroll-confidential/archives/facets?facetCol=employeeName',
    'payroll-confidential/settlements/facets?facetCol=employeeName',
    'payroll-confidential/pay-batches/facets?facetCol=status',
    'payroll-confidential/slip-batches/facets?facetCol=status',
    'payroll-confidential/op-logs/facets?facetCol=module',
  ];
  if (firstEmpId) {
    facetPaths.push(`personnel/employee/careers/facets?id=${firstEmpId}&facetCol=recordType`);
  }
  if (payGroupId) {
    facetPaths.push(`payroll/archive-grid/facets?groupId=${payGroupId}&year=2026&month=12&facetCol=employeeName`);
  } else {
    const res = await j(adm.cookie, 'payroll/archive-grid/facets?year=2026&month=12&facetCol=employeeName');
    ok('GET /api/payroll/archive-grid/facets 缺薪资组路由可达 → SAL-1020',
       res.body.code === 'SAL-1020', JSON.stringify(res.body).slice(0, 160));
  }
  if (confGroupId) {
    facetPaths.push(`payroll-confidential/archive-grid/facets?groupId=${confGroupId}&year=2026&month=12&facetCol=employeeName`);
  } else {
    const res = await j(adm.cookie, 'payroll-confidential/archive-grid/facets?year=2026&month=12&facetCol=employeeName');
    ok('GET /api/payroll-confidential/archive-grid/facets 缺薪资组路由可达 → SAL-1020',
       res.body.code === 'SAL-1020', JSON.stringify(res.body).slice(0, 160));
  }
  if (enabledBase) {
    const boGroups = await j(adm.cookie, `base-operating/payroll/groups/options?baseId=${enabledBase.id}`);
    const boGroupId = boGroups.body.data?.rows?.[0]?.id;
    facetPaths.push(
      `base-operating/attendance/groups/facets?baseId=${enabledBase.id}&facetCol=attType`,
      `base-operating/attendance/monthlies/facets?baseId=${enabledBase.id}&facetCol=confirmStatusText`,
      `base-operating/payroll/items/facets?baseId=${enabledBase.id}&facetCol=name`,
      `base-operating/payroll/templates/facets?baseId=${enabledBase.id}&facetCol=name`,
      `base-operating/payroll/archives/facets?baseId=${enabledBase.id}&facetCol=employeeName`,
      `base-operating/payroll/monthlies/facets?baseId=${enabledBase.id}&facetCol=status`,
      `base-operating/payroll/monthly-grid/facets?baseId=${enabledBase.id}&facetCol=status`,
      `base-operating/payroll/op-logs/facets?baseId=${enabledBase.id}&facetCol=module`,
      `base-operating/payroll/perf-rules/facets?baseId=${enabledBase.id}&facetCol=projectName`,
      `base-operating/payroll/slip-batches/facets?baseId=${enabledBase.id}&facetCol=status`,
      `base-operating/payroll/pay-batches/facets?baseId=${enabledBase.id}&facetCol=status`,
    );
    if (boGroupId) {
      facetPaths.push(`base-operating/payroll/archive-grid/facets?baseId=${enabledBase.id}&groupId=${boGroupId}&year=2026&month=12&facetCol=employeeName`);
    } else {
      const res = await j(adm.cookie, `base-operating/payroll/archive-grid/facets?baseId=${enabledBase.id}&year=2026&month=12&facetCol=employeeName`);
      ok('GET /api/base-operating/payroll/archive-grid/facets 缺薪资组路由可达 → SAL-1020',
         res.body.code === 'SAL-1020', JSON.stringify(res.body).slice(0, 160));
    }
  }
  for (const path of facetPaths) {
    const res = await j(adm.cookie, path);
    ok(`GET /api/${path} 交叉分面可读`,
       res.body.code === 'OK' && Array.isArray(res.body.data?.rows?.items),
       JSON.stringify(res.body).slice(0, 160));
  }
}

console.log(`\n结果：${pass} 通过 / ${fail} 失败`);
process.exit(fail ? 1 : 0);
