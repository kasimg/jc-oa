package com.jc.oa.hros.checkin;

import com.jc.oa.common.web.ErrorCode;

/**
 * 打卡域错误码 (CHK-1xxx) —— 业务失败一律 HTTP 200 + envelope code (照 ATT/PER 先例)。
 * 定位/人脸类「判定结论」不走错误码: 拒绝也是业务结果 (落记录回 result=3), 错误码只留给
 * 参数非法 / 无自助资格 / 照片不合法这三类根本进不了判定的请求。
 */
public enum CheckinErrorCode implements ErrorCode {

    /** 信号 JSON 缺失/格式非法/超长 (客户端参数问题, 不是判定结论) */
    SIGNAL_INVALID("CHK-1001", "打卡信号缺失或格式非法"),

    /** 打卡类型值域 (1上班/2下班) */
    TYPE_INVALID("CHK-1002", "打卡类型须为 1=上班 / 2=下班"),

    /** 打卡照片必填 (本域只认现场拍照, 无照片不进判定) */
    PHOTO_REQUIRED("CHK-1003", "打卡照片必填"),

    /** 照片扩展名白名单外 (只收 jpg/jpeg/png) */
    PHOTO_TYPE_INVALID("CHK-1004", "打卡照片只支持 jpg / jpeg / png"),

    /** 照片读取失败 (Multipart 流异常) */
    PHOTO_UNREADABLE("CHK-1005", "打卡照片读取失败，请重试"),

    /** 会话账号未绑定员工档案 (身份只认会话反查, 禁前端传 id) */
    SELF_NOT_BOUND("CHK-1006", "当前账号未绑定员工档案，无法打卡"),

    /** 非在职员工 (离职/待入职) 不能打卡 */
    EMPLOYEE_NOT_ON_DUTY("CHK-1007", "当前员工非在职状态，不能打卡"),

    /** 未挂考勤组 (G5 企微口径: 无组无班次锚, 打卡无处落判定; 请先联系人事挂组) */
    NO_ATTENDANCE_GROUP("CHK-1008", "尚未加入考勤组，无法打卡，请联系人事"),

    /** 排班制组当天未排班: 须先在打卡页自助选择班次后再打卡 (排班改造刀) */
    SHIFT_NOT_SELECTED("CHK-1009", "当日尚未排班，请先选择班次再打卡");

    private final String code;
    private final String message;

    CheckinErrorCode(String code, String message) {
        this.code = code;
        this.message = message;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }
}
