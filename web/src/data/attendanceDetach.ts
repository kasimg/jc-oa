// 摘人待确认闸 (方案 v2 D7; 考勤组并入薪资组刀) —— 错误码契约单源:
// server AttendanceErrorCode.MEMBER_DETACH_UNSETTLED = ATT-1106;
// 单个摘人 (/attendance/member/unbind) 与组保存同步摘人 (/attendance/group/save) 共用同码,
// 视图据此把「工资单未封账须确认」与普通写失败分开, 确认后带 confirmUnsettled/confirmDetach 重提。
export const ATTENDANCE_DETACH_UNSETTLED_CODE = 'ATT-1106'

/** 摘人命中待确认闸 (ATT-1106): 携带后端原句 (点名的员工清单), message 交给确认框展示 */
export class AttendanceDetachUnsettledError extends Error {
  constructor(message: string) {
    super(message)
    this.name = 'AttendanceDetachUnsettledError'
  }
}