package com.jc.oa.hros.personnel.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 员工花名册主档 (V102 hros_employee)。
 * work_status 状态机 -1/1/2/3/4 只随单据动作流转 (确认入职/转正/离职), save 接口不改状态;
 * 逻辑删经 @TableLogic 单源, 软删口径同 org 域。
 */
@Getter
@Setter
@TableName("hros_employee")
public class PersonnelEmployeeEntity extends BaseEntity {

    /** 工号 (可空; 非空时未删行内唯一) */
    private String empNo;

    /** 姓名 (字符集闸见 PersonnelFactory: 中文/字母/·) */
    private String empName;

    /** 性别枚举码 0=女 1=男 */
    private Integer sex;

    private String mobile;

    private String email;

    /** 任职部门 (hros_department, 可空 = 未挂部门) */
    private Long departmentId;

    /** 岗位 (hros_position, 可空) */
    private Long positionId;

    /** 在职状态 (WorkStatusEnum: -1 未填写 / 1 试用 / 2 正式 / 3 待离职 / 4 已离职) */
    private Integer workStatus;

    /** 入职日期 */
    private LocalDate hireDate;

    /** 试用期月数 0~6 (0 = 无试用期, 确认入职直接转正式) */
    private Integer probationMonths;

    /** 转正日期 */
    private LocalDate formalDt;

    private String remark;

    // ==== 字段层 (V136): 原站归案字段字典的可落库原语, 派生列不落库 ====

    /** 用工性质码 (0 全职/1 实习/2 兼职/3 劳务/4 其他) */
    private Integer workType;

    /** 身份码 (原站 capacity 字典, 沙箱按文本码存储) */
    private Integer capacity;

    /** 汇报上级类型码 */
    private Integer majorReportLeaderType;

    /** 汇报上级 (员工 id) */
    private Long majorReportLeaderId;

    /** 职务 (hros_job_position) */
    private Long jobPositionId;

    /** 职级 (hros_job_level) */
    private Long jobLevelId;

    /** 详细工作地址 */
    private String fullWorkPlace;

    /** 工作城市 */
    private String workCityName;

    private String attendanceNo;

    /** 工时制度 (字典文本) */
    private String workHour;

    /** OA 编码 */
    private String openid;

    /** 招聘渠道 */
    private String recruit;

    /** 合同公司名 (快照) */
    private String contractCompanyName;

    /** 工作地点 (hros_work_place) */
    private Long workPlaceId;

    /** 档案编号 */
    private String empFn;

    /** 档案备注 */
    private String empFileRemark;

    private String nickname;

    /** 曾用名 */
    private String nameused;

    private String empEngName;

    /** 证件类型码 (1 身份证/2 护照/3 港澳通行证/4 台湾通行证/5 军官证/6 其他) */
    private Integer credentialsType;

    private String credentialsNo;

    private LocalDate credentialsEffectiveDate;

    private LocalDate birthday;

    /** 出生日期 (与生日分开, 原站同列两键) */
    private LocalDate bornDate;

    private Boolean birthdayInLunar;

    /** 婚姻状况码 (0 未婚/1 已婚/2 离异/3 丧偶) */
    private Integer isMarried;

    private Boolean hasChildren;

    private String country;

    private String nation;

    /** 政治面貌码 (见 PoliticsStatusEnum) */
    private Integer politicsStatus;

    private String nativeCityName;

    private String accountCityName;

    /** 户口性质码 (见 AccountTypeEnum) */
    private Integer accountType;

    private String accountAddress;

    private LocalDate firstWorkDate;

    /** 司龄手改值 (V336; 非空覆盖自动推算并冻结, 空 = 自动) */
    private String workAgeManual;

    /** 工龄手改值 (V336; 非空覆盖自动推算并冻结, 空 = 自动) */
    private String serviceAgeManual;

    private String blood;

    private String clothingSize;

    private String height;

    private String weight;

    private String healthStatus;

    private String hobby;

    private String strengths;

    private Boolean isVeteran;

    private LocalDate healthPicEndDt;

    private String constellation;

    private String qq;

    private String wechat;

    private String weworkUserId;

    private String workTel;

    private String extension;

    private String workEmail;

    private String residentialAddress;

    private String wageCardNo;

    private String bankCityName;

    private String bankName;

    /** 开户支行 */
    private String bank;

    private Boolean isFirstSocialsecurity;

    private Boolean isFirstHousingfund;

    /** 个人社保账号 (原站字段键 socical_security_pc_no 的落库列) */
    private String socialSecurityNo;

    private String housingFundNo;

    /** 离职去向码 (离职组 17, 流程层写) */
    private Integer leaveDirection;

    private String headImgUrl;

    private Boolean isBoundArchive;

    private Boolean isBoundWechat;

    /** 异常员工标记 (roster type=19) */
    private Boolean isIncorrect;

    private Boolean isSecrecy;

    /** 以下 ov_ 前缀 = 概览摘要 (学历/合同), 原站详情「其他信息」块同源 */
    private Integer ovEducation;

    private Integer ovDegree;

    private String ovSchool;

    private String ovProfession;

    private LocalDate ovEnrollmentDt;

    private LocalDate ovGraduationDt;

    private String ovLearningStyle;

    private String ovWorkName;

    private String ovWorkDuty;

    private LocalDate ovMarriageDate;

    private String ovSpouseName;

    private String ovSpouseMobile;

    private String ovSpouseWork;

    private String ovContractType;

    private LocalDate ovContractStartDt;

    private LocalDate ovContractEndDt;

    private Integer ovContractYear;

    private String ovContractCompanyName;

    private Integer ovContractSignNum;

    /** 放弃入职时间 (work_status=-2 时非空; V138 入职入口层) */
    private LocalDateTime giveUpDt;

    /** 登录帐号 (V142; 企微人事添加员工可填) */
    private String account;

    /** 账号桥接列 (V108; sys_user.id 可空, 未删行内唯一 —— 自助打卡/审批桥接, 2026-11-01 F8 起有写入口) */
    private Long sysUserId;

    /** 入职来源码 (V142; 1 手动添加 / 2 扫码入职 / 3 审批入职) */
    private Integer entrySource;

    /** 座位号 (V142; 在职信息展示位) */
    private String seatNo;
}
