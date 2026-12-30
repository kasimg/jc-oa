// 端点路径单源 (K3 刀 2026-11-09) —— app/src 全部 /api/ 路径的唯一实参源。
// 键按域分组、叶值 = 完整静态路径 (含 /api 前缀, 与 web 数据层各写一份, 契约同源各端直引);
// 动态段 (项目详情 / 排班查询串) 在消费点用模板串拼接, 静态前缀一律引这里。
// 闸 app.fast.endpoints: 端点字面量只许住本文件 —— 业务文件内联 '/api/...' 即红。
export const EP = {
  approval: {
    todo: "/api/approval/todo",
    mine: "/api/approval/mine",
    detail: "/api/approval/detail",
    apply: "/api/approval/form/apply",
    approve: "/api/approval/form/approve",
    reject: "/api/approval/form/reject",
    undo: "/api/approval/form/undo",
    urge: "/api/approval/form/urge",
    customType: "/api/approval/customtype",
    candidates: "/api/approval/candidates",
    flowDef: "/api/approval/flowdef",
    projectCandidates: "/api/approval/project/candidates",
    coAccountCandidates: "/api/approval/coaccount/candidates",
    uploadApproval: "/api/file/upload-approval",
  },
  attendance: {
    self: "/api/attendance/self",
    dailies: "/api/attendance/dailies",
    punches: "/api/attendance/punches",
    leaveEstimate: "/api/attendance/self/leave-estimate",
    shiftOptions: "/api/attendance/shifts/options",
  },
  auth: {
    login: "/api/auth/login",
    logout: "/api/auth/logout",
  },
  base: {
    tasks: "/api/base/tasks",
    taskView: "/api/base/task-view",
    taskDailies: "/api/base/task-dailies",
    taskDaily: "/api/base/task/daily",
  },
  checkin: {
    self: "/api/checkin/self",
    preview: "/api/checkin/preview",
  },
  customer: {
    list: "/api/customers",
    save: "/api/customer/save",
    status: "/api/customer/status",
  },
  dict: {
    rows: "/api/DICT",
    append: "/api/system/dictAppend",
  },
  directory: "/api/directory",
  msg: {
    list: "/api/messages",
    read: "/api/msg/read",
    readAll: "/api/msg/read-all",
  },
  project: {
    list: "/api/projects",
    base: "/api/project",
    create: "/api/project/create",
    update: "/api/project/update",
    advance: "/api/project/advance",
    recycle: "/api/project/recycle",
    terminate: "/api/project/terminate",
    dailyAdd: "/api/project/daily-add",
    dailyDel: "/api/project/daily-del",
  },
  push: {
    bind: "/api/push/bind",
    unbind: "/api/push/unbind",
  },
  report: {
    today: "/api/work-report",
    submit: "/api/work-report/submit",
    receiverCfg: "/api/work-report/receiver-cfg",
  },
  session: {
    me: "/api/sysadmin/me",
  },
  settle: {
    myTasks: "/api/settle/my-tasks",
    applies: "/api/settleApplies",
    myApplies: "/api/mySettleApplies",
    bills: "/api/settleBills",
    urgeLogs: "/api/urgeLogs",
    pass: "/api/settle/pass",
    reject: "/api/settle/reject",
    draftSubmit: "/api/settle/draft-submit",
    resubmit: "/api/settle/resubmit",
    withdraw: "/api/settle/withdraw",
    create: "/api/settle/create",
    billApprove: "/api/settle/bill-approve",
    billFinanceConfirm: "/api/settle/bill-finance-confirm",
    markPaid: "/api/settle/mark-paid",
    billMarkResult: "/api/settle/bill-mark-result",
    billRepay: "/api/settle/bill-repay",
    billPaynote: "/api/settle/bill-paynote",
    urgePm: "/api/settle/urge-pm",
  },
  supplier: {
    list: "/api/suppliers",
  },
} as const;
