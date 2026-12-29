-- ============================================================
-- ihomy 数据库初始化脚本 (V2.1)
-- 数据库: MySQL 8.0+
--
-- 表命名规则:
--   sys_     系统管理类(用户、角色、权限、家庭、配置、邀请、通知、日志)
--   content_ 内容类(博客、日记、相册、照片、评论、可见范围)
--   上下级关系体现在表名: sys_user_role, sys_role_auth 等
--
-- 执行方式（需 root 权限，仅用于初始化建库建账号）:
--   本地开发：.\scripts\start-db.ps1（Docker 首次启动空库时自动导入）
--   手动执行：mysql -uroot -p < schema.sql
--
-- 说明:
--   1. 本脚本由 root 执行一次，完成：建库、建表、创建应用账号、初始数据。
--   2. 应用运行时使用专用账号 ihomy（仅授予 ihomy 库的 SELECT/INSERT/UPDATE/DELETE，
--      遵循最小权限原则），不要用 root 连接业务数据库。
--   3. 本文件为开发安全版（入 git）：ihomy 账号密码是本机开发固定值，仅绑定 localhost
--      Docker 环境；生产部署时必须 ALTER USER 改为独立强密码（写入服务器上的
--      external.yml，不入仓库），详见 Linux部署指导.md。
--   4. admin/ops 初始密码为开发专用值（明文记于本地 docs/新人上手指南.md，不入 git），
--      与生产凭证不同；生产部署后应立即修改。
-- ============================================================

-- 确保客户端连接字符集为 utf8mb4,避免导入时中文种子数据损坏
SET NAMES utf8mb4;

-- ------------------------------------------------------------
-- 0. 建库
-- ------------------------------------------------------------
CREATE DATABASE IF NOT EXISTS `ihomy`
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

USE `ihomy`;

-- ------------------------------------------------------------
-- 1. 创建应用专用账号（最小权限，不用 root 跑业务）
--    localhost: 本机部署时连接用
--    %:         允许远程应用服务器连接（如应用与数据库分机部署）
--    仅授予 DML 权限，不含 CREATE/ALTER/DROP，避免误操作破坏表结构
-- ------------------------------------------------------------
CREATE USER IF NOT EXISTS 'ihomy'@'localhost' IDENTIFIED BY 'ihomy-dev-2026!';
CREATE USER IF NOT EXISTS 'ihomy'@'%'        IDENTIFIED BY 'ihomy-dev-2026!';
ALTER  USER 'ihomy'@'localhost' IDENTIFIED BY 'ihomy-dev-2026!';
ALTER  USER 'ihomy'@'%'        IDENTIFIED BY 'ihomy-dev-2026!';

GRANT SELECT, INSERT, UPDATE, DELETE ON `ihomy`.* TO 'ihomy'@'localhost';
GRANT SELECT, INSERT, UPDATE, DELETE ON `ihomy`.* TO 'ihomy'@'%';
FLUSH PRIVILEGES;

-- ============================================================
-- 系统管理类 (sys_) — 共 13 张表
-- ============================================================

-- ------------------------------------------------------------
-- 2. sys_user 用户表
--    去掉 role 字段（角色通过 sys_user_role 关联表绑定）
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `sys_user`;
CREATE TABLE `sys_user` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `username`   VARCHAR(50)  NOT NULL COMMENT '用户名',
  `password`   VARCHAR(100) NOT NULL COMMENT 'BCrypt密码',
  `nickname`   VARCHAR(50)  DEFAULT NULL COMMENT '昵称',
  `avatar`     VARCHAR(255) DEFAULT NULL COMMENT '头像URL',
  `email`      VARCHAR(100) DEFAULT NULL COMMENT '邮箱（密码找回用）',
  `birthday`   DATE         DEFAULT NULL COMMENT '阳历生日',
  `gender`     TINYINT      DEFAULT 0 COMMENT '0未知 1男 2女',
  `family_id`  BIGINT       DEFAULT NULL COMMENT '所属家庭ID',
  `default_family_id` BIGINT DEFAULT NULL COMMENT '默认家庭ID（多家庭时优先访问，空=主家庭）',
  `status`     VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE正常 DISABLED锁定',
  `presence_status` VARCHAR(20) NOT NULL DEFAULT 'ONLINE' COMMENT '在线状态偏好: ONLINE在线/BUSY忙碌/AWAY离开（离线由 WS 连接态判定）',
  `is_fake`    TINYINT      NOT NULL DEFAULT 0 COMMENT '0真实用户 1演示假用户（禁止登录）',
  `must_change_password` TINYINT NOT NULL DEFAULT 0 COMMENT '首登强制改密：1=需改密（种子账号，防默认密码滥用）',
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted`    TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_username` (`username`),
  UNIQUE KEY `uk_email` (`email`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户表';

-- ------------------------------------------------------------
-- 3. sys_role 角色表（RBAC 核心）
--    预设四种角色：OWNER 家长 / MEMBER 成员 / CHILD 孩童 / GUEST 访客
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `sys_role`;
CREATE TABLE `sys_role` (
  `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `role_code`   VARCHAR(20)  NOT NULL COMMENT '角色编码: OWNER/MEMBER/CHILD/GUEST',
  `role_name`   VARCHAR(50)  NOT NULL COMMENT '角色名称',
  `description` VARCHAR(200) DEFAULT NULL COMMENT '角色描述',
  `status`      VARCHAR(20)  NOT NULL DEFAULT 'ENABLED' COMMENT 'ENABLED启用 DISABLED禁用',
  `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_role_code` (`role_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='角色表';

-- ------------------------------------------------------------
-- 4. sys_auth 权限表
--    auth_code 命名规范: <module>:<action>，如 blog:create, album:manage
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `sys_auth`;
CREATE TABLE `sys_auth` (
  `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `auth_code`   VARCHAR(50)  NOT NULL COMMENT '权限编码: 如 blog:create',
  `auth_name`   VARCHAR(50)  NOT NULL COMMENT '权限名称',
  `module`      VARCHAR(30)  NOT NULL COMMENT '所属模块: BLOG/DIARY/ALBUM/USER/HOME等',
  `description` VARCHAR(200) DEFAULT NULL COMMENT '权限描述',
  `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_auth_code` (`auth_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='权限表';

-- ------------------------------------------------------------
-- 5. sys_user_role 用户-角色关联表
--    同一用户在不同家庭可有不同角色（family_id 区分）
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `sys_user_role`;
CREATE TABLE `sys_user_role` (
  `id`         BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`    BIGINT   NOT NULL COMMENT '用户ID',
  `role_id`    BIGINT   NOT NULL COMMENT '角色ID',
  `family_id`  BIGINT   DEFAULT NULL COMMENT '家庭ID（同一用户在不同家庭可有不同角色）',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '绑定时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_role_family` (`user_id`, `role_id`, `family_id`),
  KEY `idx_user` (`user_id`),
  KEY `idx_role` (`role_id`),
  KEY `idx_family` (`family_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户-角色关联表';

-- ------------------------------------------------------------
-- 6. sys_role_auth 角色-权限关联表
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `sys_role_auth`;
CREATE TABLE `sys_role_auth` (
  `id`         BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键',
  `role_id`    BIGINT   NOT NULL COMMENT '角色ID',
  `auth_id`    BIGINT   NOT NULL COMMENT '权限ID',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '授权时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_role_auth` (`role_id`, `auth_id`),
  KEY `idx_role` (`role_id`),
  KEY `idx_auth` (`auth_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='角色-权限关联表';

-- ------------------------------------------------------------
-- 7. sys_family_info 家庭信息表
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `sys_family_info`;
CREATE TABLE `sys_family_info` (
  `id`             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `name`           VARCHAR(50)  NOT NULL COMMENT '家庭名称',
  `cover_image`    VARCHAR(255) DEFAULT NULL COMMENT '封面图片URL',
  `cover_text`     VARCHAR(100) DEFAULT NULL COMMENT '封面文字',
  `cover_subtitle` VARCHAR(100) DEFAULT NULL COMMENT '封面副标题',
  `description` VARCHAR(200) DEFAULT NULL COMMENT '家庭简介',
  `is_public`  TINYINT      NOT NULL DEFAULT 0 COMMENT '0不公开给访客 1公开（新家庭默认私有）',
  `owner_id`       BIGINT       DEFAULT NULL COMMENT '家长用户ID',
  `is_default`     TINYINT      NOT NULL DEFAULT 0 COMMENT '0普通 1默认家庭（访客看到的内容来源）',
  `is_demo`        TINYINT      NOT NULL DEFAULT 0 COMMENT '0普通 1演示家庭（展示软件效果，owner 不可变更）',
  `share_token`    VARCHAR(16)  DEFAULT NULL COMMENT '16位混淆分享ID（URL ?hid= 访问，防 ID 遍历）',
  `circle_enabled` TINYINT      NOT NULL DEFAULT 1 COMMENT '0=本家庭不参与亲友圈(加入也不生效)',
  `assistant_enabled` TINYINT NOT NULL DEFAULT 1 COMMENT '本家庭助手总开关',
  `photo_ai_caption_enabled` TINYINT NOT NULL DEFAULT 0 COMMENT '照片 AI 标题描述总开关(0=关闭;开启后新上传照片自动生成)',
  `blog_ai_cover_enabled` TINYINT NOT NULL DEFAULT 0 COMMENT '博客 AI 封面总开关(0=关闭;开启后编辑页显示 AI 生图入口)',
  `share_policy`   VARCHAR(20)  NOT NULL DEFAULT 'SELF_ONLY' COMMENT '外分享策略: SELF_ONLY只能分享自己创建的/OWNER_ONLY家长可分享家庭共有内容/OFF禁止外分享',
  `music_url`      VARCHAR(500) DEFAULT NULL COMMENT '家庭背景音乐 URL（旧字段,保留兼容）',
  `music_title`    VARCHAR(100) DEFAULT NULL COMMENT '背景音乐名称（旧字段,保留兼容）',
  `background_playlist_id` BIGINT DEFAULT NULL COMMENT '当前背景音乐歌单ID(content_music_playlist.id)',
  `weather_lat`    DECIMAL(10,6) DEFAULT NULL COMMENT '天气/太阳位置-纬度(空=IP自动定位)',
  `weather_lng`    DECIMAL(10,6) DEFAULT NULL COMMENT '天气/太阳位置-经度(空=IP自动定位)',
  `weather_city`   VARCHAR(50)  DEFAULT NULL COMMENT '天气显示城市名(空=IP自动定位)',
  `created_at`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted`        TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`),
  KEY `idx_default` (`is_default`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭信息表';

-- ------------------------------------------------------------
-- 8. sys_home_module 首页模块配置表（可扩展性核心）
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `sys_home_module`;
CREATE TABLE `sys_home_module` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `code`       VARCHAR(50)  NOT NULL COMMENT '模块编码',
  `title`      VARCHAR(50)  NOT NULL COMMENT '显示标题',
  `icon`       VARCHAR(50)  DEFAULT NULL COMMENT '图标名',
  `path`       VARCHAR(100) NOT NULL COMMENT '前端路由路径',
  `category`   VARCHAR(50)  NOT NULL DEFAULT 'content' COMMENT '功能分类: content=内容创作/album=相册/life=生活/social=家庭互动/system=系统管理',
  `position`   VARCHAR(20)  NOT NULL DEFAULT 'left' COMMENT '首页位置: top/left/right/bottom',
  `sort_order` INT          NOT NULL DEFAULT 0 COMMENT '排序值',
  `enabled`    TINYINT      NOT NULL DEFAULT 1 COMMENT '0禁用 1启用',
  `family_id`  BIGINT       DEFAULT NULL COMMENT '所属家庭ID（NULL为全局默认）',
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_code_family` (`code`, `family_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='首页模块配置表';

-- ------------------------------------------------------------
-- 9. family_invitation_code 邀请码表
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_invitation_code`;
CREATE TABLE `family_invitation_code` (
  `id`             BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `code`           VARCHAR(64) NOT NULL COMMENT '邀请码（UUID）',
  `family_id`      BIGINT      NOT NULL COMMENT '目标家庭ID',
  `preset_role_id` BIGINT      NOT NULL COMMENT '预设角色ID（指向 sys_role）',
  `max_uses`       INT         NOT NULL DEFAULT 1 COMMENT '最大使用次数',
  `used_count`     INT         NOT NULL DEFAULT 0 COMMENT '已用次数',
  `expires_at`     DATETIME    NOT NULL COMMENT '过期时间',
  `status`         VARCHAR(20) NOT NULL DEFAULT 'UNUSED' COMMENT 'UNUSED有效 USED已用',
  `created_by`     BIGINT      NOT NULL COMMENT '创建人（家长）ID',
  `created_at`     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_code` (`code`),
  KEY `idx_family` (`family_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='邀请码表';

-- ------------------------------------------------------------
-- 10. sys_password_reset_token 密码重置令牌表
--     也可用 Redis 存储而非数据库表，二选一
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `sys_password_reset_token`;
CREATE TABLE `sys_password_reset_token` (
  `id`         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`    BIGINT      NOT NULL COMMENT '用户ID',
  `token`      VARCHAR(64) NOT NULL COMMENT '重置令牌（UUID）',
  `expires_at` DATETIME    NOT NULL COMMENT '过期时间（30分钟）',
  `used`       TINYINT     NOT NULL DEFAULT 0 COMMENT '0未用 1已用',
  `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_token` (`token`),
  KEY `idx_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='密码重置令牌表';

-- ------------------------------------------------------------
-- 11. sys_user_group 用户群组表（自定义可见范围群组）
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `sys_user_group`;
CREATE TABLE `sys_user_group` (
  `id`         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `name`       VARCHAR(50) NOT NULL COMMENT '群组名称',
  `family_id`  BIGINT      NOT NULL COMMENT '家庭ID',
  `created_by` BIGINT      NOT NULL COMMENT '创建人ID',
  `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `deleted`    TINYINT     NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`),
  KEY `idx_family` (`family_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户群组表';

-- ------------------------------------------------------------
-- 12. sys_user_group_member 群组成员表
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `sys_user_group_member`;
CREATE TABLE `sys_user_group_member` (
  `id`         BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键',
  `group_id`   BIGINT   NOT NULL COMMENT '群组ID',
  `user_id`    BIGINT   NOT NULL COMMENT '用户ID',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '加入时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_group_user` (`group_id`, `user_id`),
  KEY `idx_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='群组成员表';

-- ------------------------------------------------------------
-- 13. family_anniversary 家庭纪念日表
--     关联成员为多对多(V10.11 起),见 family_anniversary_member;无关联行=家庭级纪念日。
--     支持阳历/农历(闰月 is_leap)
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_anniversary`;
CREATE TABLE `family_anniversary` (
  `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `name`        VARCHAR(100) NOT NULL COMMENT '纪念日名称',
  `calendar`    VARCHAR(20)  NOT NULL DEFAULT 'solar' COMMENT '历法: solar阳历 / lunar农历',
  `month`       TINYINT      NOT NULL COMMENT '月份（阳历月份或农历月份）',
  `day`         TINYINT      NOT NULL COMMENT '日期（阳历日期或农历日期）',
  `is_leap`     TINYINT      NOT NULL DEFAULT 0 COMMENT '农历是否闰月: 0非闰 1闰',
  `family_id`   BIGINT       NOT NULL COMMENT '所属家庭ID',
  `recurring`   VARCHAR(20)  NOT NULL DEFAULT 'YEARLY' COMMENT 'ONCE一次性/YEARLY每年/MONTHLY每月(农历每月遇闰月不触发)',
  `remind_days_before` SMALLINT DEFAULT NULL COMMENT '提前几天提醒（0或NULL=不提醒,1-30）',
  `remind_time` TIME         DEFAULT NULL COMMENT '提醒时刻（空=默认08:00）',
  `created_by`  BIGINT       DEFAULT NULL COMMENT '创建人ID',
  `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted`     TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`),
  KEY `idx_family` (`family_id`),
  KEY `idx_touch_picker` (`family_id`, `deleted`, `id` DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭纪念日表（支持农历）';

-- ------------------------------------------------------------
-- 13.2 family_anniversary_member 纪念日关联成员表(V10.11)
--     一条纪念日可关联多位家庭成员(共同纪念日/夫妻生日);唯一键防重复关联,
--     family_id 冗余存放便于按家庭清理与越权校验。删除纪念日时一并删除关联行。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_anniversary_member`;
CREATE TABLE `family_anniversary_member` (
  `id`             BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键',
  `anniversary_id` BIGINT   NOT NULL COMMENT '纪念日ID(family_anniversary.id)',
  `user_id`        BIGINT   NOT NULL COMMENT '关联成员账号ID(sys_user.id)',
  `family_id`      BIGINT   NOT NULL COMMENT '所属家庭ID(冗余,便于按家庭清理/越权校验)',
  `created_at`     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_anniversary_user` (`anniversary_id`, `user_id`),
  KEY `idx_family` (`family_id`),
  KEY `idx_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='纪念日关联成员表（多对多,V10.11）';

-- ------------------------------------------------------------
-- 13.1 sys_storage_device 存储设备表（V4.1 存储管理）
--     家庭级独立配置：各家庭 OWNER 添加自己的存储设备,互不可见。
--     device_type: SYSTEM系统(默认本地磁盘)/NAS/REMOTE远程磁盘/MOUNT挂载(SMB/NFS)/BAIDU百度网盘(走API,凭证存 sys_baidu_credential)/NEXTCLOUD/WEBDAV(WebDAV系,凭证存 root_path)
--     root_path 为服务器上可访问的根目录(如挂载点 /mnt/nas);WebDAV 设备存 serverUrl|username|ENC(应用密码)
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `sys_storage_device`;
CREATE TABLE `sys_storage_device` (
  `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`   BIGINT       NOT NULL COMMENT '所属家庭ID',
  `name`        VARCHAR(100) NOT NULL COMMENT '设备名称',
  `device_type` VARCHAR(20)  NOT NULL DEFAULT 'NAS' COMMENT 'SYSTEM系统/NAS/REMOTE远程磁盘/MOUNT挂载/BAIDU百度/NEXTCLOUD/WEBDAV',
  `root_path`   VARCHAR(500) NOT NULL COMMENT '服务器根路径/挂载点;WebDAV设备存 serverUrl|username|ENC(密码)',
  `status`      VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE启用/DISABLED停用',
  `created_by`  BIGINT       DEFAULT NULL COMMENT '创建人ID',
  `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_family` (`family_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='存储设备表(家庭级)';

-- ------------------------------------------------------------
-- 13.2 sys_baidu_credential 百度网盘接入凭证表
--     家庭级(每家庭一条):百度网盘开放平台应用四件套,SecretKey/SignKey ENC 加密存储
--     ⚠️ 四件套只是应用身份;用户网盘授权(access_token/refresh_token)后续 OAuth 流程再存
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `sys_baidu_credential`;
CREATE TABLE `sys_baidu_credential` (
  `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`   BIGINT       NOT NULL COMMENT '所属家庭ID',
  `app_id`      VARCHAR(64)  NOT NULL COMMENT '百度网盘开放平台 AppID',
  `app_key`     VARCHAR(128) NOT NULL COMMENT 'AppKey(公开标识)',
  `secret_key`  VARCHAR(255) DEFAULT NULL COMMENT 'SecretKey(ENC 加密存储)',
  `sign_key`    VARCHAR(255) DEFAULT NULL COMMENT 'SignKey(ENC 加密存储,回调签名校验用)',
  `access_token`  VARCHAR(512) DEFAULT NULL COMMENT 'OAuth access_token(ENC 加密,30 天有效)',
  `refresh_token` VARCHAR(512) DEFAULT NULL COMMENT 'OAuth refresh_token(ENC 加密,10 年有效)',
  `token_expires_at` DATETIME DEFAULT NULL COMMENT 'access_token 过期时间',
  `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_family` (`family_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='百度网盘接入凭证表(家庭级)';

-- ------------------------------------------------------------
-- 14. family_notification 消息通知表
--     type 字段区分通知属性：comment/reply/system/扩展模块
--     前缀暂定 sys_，后续可能调整
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_notification`;
CREATE TABLE `family_notification` (
  `id`           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `receiver_id`  BIGINT       NOT NULL COMMENT '接收人ID',
  `type`         VARCHAR(20)  NOT NULL COMMENT '类型: comment/reply/system等',
  `content`      VARCHAR(255) DEFAULT NULL COMMENT '通知摘要',
  `source_id`    BIGINT       DEFAULT NULL COMMENT '来源ID（如评论ID）',
  `content_type` VARCHAR(20)  DEFAULT NULL COMMENT '来源内容类型',
  `content_id`   BIGINT       DEFAULT NULL COMMENT '来源内容ID',
  `is_read`      TINYINT      NOT NULL DEFAULT 0 COMMENT '0未读 1已读',
  `created_at`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_receiver_read` (`receiver_id`, `is_read`),
  KEY `idx_receiver_created` (`receiver_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='消息通知表';

-- ------------------------------------------------------------
-- 15. report_system 系统报表表(操作日志)
--     AOP 切面自动写入，append-only，不可修改/删除
--     operation_type: LOGIN/LOGOUT/CREATE/UPDATE/DELETE/CONFIG
--     module:         AUTH/BLOG/DIARY/ALBUM/PHOTO/USER/COMMENT/HOME
--     result_status:  0 失败 / 1 成功
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `report_system`;
CREATE TABLE `report_system` (
  `id`              BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `operator_id`     BIGINT        DEFAULT NULL COMMENT '操作人ID（匿名操作为空，如登录失败）',
  `operator_name`   VARCHAR(50)   DEFAULT NULL COMMENT '操作人用户名',
  `operation_type`  VARCHAR(20)   NOT NULL COMMENT '操作类型: LOGIN/LOGOUT/CREATE/UPDATE/DELETE/CONFIG',
  `module`          VARCHAR(30)   DEFAULT NULL COMMENT '操作模块: AUTH/BLOG/DIARY/ALBUM/PHOTO/USER/COMMENT/HOME',
  `description`     VARCHAR(255)  DEFAULT NULL COMMENT '操作描述',
  `request_method`  VARCHAR(10)   DEFAULT NULL COMMENT '请求方法: GET/POST/PUT/DELETE',
  `request_url`     VARCHAR(255)  DEFAULT NULL COMMENT '请求URL',
  `request_params`  TEXT          DEFAULT NULL COMMENT '请求参数(JSON)',
  `result_status`   VARCHAR(20)   NOT NULL DEFAULT 'SUCCESS' COMMENT 'SUCCESS成功/FAILED失败',
  `error_msg`       VARCHAR(1000) DEFAULT NULL COMMENT '错误信息',
  `ip`              VARCHAR(50)   DEFAULT NULL COMMENT '操作IP地址',
  `trace_id`        VARCHAR(64)   DEFAULT NULL COMMENT '链路追踪ID（一次请求全局唯一）',
  `cost_time`       BIGINT        DEFAULT NULL COMMENT '耗时(毫秒)',
  `created_at`      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '操作时间',
  PRIMARY KEY (`id`),
  KEY `idx_operator` (`operator_id`),
  KEY `idx_created`  (`created_at`),
  KEY `idx_type`     (`operation_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='系统报表表(操作日志)';

-- ============================================================
-- 内容类 (content_) — 共 6 张表
-- ============================================================

-- ------------------------------------------------------------
-- 16. content_blog 博客表
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `content_blog`;
CREATE TABLE `content_blog` (
  `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `title`       VARCHAR(200) NOT NULL COMMENT '标题',
  `content`     LONGTEXT     COMMENT 'Markdown正文',
  `cover_image` VARCHAR(255) DEFAULT NULL COMMENT '封面图URL',
  `tags`        VARCHAR(255) DEFAULT NULL COMMENT '标签（逗号分隔）',
  `category`    VARCHAR(50)  DEFAULT NULL COMMENT '自定义分类（家庭级，用户自由创建）',
  `author_id`   BIGINT       NOT NULL COMMENT '作者ID',
  `family_id`   BIGINT       DEFAULT NULL COMMENT '所属家庭ID',
`status`      VARCHAR(20) NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT草稿 PUBLISHED已发布',
  `visibility`  VARCHAR(20)  NOT NULL DEFAULT 'FAMILY' COMMENT 'PRIVATE仅自己/CIRCLE亲友圈/FAMILY家庭可见/PUBLIC公开',
  `view_count`  INT          NOT NULL DEFAULT 0 COMMENT '浏览数',
  `like_count`  INT          NOT NULL DEFAULT 0 COMMENT '点赞数',
  `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted`     TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`),
  KEY `idx_author` (`author_id`),
  KEY `idx_family` (`family_id`),
  KEY `idx_family_status_created` (`family_id`, `status`, `deleted`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='博客表';

-- ------------------------------------------------------------
-- 16a. content_blog_category 博客分类表
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `content_blog_category`;
CREATE TABLE `content_blog_category` (
  `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `name`        VARCHAR(50)  NOT NULL COMMENT '分类名称(仅本级名称,不含父级)',
  `parent_id`   BIGINT       DEFAULT NULL COMMENT '父分类ID(NULL=顶级分类)',
  `family_id`   BIGINT       NOT NULL COMMENT '所属家庭ID',
  `sort_order`  INT          NOT NULL DEFAULT 0 COMMENT '排序',
  `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `deleted`     TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_family_parent_name` (`family_id`, `parent_id`, `name`, `deleted`),
  KEY `idx_family` (`family_id`, `deleted`),
  KEY `idx_parent` (`parent_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='博客分类表(自引用树)';

-- ------------------------------------------------------------
-- 17. content_diary 日记表
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `content_diary`;
CREATE TABLE `content_diary` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `content`    TEXT         COMMENT '日记内容',
  `mood`       VARCHAR(20)  DEFAULT NULL COMMENT '心情',
  `weather`    VARCHAR(20)  DEFAULT NULL COMMENT '天气',
  `images`     JSON         DEFAULT NULL COMMENT '图片附件URL数组（最多9张）',
  `doodle`     JSON         DEFAULT NULL COMMENT '信纸涂鸦笔画（{v,strokes:[{t,c,w,s,pts}]}，画在纸上随日记保存）',
  `like_count` INT          NOT NULL DEFAULT 0 COMMENT '点赞数',
  `author_id`  BIGINT       NOT NULL COMMENT '作者ID',
  `family_id`  BIGINT       DEFAULT NULL COMMENT '所属家庭ID',
  `visibility` VARCHAR(20)  NOT NULL DEFAULT 'FAMILY' COMMENT 'PRIVATE仅自己/CIRCLE亲友圈/FAMILY家庭可见/PUBLIC公开',
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted`    TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`),
  KEY `idx_author` (`author_id`),
  KEY `idx_family` (`family_id`),
  KEY `idx_family_created` (`family_id`, `deleted`, `created_at`),
  KEY `idx_touch_picker` (`family_id`, `deleted`, `id` DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='日记表';

-- ------------------------------------------------------------
-- 18. content_photo_album 相册表(2026-08-30 由 content_album 改名)
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `content_photo_album`;
CREATE TABLE `content_photo_album` (
  `id`             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `name`           VARCHAR(100) NOT NULL COMMENT '相册名称',
  `type`           VARCHAR(20)  NOT NULL DEFAULT 'public' COMMENT 'public/private(旧口径,与 visibility 同步)',
  `visibility`     VARCHAR(20)  NOT NULL DEFAULT 'FAMILY' COMMENT '可见范围:PRIVATE仅创建人+家长/CIRCLE亲友圈/FAMILY家庭/PUBLIC公开',
  `cover_photo_url` VARCHAR(255) DEFAULT NULL COMMENT '封面图URL',
  `cover_url`       VARCHAR(255) DEFAULT NULL COMMENT '自定义封面URL(用户上传,优先于照片封面)',
  `share_token`    VARCHAR(16)  DEFAULT NULL COMMENT '分享令牌(混淆ID,游客凭令牌查看相册)',
  `family_id`      BIGINT       NOT NULL COMMENT '家庭ID',
  `parent_id`      BIGINT       DEFAULT NULL COMMENT '父相册ID(层级相册,设备目录映射)',
  `source_device_id` BIGINT     DEFAULT NULL COMMENT '映射来源设备ID(非空=映射相册)',
  `source_path`    VARCHAR(500) DEFAULT NULL COMMENT '设备上的远程目录路径',
  `backup_key`     VARCHAR(64)  DEFAULT NULL COMMENT '自动备份相册标识(android:<设备标识>;NULL=普通相册),同家庭唯一',
  `sync_status`    VARCHAR(20)  DEFAULT NULL COMMENT '映射状态:VALID可访问/OFFLINE设备离线/MISSING目录丢失',
  `last_synced_at` DATETIME     DEFAULT NULL COMMENT '最后同步刷新时间',
  `created_by`     BIGINT       NOT NULL COMMENT '创建用户ID',
  `created_at`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted`        TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  `deleted_at`     DATETIME     DEFAULT NULL COMMENT '逻辑删除时间(回收站,7天后物理清理)',
  PRIMARY KEY (`id`),
  KEY `idx_family` (`family_id`),
  KEY `idx_family_parent` (`family_id`, `parent_id`, `deleted`),
  UNIQUE KEY `uk_share_token` (`share_token`),
  UNIQUE KEY `uk_family_backup_key` (`family_id`, `backup_key`),
  KEY `idx_touch_picker` (`family_id`, `deleted`, `id` DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='相册表';

-- ------------------------------------------------------------
-- 19. content_photo 照片表
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `content_photo`;
CREATE TABLE `content_photo` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `album_id`   BIGINT       NOT NULL COMMENT '所属相册ID',
  `url`        VARCHAR(255) NOT NULL COMMENT '图片URL',
  `title`      VARCHAR(100) DEFAULT NULL COMMENT '照片标题(AI 或手动补充)',
`description` VARCHAR(255) DEFAULT NULL COMMENT '照片描述',
  `taken_at`   DATETIME     DEFAULT NULL COMMENT '拍摄时间',
  `location`   VARCHAR(100) DEFAULT NULL COMMENT '拍摄地点',
  `like_count`  INT          NOT NULL DEFAULT 0 COMMENT '点赞数',
  `author_id`   BIGINT       NOT NULL COMMENT '上传者ID',
  `family_id`  BIGINT       NOT NULL COMMENT '家庭ID',
  `visibility` VARCHAR(20) NOT NULL DEFAULT 'FAMILY' COMMENT '可见范围：PRIVATE仅自己/CIRCLE亲友圈/FAMILY家庭可见/PUBLIC公开',
  `source_path` VARCHAR(500) DEFAULT NULL COMMENT '来源存储路径（一键同步去重用,系统上传为空）',
  `source_fs_id` BIGINT      DEFAULT NULL COMMENT '远程文件fs_id(百度网盘,免列目录直达dlink)',
  `live_video_url` VARCHAR(255) DEFAULT NULL COMMENT '实况照片关联短视频URL(苹果 Live Photo,MOV;普通照片为空)',
  `checksum` VARCHAR(64) DEFAULT NULL COMMENT '内容 SHA-256(客户端计算,自动备份幂等用;NULL=未参与去重)',
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '上传时间',
  `deleted`    TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  `deleted_at` DATETIME     DEFAULT NULL COMMENT '逻辑删除时间(回收站,7天后物理清理)',
  PRIMARY KEY (`id`),
  KEY `idx_album` (`album_id`),
  KEY `idx_author` (`author_id`),
  KEY `idx_family_created` (`family_id`, `deleted`, `created_at`),
  UNIQUE KEY `uk_family_checksum` (`family_id`, `checksum`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='照片表';

-- ------------------------------------------------------------
-- 20. content_video 放映厅视频表（属性参照豆瓣：类型/题材/地区/年份/导演/主演/评分）
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `content_video`;
CREATE TABLE `content_video` (
  `id`             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `title`          VARCHAR(200) NOT NULL COMMENT '片名',
  `original_title` VARCHAR(200) DEFAULT NULL COMMENT '原名（外语片）',
  `media_type`     VARCHAR(20)  NOT NULL DEFAULT 'movie' COMMENT '媒介类型: movie电影/series剧集/other视频',
  `genres`         VARCHAR(200) DEFAULT NULL COMMENT '题材分类（豆瓣分类，逗号分隔，如: 剧情,喜剧）',
  `region`         VARCHAR(100) DEFAULT NULL COMMENT '制片地区',
  `year`           INT          DEFAULT NULL COMMENT '上映年份',
  `language`       VARCHAR(100) DEFAULT NULL COMMENT '语言',
  `duration`       INT          DEFAULT NULL COMMENT '片长（分钟）',
  `episodes`       INT          DEFAULT NULL COMMENT '总集数（剧集）',
  `director`       VARCHAR(200) DEFAULT NULL COMMENT '导演',
  `actors`         VARCHAR(500) DEFAULT NULL COMMENT '主演',
  `rating`         DECIMAL(3,1) DEFAULT NULL COMMENT '豆瓣评分',
  `intro`          TEXT         COMMENT '剧情简介',
  `poster`          VARCHAR(255) DEFAULT NULL COMMENT '海报URL',
  `video_url`      VARCHAR(500) NOT NULL COMMENT '视频文件URL（本地上传/files/ 或设备映射 storage:// 逻辑地址）',
  `uploader_id`    BIGINT       NOT NULL COMMENT '上传者ID',
  `family_id`      BIGINT       NOT NULL COMMENT '家庭ID',
  `visibility` VARCHAR(20) NOT NULL DEFAULT 'FAMILY' COMMENT '可见范围：PRIVATE仅自己/CIRCLE亲友圈/FAMILY家庭可见/PUBLIC公开',
  `source_device_id` BIGINT       DEFAULT NULL COMMENT '来源设备ID（设备目录映射）',
  `source_path`    VARCHAR(500) DEFAULT NULL COMMENT '设备文件去重键 dev:{deviceId}:{path}',
  `source_fs_id`   BIGINT       DEFAULT NULL COMMENT '百度网盘 fs_id',
  `source_dir`     VARCHAR(500) DEFAULT NULL COMMENT '映射的根目录（相对设备，展示用）',
  `sync_status`    VARCHAR(20)  DEFAULT NULL COMMENT 'VALID正常/OFFLINE设备离线/MISSING目录不存在',
  `created_at`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '上传时间',
  `deleted`        TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  `deleted_at`     DATETIME     DEFAULT NULL COMMENT '逻辑删除时间(回收站,7天后物理清理)',
  PRIMARY KEY (`id`),
  KEY `idx_family` (`family_id`),
  KEY `idx_family_created` (`family_id`, `deleted`, `created_at`),
  KEY `idx_family_source` (`family_id`, `deleted`, `source_device_id`),
  KEY `idx_uploader` (`uploader_id`),
  KEY `idx_touch_picker` (`family_id`, `deleted`, `id` DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='放映厅视频表';

-- ------------------------------------------------------------
-- 21. content_video_wish 想看请求表（库存没有的片子，成员提交想看）
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `content_video_wish`;
CREATE TABLE `content_video_wish` (
  `id`           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `title`        VARCHAR(200) NOT NULL COMMENT '想看的片名',
  `genres`       VARCHAR(200) DEFAULT NULL COMMENT '题材分类（豆瓣分类，逗号分隔）',
  `reason`       VARCHAR(500) DEFAULT NULL COMMENT '备注/为什么想看',
`status`       VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING待入库 IMPORTED已入库',
  `requester_id` BIGINT       NOT NULL COMMENT '提交人ID',
  `family_id`    BIGINT       NOT NULL COMMENT '家庭ID',
  `created_at`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '提交时间',
  `deleted`      TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`),
  KEY `idx_family` (`family_id`),
  KEY `idx_requester` (`requester_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='想看请求表';

-- ------------------------------------------------------------
-- 22. content_comment 评论表（二级结构：评论+回复）
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `content_comment`;
CREATE TABLE `content_comment` (
  `id`               BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `content_type`     VARCHAR(20) NOT NULL COMMENT '被评论内容类型: blog/diary/photo',
  `content_id`       BIGINT      NOT NULL COMMENT '被评论内容ID',
  `parent_id`        BIGINT      DEFAULT NULL COMMENT '父评论ID（NULL为顶级评论）',
  `reply_to_user_id` BIGINT      DEFAULT NULL COMMENT '被回复用户ID（回复时填）',
  `content`          TEXT        NOT NULL COMMENT '评论内容',
  `author_id`        BIGINT      NOT NULL COMMENT '评论人ID',
  `family_id`        BIGINT      NOT NULL COMMENT '家庭ID',
  `created_at`       DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '评论时间',
  `deleted`          TINYINT     NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`),
  KEY `idx_content` (`content_type`, `content_id`, `deleted`, `created_at`),
  KEY `idx_parent`  (`parent_id`),
  KEY `idx_author`  (`author_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='评论表';

-- ------------------------------------------------------------
-- 21. content_visibility 内容可见范围表
--     当内容 visibility=1(指定成员) 或 2(指定群组) 时记录可见对象
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `content_visibility`;
CREATE TABLE `content_visibility` (
  `id`           BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `content_type` VARCHAR(20) NOT NULL COMMENT '内容类型: blog/diary/photo',
  `content_id`   BIGINT      NOT NULL COMMENT '内容ID',
  `target_type`  VARCHAR(20) NOT NULL COMMENT '目标类型: member/group',
  `target_id`    BIGINT      NOT NULL COMMENT '成员ID 或 群组ID',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_content_target` (`content_type`, `content_id`, `target_type`, `target_id`),
  KEY `idx_content` (`content_type`, `content_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='内容可见范围表';

-- ------------------------------------------------------------
-- 22. content_like 点赞表（统一点赞，UNIQUE 防重复）
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `content_like`;
CREATE TABLE `content_like` (
  `id`           BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `content_type` VARCHAR(20) NOT NULL COMMENT '内容类型: blog/diary/photo',
  `content_id`   BIGINT      NOT NULL COMMENT '被点赞内容ID',
  `user_id`      BIGINT      NOT NULL COMMENT '点赞人ID',
  `family_id`    BIGINT      DEFAULT NULL COMMENT '家庭ID',
  `created_at`   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '点赞时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_type_content_user` (`content_type`, `content_id`, `user_id`),
  KEY `idx_content` (`content_type`, `content_id`),
  KEY `idx_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='点赞表';

-- ------------------------------------------------------------
-- 23. family_apply 家庭入家申请表
--     搜索家庭ID后提交申请，户主/管理员审核（V3.6 多家庭）
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_apply`;
CREATE TABLE `family_apply` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`    BIGINT       NOT NULL COMMENT '申请人ID',
  `family_id`  BIGINT       NOT NULL COMMENT '目标家庭ID',
  `message`    VARCHAR(255) DEFAULT NULL COMMENT '申请留言',
`status`     VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING待审核 APPROVED通过 REJECTED拒绝',
  `handled_by` BIGINT       DEFAULT NULL COMMENT '审核人ID',
  `handled_at` DATETIME     DEFAULT NULL COMMENT '审核时间',
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '申请时间',
  PRIMARY KEY (`id`),
  KEY `idx_user` (`user_id`),
  KEY `idx_family_status` (`family_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭入家申请表';

-- ------------------------------------------------------------
-- V10.76 sys_kada_snippet 咔哒卡带社区发布(V10.76)
--   用户在咔哒里发布卡带 → 本表存待审内容 → 机器复检 + OPS 人工审核 → 通过后
--   写入 /files/kada/snippets/community/ 并重建 community/index.json。
--   content_json 是**规范化后的子集 Config**（不含 settings / folders / 本机路径）；
--   危险等级与法务关键词只作审核提示，不自动上架。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `sys_kada_snippet`;
CREATE TABLE `sys_kada_snippet` (
  `id`                BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `name`              VARCHAR(60)   NOT NULL COMMENT '卡带名称',
  `description`       VARCHAR(500)  NOT NULL DEFAULT '' COMMENT '一句话说明',
  `author`            VARCHAR(40)   NOT NULL DEFAULT '匿名' COMMENT '发布者昵称',
  `tags`              VARCHAR(500)  NOT NULL DEFAULT '[]' COMMENT '标签 JSON 数组',
  `content_json`      MEDIUMTEXT    NOT NULL COMMENT '规范化后的卡带 JSON',
  `content_sha256`    CHAR(64)      NOT NULL COMMENT '内容 SHA-256(去重)',
  `danger_level`      TINYINT       NOT NULL DEFAULT 0 COMMENT '机器判定危险等级:0安全/1低/2中/3高',
  `findings_json`     VARCHAR(2000) NOT NULL DEFAULT '[]' COMMENT '机器审核发现 JSON 数组',
  `legal_flags_json`  VARCHAR(1000) NOT NULL DEFAULT '[]' COMMENT '法务关键词命中 JSON 数组',
  `status`            VARCHAR(16)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/REJECTED',
  `submitter_ip`      VARCHAR(64)   NOT NULL DEFAULT '' COMMENT '提交 IP(限流与追溯)',
  `reviewer_id`       BIGINT        DEFAULT NULL COMMENT '审核人 ID',
  `review_note`       VARCHAR(500)  DEFAULT NULL COMMENT '审核备注',
  `reviewed_at`       DATETIME      DEFAULT NULL COMMENT '审核时间',
  `published_url`     VARCHAR(500)  DEFAULT NULL COMMENT '上架后的卡带地址',
  `created_at`        DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '提交时间',
  `updated_at`        DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_status_created` (`status`, `created_at`),
  KEY `idx_sha` (`content_sha256`),
  KEY `idx_ip_created` (`submitter_ip`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='咔哒卡带社区发布与人工审核';

-- ============================================================
-- 初始化数据
-- ============================================================

-- ------------------------------------------------------------
-- 22. 初始化五个预设角色
--     OPS = 运维管理员（V3.8,系统级角色,仅访问 /ops 运维页,不属任何家庭）
-- ------------------------------------------------------------
INSERT INTO `sys_role` (`role_code`, `role_name`, `description`) VALUES
('OWNER',  '家长', '家庭创建者，拥有全部权限'),
('MEMBER', '成员', '家庭成员，可发布内容、评论、上传照片'),
('CHILD',  '孩童', '家庭孩童，可发布内容并控制可见范围（含对家长隐藏）'),
('GUEST',  '访客', '家庭访客，仅可浏览公开内容'),
('OPS',    '运维管理员', '系统运维（V3.8），仅访问运维页面，不涉及任何家庭数据');

-- ------------------------------------------------------------
-- 23. 初始化权限点（按模块划分）
-- ------------------------------------------------------------
INSERT INTO `sys_auth` (`auth_code`, `auth_name`, `module`, `description`) VALUES
-- 认证模块
('auth:login',         '登录',       'AUTH',    '系统登录'),
('auth:logout',        '登出',       'AUTH',    '系统登出'),
('auth:register',      '注册',       'AUTH',    '通过邀请码注册'),
('auth:reset_password','密码重置',   'AUTH',    '邮箱找回密码'),
-- 用户管理模块
('user:manage',        '成员管理',   'USER',    '查看/移除/改角色'),
('user:view',          '查看成员',   'USER',    '查看家庭成员列表'),
('user:update_profile','修改资料',   'USER',    '修改自己的资料'),
-- 家庭模块
('family:manage',      '家庭管理',   'FAMILY',  '修改家庭信息、封面'),
-- 博客模块
('blog:create',        '发布博客',   'BLOG',    '创建博客'),
('blog:update',        '修改博客',   'BLOG',    '修改自己的博客'),
('blog:delete',        '删除博客',   'BLOG',    '删除自己的博客'),
('blog:view',          '查看博客',   'BLOG',    '查看博客（受可见范围限制）'),
-- 日记模块
('diary:create',       '写日记',     'DIARY',   '创建日记'),
('diary:update',       '修改日记',   'DIARY',   '修改自己的日记'),
('diary:delete',       '删除日记',   'DIARY',   '删除自己的日记'),
('diary:view',         '查看日记',   'DIARY',   '查看日记（受可见范围限制）'),
-- 相册模块
('album:create',       '创建相册',   'ALBUM',   '创建相册'),
('album:manage',       '管理相册',   'ALBUM',   '修改/删除相册'),
('album:view',         '查看相册',   'ALBUM',   '查看相册'),
-- 照片模块
('photo:upload',       '上传照片',   'PHOTO',   '上传照片到相册'),
('photo:delete',       '删除照片',   'PHOTO',   '删除自己上传的照片'),
('photo:view',         '查看照片',   'PHOTO',   '查看照片（受可见范围限制）'),
-- 评论模块
('comment:create',     '发表评论',   'COMMENT', '发表评论或回复'),
('comment:delete',     '删除评论',   'COMMENT', '删除自己的评论'),
-- 首页模块
('home:manage',        '首页配置',   'HOME',    '管理首页模块'),
-- 邀请码模块
('invite:create',      '生成邀请码', 'INVITE',  '生成家庭邀请码'),
-- 操作日志模块
('log:view',           '查看日志',   'LOG',     '查看系统操作日志（仅家长）'),
-- 积分商城模块
('points:manage',      '积分商品管理', 'POINTS', '上架/下架积分商品、核销兑换（仅家长）'),
-- 存储管理模块（V4.1）
('storage:manage',     '存储管理',   'STORAGE', '管理存储设备、一键同步、浏览设备文件（仅家长）'),
-- 运维模块（V3.8）
('ops:view',           '运维查看',     'OPS',    '查看系统资源统计/服务器状态/操作日志（仅运维管理员）'),
-- 电子图书模块（V7.1）
('library:manage',     '图书管理',     'LIBRARY', '上传/修改/删除电子书'),
-- 家庭保险箱模块（V9.98）
('vault:view',         '查看保险箱',   'VAULT',   '查看账号密码条目（受可见范围限制）'),
('vault:manage',       '管理保险箱',   'VAULT',   '新增/修改/删除账号密码条目'),
-- 家庭贷款记录模块（V9.101）
('loan:view',          '查看贷款记录', 'LOAN',    '查看家庭贷款与还款流水'),
('loan:manage',        '管理贷款记录', 'LOAN',    '新增/修改/删除贷款、利率调整与提前还款事件'),
-- 智能家居中控模块（V10.5）
('iot:control',        '控制智能设备', 'IOT',     '开关/调节家里的灯光、开关与传感器设备'),
-- 放映厅播放（V10.8:播放地址带媒体服务器直连令牌,不发 GUEST）
('media:play',         '播放媒体库作品', 'MEDIA', '获取放映厅作品播放地址');

-- ------------------------------------------------------------
-- 24. 角色-权限映射
--     OWNER: 全部权限
--     MEMBER: 除家庭管理/成员管理/邀请码/日志查看外的全部
--     CHILD:  内容相关权限（含控制可见范围）
--     GUEST:  仅查看公开内容
-- ------------------------------------------------------------
-- OWNER 拥有全部权限
-- OWNER 拥有全部权限(ops:view 除外:该权限属系统级 OPS 角色,由 OpsAccessFilter 按 OPS 绑定
-- 判定,不随家庭角色发放——发给 OWNER 会让前端权限数组与后端隔离口径不一致)
INSERT INTO `sys_role_auth` (`role_id`, `auth_id`)
SELECT r.id, a.id FROM `sys_role` r, `sys_auth` a
WHERE r.role_code = 'OWNER'
  AND a.auth_code <> 'ops:view';

-- MEMBER 权限
INSERT INTO `sys_role_auth` (`role_id`, `auth_id`)
SELECT r.id, a.id FROM `sys_role` r, `sys_auth` a
WHERE r.role_code = 'MEMBER'
  AND a.auth_code IN (
    'auth:login','auth:logout','auth:reset_password',
    'user:view','user:update_profile',
    'blog:create','blog:update','blog:delete','blog:view',
    'diary:create','diary:update','diary:delete','diary:view',
    'album:create','album:view',
    'photo:upload','photo:delete','photo:view',
    'comment:create','comment:delete',
    'library:manage',
    'vault:view','vault:manage',
    'loan:view','loan:manage',
    'iot:control',
    'media:play'
  );

-- CHILD 权限
INSERT INTO `sys_role_auth` (`role_id`, `auth_id`)
SELECT r.id, a.id FROM `sys_role` r, `sys_auth` a
WHERE r.role_code = 'CHILD'
  AND a.auth_code IN (
    'auth:login','auth:logout','auth:reset_password',
    'user:update_profile',
    'blog:create','blog:update','blog:delete','blog:view',
    'diary:create','diary:update','diary:delete','diary:view',
    'album:view','photo:upload','photo:view',
    'comment:create','comment:delete',
    'vault:view','vault:manage',
    'loan:view','loan:manage',
    'iot:control',
    'media:play'
  );

-- GUEST 权限（仅浏览公开内容）
INSERT INTO `sys_role_auth` (`role_id`, `auth_id`)
SELECT r.id, a.id FROM `sys_role` r, `sys_auth` a
WHERE r.role_code = 'GUEST'
  AND a.auth_code IN (
    'auth:login','auth:logout',
    'blog:view','diary:view','album:view','photo:view'
  );

-- OPS 权限（仅运维查看;OPS 账号也受 OpsAccessFilter 白名单限制,只放行 /ops/** 与 /auth/**）
INSERT INTO `sys_role_auth` (`role_id`, `auth_id`)
SELECT r.id, a.id FROM `sys_role` r, `sys_auth` a
WHERE r.role_code = 'OPS'
  AND a.auth_code IN ('ops:view');

-- ------------------------------------------------------------
-- 25. 初始化默认首页模块（后期新增功能只需 INSERT 一条记录）
-- ------------------------------------------------------------
INSERT INTO `sys_home_module` (`code`, `title`, `icon`, `path`, `category`, `position`, `sort_order`, `enabled`) VALUES
('blog',   '博客', 'icon-blog',   '/blog',   'content', 'left',   1, 1),
('diary',  '日记本', 'icon-diary',  '/diary',  'content', 'left',   2, 1),
('album',  '相册', 'icon-album',  '/album',  'album',   'left',   3, 1),
  ('cinema', '放映厅', 'icon-cinema', '/cinema', 'content', 'left', 5, 1),
('music',  '音乐',   'icon-music',  '/music',  'content', 'left', 6, 1),
('library','书架',     'icon-library','/library','content',  'left',  20, 1),
('games',  '小游戏', 'icon-games',   '/games',  'content',  'left',  21, 1);
-- 生活组:厨房恒为组内第 1 位;组内相对序生效,与 content 组数值交错无影响。
-- health(V12.89):生活组排在保险箱(14)之后、聊天室(16)之前;首页卡与移动端导航同源。
-- 家庭组(V10.85):物品定位/家庭公告/智能家居 从生活组拆出,侧栏固定排在生活之后;
-- 组内相对序 member(3) < item(4) < announcement(15) < iot(16)。工具箱(V12.23)归回生活组殿后(17)。
-- 照片瀑布已并入相册,不再单列为模块。
-- member(V10.94):从 social 组并入家庭组并排在首位,「成员」分组随之消失。
-- reminder/anniversary(V10.88):入口并入「日程提醒」(原家庭计划)页,置 enabled=0 保留行与路由映射兜底旧链接。
INSERT INTO `sys_home_module` (`code`, `title`, `icon`, `path`, `category`, `position`, `sort_order`, `enabled`) VALUES
('item',      '物品定位', 'icon-item',      '/item',   'family', 'left',  4, 1),
('touch',     '一碰即达', 'icon-touch',     '/touch','life', 'left', 16, 1),
('kitchen',   '厨房',     'icon-kitchen',   '/kitchen','life', 'left',  5, 1),
('reminder',  '今日提醒', 'icon-reminder',  '/reminder','life','left',  6, 0),
('plan',      '日程提醒', 'icon-plan',      '/plan',   'life', 'left',  7, 1),
('anniversary','纪念日',  'icon-anniversary','/anniversary','life','left', 8, 0),
('book',      '记账本',   'icon-book',      '/book',   'life', 'left',  9, 1),
('wish',      '愿望单',   'icon-wish',      '/wish',   'life', 'left', 10, 1),
('task',      '任务悬赏', 'icon-task',      '/task',   'life', 'left', 11, 1),
('points',    '积分商城', 'icon-points',    '/points', 'life', 'left', 12, 1),
('tree',      '家谱',     'icon-tree',      '/tree',   'life', 'left', 13, 0),
('vault',     '保险箱',   'icon-vault',     '/vault',  'life', 'left', 14, 1),
('health',    '健康',     'icon-health',    '/health', 'life', 'left', 15, 1),
('chat',      '聊天室',   'icon-chat',      '/chat',   'life', 'left', 16, 1),
('tools',     '工具箱',   'icon-tools',     '/tools',  'life', 'left', 17, 1),
('member', '家庭成员', 'icon-member', '/member', 'family',  'right',  3, 1),
('storage','文件浏览','icon-storage','/storage/files','system',  'left',  16, 1);
-- 停用行说明:`tree`(家谱)已并入「家庭成员」页的图谱标签,停用独立入口(旧 /tree 仍重定向到 /member?tab=tree);
-- 原 `cover`(家庭封面 /cover)停用行已删除——无路由、
-- 无 NAV_PATHS 映射,任何状态下都到不了,属死种子(2026-10-05 治理轮)。

-- ------------------------------------------------------------
-- 26. 初始家庭 + 管理员账号
--     admin 初始密码为开发专用值（明文记于本地 docs/新人上手指南.md，不入 git），
--     下方为其 BCrypt 哈希；must_change_password=1：首次登录后强制改密（防公开仓库默认密码滥用）
-- ------------------------------------------------------------
INSERT INTO `sys_family_info` (`name`, `cover_text`, `cover_subtitle`, `is_default`)
VALUES ('我的家庭', '欢迎来到我们的家庭空间', '记录点滴 共享温情', 1);
SET @fid = LAST_INSERT_ID();

INSERT INTO `sys_user` (`username`, `password`, `nickname`, `email`, `family_id`, `status`, `must_change_password`)
VALUES ('admin',
        '$2a$10$hZckSawNUXiKhncldpY78.W00HZjp8WC/XCBlL6Z8SXc9Y3wrIuIK',
        '管理员', 'admin@ihomy.local', @fid, 'ACTIVE', 1);
SET @uid = LAST_INSERT_ID();

-- 绑定 admin 为该家庭的 OWNER
INSERT INTO `sys_user_role` (`user_id`, `role_id`, `family_id`)
SELECT @uid, id, @fid FROM `sys_role` WHERE `role_code` = 'OWNER';

-- 设置家庭家长
UPDATE `sys_family_info` SET `owner_id` = @uid WHERE `id` = @fid;

-- ------------------------------------------------------------
-- 26.1 运维管理员账号（V3.8）
--     ops / ops@ihomy.local,初始密码为开发专用值（明文记于本地 docs/新人上手指南.md，与 admin 不同）；
--     must_change_password=1：首次登录强制改密（公开仓库哈希可离线爆破，改密前令牌被后端限制只能改密/登出）
--     两条角色绑定：① family_id=NULL 的系统级绑定（OpsAccessFilter/AuthService 的 isOps 判定依据，
--     countOpsRole 要求 family_id IS NULL）；② 带演示家庭的占位绑定（仅为了让登录时
--     selectRoleCodeByUserAndFamily 解析出 role=OPS → 前端识别为纯运维账号并被路由到 /ops）。
--     缺 ① 会让该账号 isOps=false（运维页按「家长」渲染、看不到系统级标签）。
--     实际访问由 OpsAccessFilter 白名单限制为 /ops/** 与 /auth/**,不会读到任何家庭数据。
-- ------------------------------------------------------------
INSERT INTO `sys_user` (`username`, `password`, `nickname`, `email`, `family_id`, `status`, `must_change_password`)
VALUES ('ops',
        '$2a$10$EBR.GIYUae6QGVabdcEHKuXgVwuTT6Kz/KtnMTCzn0ND0gcepNvhK',
        '运维管理员', 'ops@ihomy.local', @fid, 'ACTIVE', 1);
SET @opsid = LAST_INSERT_ID();

-- ① 系统级 OPS 绑定（family_id=NULL）
INSERT INTO `sys_user_role` (`user_id`, `role_id`, `family_id`)
SELECT @opsid, id, NULL FROM `sys_role` WHERE `role_code` = 'OPS';

-- ② 家庭占位绑定（承载登录时的角色解析）
INSERT INTO `sys_user_role` (`user_id`, `role_id`, `family_id`)
SELECT @opsid, id, @fid FROM `sys_role` WHERE `role_code` = 'OPS';

-- ------------------------------------------------------------
-- 27. 初始化家庭纪念日（示例,家长登录后可增改）
--     家庭纪念日: 阳历 5月20日（家庭级,无关联成员）
--     管理员生日: 农历 五月初三（关联管理员账号,经 family_anniversary_member）
-- ------------------------------------------------------------
INSERT INTO `family_anniversary` (`name`, `calendar`, `month`, `day`, `is_leap`, `family_id`, `recurring`, `created_by`)
VALUES ('家庭纪念日', 'solar', 5, 20, 0, @fid, 'YEARLY', @uid);
INSERT INTO `family_anniversary` (`name`, `calendar`, `month`, `day`, `is_leap`, `family_id`, `recurring`, `created_by`)
VALUES ('管理员的生日', 'lunar', 5, 3, 0, @fid, 'YEARLY', @uid);
SET @anniv_birthday = LAST_INSERT_ID();
INSERT INTO `family_anniversary_member` (`anniversary_id`, `user_id`, `family_id`)
VALUES (@anniv_birthday, @uid, @fid);

-- ------------------------------------------------------------
-- 28. 演示家庭（V3.6）
--     1 号家庭标记 is_demo=1 + is_public=1 + is_default=1：未登录访客(游客)默认看到的就是它
--     （PublicController.resolveFamily → FamilyMapper.selectDefault 取 is_default=1 的家庭），
--     所以这一家庭的内容就是「未登录访问的效果」，须保证饱满（见下方 28.1）。
--     三个演示账号 demo_owner/member/child 可登录（对应 OWNER/MEMBER/CHILD 角色绑定），
--     开发端登录页预填凭证走前端 .env.development.local 的 VITE_DEMO_*（密码不入仓库）。
-- ------------------------------------------------------------
UPDATE `sys_family_info` SET `is_demo` = 1, `name` = 'ihomy 演示家庭',
  `is_public` = 1,
  `cover_text` = '欢迎来到 ihomy 演示家庭',
  `cover_subtitle` = '这里展示了 ihomy 的全部功能效果',
  `description` = '这是一个预置的演示家庭，用于展示 ihomy 的功能效果。注册并创建你自己的家庭开始使用吧。',
  `share_token` = '98a06619927f11f1'
WHERE `id` = @fid;

INSERT INTO `sys_user` (`username`, `password`, `nickname`, `email`, `family_id`, `status`, `is_fake`) VALUES
('demo_owner',  '$2a$10$MMmotIRvLudAi0cV6SI95OemGUMiRJUv/hZMETo.GQzAFBElEA8GK', '演示爸爸', 'demo@ihomy.local', @fid, 'ACTIVE', 0),
('demo_member', '$2a$10$MMmotIRvLudAi0cV6SI95OemGUMiRJUv/hZMETo.GQzAFBElEA8GK', '演示妈妈', 'demo2@ihomy.local', @fid, 'ACTIVE', 0),
('demo_child',  '$2a$10$MMmotIRvLudAi0cV6SI95OemGUMiRJUv/hZMETo.GQzAFBElEA8GK', '演示小宝', 'demo3@ihomy.local', @fid, 'ACTIVE', 0);
INSERT INTO `sys_user_role` (`user_id`, `role_id`, `family_id`)
SELECT u.id, r.id, u.family_id FROM `sys_user` u
JOIN `sys_role` r ON r.role_code = CASE u.username
  WHEN 'demo_owner' THEN 'OWNER' WHEN 'demo_member' THEN 'MEMBER' ELSE 'CHILD' END
WHERE u.email IN ('demo@ihomy.local', 'demo2@ihomy.local', 'demo3@ihomy.local');

UPDATE `sys_family_info` SET `owner_id` = (SELECT id FROM `sys_user` WHERE username = 'demo_owner') WHERE `id` = @fid;

INSERT INTO `content_blog` (`title`, `content`, `author_id`, `family_id`, `status`, `visibility`, `view_count`, `category`) VALUES
('欢迎使用 ihomy', '## 欢迎加入 ihomy\n\nihomy 是家庭共用软件，支持博客、日记、相册、放映厅等功能。\n\n- 博客：记录家庭大事小事\n- 日记本：写心情日记\n- 相册：存放全家照片\n- 放映厅：上传全家一起看的电影和视频\n\n点击右上角「注册」，创建属于你自己的家庭吧！',
 (SELECT id FROM `sys_user` WHERE username = 'demo_owner'), @fid, 'PUBLISHED', 'PUBLIC', 12, '未分类'),
('周末一起去野餐', '这个周末天气不错，我们全家一起去郊外野餐吧！\n\n- 地点：城市公园\n- 时间：周六上午 10 点\n- 记得带上野餐垫、风筝和零食！',
 (SELECT id FROM `sys_user` WHERE username = 'demo_owner'), @fid, 'PUBLISHED', 'PUBLIC', 8, '家庭时光'),
('小宝第一次上台表演', '今天小宝在幼儿园的文艺汇演上表演了舞蹈，跳得特别棒！\n\n虽然有点紧张，但是全程没有出错，爸爸妈妈为你骄傲！',
 (SELECT id FROM `sys_user` WHERE username = 'demo_child'), @fid, 'PUBLISHED', 'FAMILY', 15, '育儿亲子');

-- 初始博客分类(演示家庭;新建家庭由 BlogService.seedDefaultCategories 注入同一套,未分类固定最后)
INSERT INTO `content_blog_category` (`name`, `family_id`, `sort_order`) VALUES
('生活随笔', @fid, 1), ('家庭时光', @fid, 2), ('旅行游记', @fid, 3), ('美食记录', @fid, 4), ('育儿亲子', @fid, 5),
('健康运动', @fid, 6), ('读书笔记', @fid, 7), ('兴趣爱好', @fid, 8), ('未分类', @fid, 9);

INSERT INTO `content_diary` (`content`, `mood`, `weather`, `author_id`, `family_id`, `visibility`)
VALUES ('今天全家一起去爬山，山顶的风景特别美，拍了好多照片。', '开心', '晴', 
 (SELECT id FROM `sys_user` WHERE username = 'demo_member'), @fid, 'FAMILY'),
('晚饭后一家人坐在沙发上看电影，小宝看着看着睡着了。', '温馨', '阴',
 (SELECT id FROM `sys_user` WHERE username = 'demo_member'), @fid, 'FAMILY');

INSERT INTO `family_anniversary` (`name`, `calendar`, `month`, `day`, `is_leap`, `family_id`, `recurring`, `created_by`)
VALUES ('结婚纪念日', 'solar', 6, 18, 0, @fid, 'YEARLY', (SELECT id FROM `sys_user` WHERE username = 'demo_owner'));

-- ------------------------------------------------------------
-- 28.1 演示内容补满（V10.28）：见文件末尾「66. 演示家庭内容补满」段
--      该段要写 content_wish 等在建表序列上靠后的表（本文件把演示种子插在
--      建表中间，早于此处的表才可用），故只能放在全部建表之后。
-- ------------------------------------------------------------

-- ------------------------------------------------------------
-- 28. 签到表（积分商城 V3.4，user_id+checkin_date 唯一，每日一次）
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_checkin`;
CREATE TABLE `family_checkin` (
  `id`          BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`     BIGINT   NOT NULL COMMENT '签到用户ID',
  `family_id`   BIGINT   NOT NULL COMMENT '所属家庭ID',
  `checkin_date` DATE     NOT NULL COMMENT '签到日期（当天一次）',
  `points`      INT      NOT NULL DEFAULT 0 COMMENT '本次获得积分',
  `streak`      INT      NOT NULL DEFAULT 1 COMMENT '连续签到天数',
  `created_at`  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '签到时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_date` (`user_id`, `checkin_date`),
  KEY `idx_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='每日签到表';

-- ------------------------------------------------------------
-- 29. 积分流水表（每笔变动一行，balance 为变动后余额，可直查余额）
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_points_record`;
CREATE TABLE `family_points_record` (
  `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`     BIGINT       NOT NULL COMMENT '用户ID',
  `family_id`   BIGINT       NOT NULL COMMENT '所属家庭ID',
  `change_type` VARCHAR(20)  NOT NULL COMMENT '变动类型: CHECKIN=签到/REWARD=内容奖励/REDEEM=兑换支出',
  `change`      INT          NOT NULL COMMENT '变动积分（正加负减）',
  `balance`     INT          NOT NULL COMMENT '变动后余额',
  `remark`      VARCHAR(100) DEFAULT NULL COMMENT '备注（如"发布博客""兑换 洗碗券"）',
  `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '发生时间',
  PRIMARY KEY (`id`),
  KEY `idx_user` (`user_id`),
  KEY `idx_family` (`family_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='积分流水表';

-- ------------------------------------------------------------
-- 30. 积分商品表（家长上架的家庭虚拟物品，如"洗碗券"）
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_points_product`;
CREATE TABLE `family_points_product` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`  BIGINT       NOT NULL COMMENT '所属家庭ID',
  `name`       VARCHAR(50)  NOT NULL COMMENT '商品名称',
  `icon`       VARCHAR(50)  DEFAULT NULL COMMENT '图标（emoji 或图标名）',
  `points`     INT          NOT NULL COMMENT '所需积分',
  `stock`      INT          NOT NULL DEFAULT -1 COMMENT '库存上限（-1=不限量）',
  `per_limit`  INT          NOT NULL DEFAULT 1 COMMENT '每人限兑次数（0=不限）',
  `enabled`    TINYINT      NOT NULL DEFAULT 1 COMMENT '0下架 1上架',
  `created_by` BIGINT       NOT NULL COMMENT '上架人（家长）ID',
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '上架时间',
  PRIMARY KEY (`id`),
  KEY `idx_family` (`family_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='积分商品表';

-- ------------------------------------------------------------
-- 31. 兑换订单表（商品快照防改价追溯）
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_points_order`;
CREATE TABLE `family_points_order` (
  `id`           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`      BIGINT       NOT NULL COMMENT '兑换人ID',
  `family_id`    BIGINT       NOT NULL COMMENT '所属家庭ID',
  `product_id`   BIGINT       NOT NULL COMMENT '商品ID',
  `product_name` VARCHAR(50)  NOT NULL COMMENT '商品名称快照',
  `points_spent` INT          NOT NULL COMMENT '消耗积分',
`status`       VARCHAR(20)   NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING待核销 REDEEMED已核销',
  `created_at`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '兑换时间',
  PRIMARY KEY (`id`),
  KEY `idx_user` (`user_id`, `created_at`),
  KEY `idx_family` (`family_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='积分兑换订单表';

-- ------------------------------------------------------------
-- 31.1 积分获取规则表（家长配置哪些功能能得积分、得多少;缺行读取时回退代码默认值）
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_points_rule`;
CREATE TABLE `family_points_rule` (
  `id`           BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`    BIGINT      NOT NULL COMMENT '所属家庭ID',
  `feature_code` VARCHAR(40) NOT NULL COMMENT '功能code(见 common/PointsRuleConst.FEATURES)',
  `enabled`      TINYINT     NOT NULL DEFAULT 1 COMMENT '是否允许该功能获取积分:0关闭 1开启',
  `points`       INT         NOT NULL DEFAULT 0 COMMENT '每次/每单位获取积分(任务此项不生效)',
  `created_at`   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_family_feature` (`family_id`, `feature_code`),
  KEY `idx_family` (`family_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='积分获取规则表';

-- ------------------------------------------------------------
-- 32. 悬赏任务表（V3.4 任务悬赏:成员发布任务,他人领取完成,发布者确认后发奖励）
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_task`;
CREATE TABLE `family_task` (
  `id`            BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`     BIGINT        NOT NULL COMMENT '所属家庭ID',
  `title`         VARCHAR(100)  NOT NULL COMMENT '任务标题',
  `description`   VARCHAR(500)  DEFAULT NULL COMMENT '任务描述',
  `reward_type`   VARCHAR(20)   NOT NULL DEFAULT 'NONE' COMMENT '奖励类型: NONE无奖励/POINTS积分/ITEM自定义物品',
  `reward_points` INT           NOT NULL DEFAULT 0 COMMENT '积分奖励数（reward_type=1 时生效）',
  `reward_item`   VARCHAR(100)  DEFAULT NULL COMMENT '自定义物品奖励描述（reward_type=2 时生效）',
  `status`        VARCHAR(20)   NOT NULL DEFAULT 'OPEN' COMMENT '状态: OPEN待领取/IN_PROGRESS进行中/REVIEW待确认/DONE已完成/CANCELLED已取消',
  `created_by`    BIGINT        NOT NULL COMMENT '发布人ID',
  `assignee_id`   BIGINT        DEFAULT NULL COMMENT '领取人ID（进行中/待确认时非空）',
  `created_at`    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '发布时间',
  `updated_at`    DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_family` (`family_id`, `created_at`),
  KEY `idx_created` (`created_by`),
  KEY `idx_assignee` (`assignee_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='悬赏任务表';

-- ------------------------------------------------------------
-- 33. 提醒事项表（V3.4 今日提醒:站内通知触发,repeat_type 支持一次性/每日/每周/每月/每年）
--     remind_date 语义:一次性=触发当天;每周=基准星期;每月=日号基准;每年=锚定公历日(展示/排序用)
--     plan_id 非空 = 由家庭计划托管(单向:计划→提醒,提醒侧不改计划状态)
--     V10.95 循环提醒扩展:YEARLY + 阳历/农历 + 闰月,日历口径只在 common/RepeatSchedule 一处
--     V19.26 全类型可农历录入(农历每月按农历日号判定,遇闰月不触发)
--     V13.86 提醒方式:notify_channels 逗号分隔 EMAIL/APP(NULL 或空=仅应用内);
--           last_notified_date = 到点通知原子抢占日期(邮件/应用内共用,防 5 分钟重复推送)
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_reminder`;
CREATE TABLE `family_reminder` (
  `id`          BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`   BIGINT        NOT NULL COMMENT '所属家庭ID',
  `title`       VARCHAR(100)  NOT NULL COMMENT '提醒标题',
  `content`     VARCHAR(500)  DEFAULT NULL COMMENT '提醒内容',
  `remind_date` DATE          NOT NULL COMMENT '基准日期(一次性=当天/每周=星期基准/每月=日号基准/每年=锚定公历日)',
  `remind_time` TIME          NOT NULL COMMENT '触发时刻（每日重复的时刻）',
  `repeat_type` VARCHAR(20)   NOT NULL DEFAULT 'ONCE' COMMENT 'ONCE一次性/DAILY每日/WEEKLY每周/MONTHLY每月/YEARLY每年',
  `calendar`    VARCHAR(20)   NOT NULL DEFAULT 'solar' COMMENT '历法: solar阳历/lunar农历（任意周期均可农历录入）',
  `lunar_month` TINYINT       DEFAULT NULL COMMENT '农历月(1-12,农历完整日期/每年必填;农历每月置空)',
  `lunar_day`   TINYINT       DEFAULT NULL COMMENT '农历日(1-30,农历录入时必填)',
  `is_leap`     TINYINT       NOT NULL DEFAULT 0 COMMENT '农历是否闰月: 0否/1是（农历每月遇闰月不触发）',
  `done`        TINYINT       NOT NULL DEFAULT 0 COMMENT '0未完成 1已完成(每年/每日等循环提醒恒为0,按日完成记录见 family_reminder_check)',
  `notify_channels`   VARCHAR(50) DEFAULT NULL COMMENT '提醒方式(逗号分隔):EMAIL邮件/APP应用内;NULL或空=仅应用内',
  `last_notified_date` DATE       DEFAULT NULL COMMENT '最近一次到点通知日期(邮件/应用内共用,防 5 分钟重复推送)',
  `plan_id`     BIGINT        DEFAULT NULL COMMENT '关联计划ID(family_plan.id;NULL=独立提醒)',
  `created_by`  BIGINT        NOT NULL COMMENT '创建人ID',
  `created_at`  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_family` (`family_id`, `done`, `remind_time`),
  KEY `idx_date` (`remind_date`),
  KEY `idx_plan` (`plan_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='提醒事项表';

-- ------------------------------------------------------------
-- 33a. 循环提醒按日完成记录表（V10.95 日程提醒:每日任务/每年提醒「今天完成了吗」）
--      一次性提醒仍用 family_reminder.done;循环提醒按 (提醒, 日期) 记一条,取消完成即删行
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_reminder_check`;
CREATE TABLE `family_reminder_check` (
  `id`          BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键',
  `reminder_id` BIGINT   NOT NULL COMMENT '提醒ID(family_reminder.id)',
  `family_id`   BIGINT   NOT NULL COMMENT '所属家庭ID(冗余隔离)',
  `check_date`  DATE     NOT NULL COMMENT '完成日期',
  `done_by`     BIGINT   DEFAULT NULL COMMENT '完成人ID',
  `created_at`  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_reminder_date` (`reminder_id`, `check_date`),
  KEY `idx_family_date` (`family_id`, `check_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='循环提醒按日完成记录';

-- ------------------------------------------------------------
-- 33b. 家庭小游戏表（V9.69 小游戏模块:导入 .swf,家庭隔离,改名/改描述）
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `game_info`;
CREATE TABLE `game_info` (
  `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`   BIGINT       NOT NULL COMMENT '所属家庭ID',
  `user_id`     BIGINT       NOT NULL COMMENT '导入人ID',
  `name`        VARCHAR(100) NOT NULL COMMENT '游戏名',
  `description` VARCHAR(500) DEFAULT NULL COMMENT '描述',
  `type`        VARCHAR(20)  NOT NULL DEFAULT 'SWF' COMMENT '类型:SWF/GBA/LINK(外部网页)/DESKTOP(桌面游戏安装包,仅下载)',
  `category`    VARCHAR(20)  NOT NULL DEFAULT 'OTHER' COMMENT '分类:ACTION动作/PUZZLE益智/CASUAL休闲/SIMULATION模拟养成/ADVENTURE冒险/RPG角色扮演/STRATEGY策略/ARCADE街机/OTHER其他',
  `series`      VARCHAR(50)  DEFAULT NULL COMMENT '游戏系列(手动填写或按名称自动归类,如「宝可梦」)',
  `file_url`    VARCHAR(500) DEFAULT NULL COMMENT '文件URL(/files/games/...,LINK 类型为空)',
  `link_url`    VARCHAR(500) DEFAULT NULL COMMENT '外部网页游戏地址(仅 LINK 类型,http/https)',
  `status`      VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' COMMENT '状态:ACTIVE启用/DISABLED禁用',
  `visibility`  VARCHAR(20)  NOT NULL DEFAULT 'FAMILY' COMMENT '可见范围:PRIVATE仅导入人+家长/CIRCLE亲友圈/FAMILY家庭/PUBLIC公开',
  `deleted`     TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_family_created` (`family_id`, `deleted`, `created_at`),
  KEY `idx_family_visibility` (`family_id`, `visibility`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭小游戏表';

-- ------------------------------------------------------------
-- 34. 家庭计划表（V3.4 中长期目标:全家计划含子任务清单）
--     V19.26 目标日支持农历录入:target_date 存换算后的公历日,另记 calendar/lunar_month/lunar_day/is_leap
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_plan`;
CREATE TABLE `family_plan` (
  `id`           BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`    BIGINT        NOT NULL COMMENT '所属家庭ID',
  `title`        VARCHAR(100)  NOT NULL COMMENT '计划标题',
  `description`  VARCHAR(500)  DEFAULT NULL COMMENT '计划描述',
  `target_date`  DATE          DEFAULT NULL COMMENT '目标完成日期(公历)',
  `calendar`     VARCHAR(20)   NOT NULL DEFAULT 'solar' COMMENT '历法: solar阳历/lunar农历(target_date 非空时有意义)',
  `lunar_month`  TINYINT       DEFAULT NULL COMMENT '农历月(1-12,农历目标日时必填)',
  `lunar_day`    TINYINT       DEFAULT NULL COMMENT '农历日(1-30,农历目标日时必填)',
  `is_leap`      TINYINT       NOT NULL DEFAULT 0 COMMENT '农历是否闰月: 0否/1是',
  `status`       VARCHAR(20)   NOT NULL DEFAULT 'ACTIVE' COMMENT '状态: ACTIVE进行中/DONE已完成/CANCELLED已取消',
  `created_by`   BIGINT        NOT NULL COMMENT '创建人ID',
  `created_at`   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_family` (`family_id`, `status`, `created_at` DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭计划表';

-- ------------------------------------------------------------
-- 35. 计划子任务表（V3.4,挂靠 family_plan,可指派成员）
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_plan_task`;
CREATE TABLE `family_plan_task` (
  `id`          BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `plan_id`     BIGINT        NOT NULL COMMENT '所属计划ID',
  `title`       VARCHAR(100)  NOT NULL COMMENT '子任务标题',
  `assignee_id` BIGINT        DEFAULT NULL COMMENT '指派成员ID（可空）',
  `due_date`    DATE          DEFAULT NULL COMMENT '截止日期（可空）',
  `done`        TINYINT       NOT NULL DEFAULT 0 COMMENT '0未完成 1已完成',
  `created_at`  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_plan` (`plan_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='计划子任务表';

-- ------------------------------------------------------------
-- 35.1 family_schedule_record 日程「记一笔」记录表（V19.25）
--      个人私有:只按 user_id 归属与查询,family_id 仅用于备份模块按家庭归档与还原。
--      item_key/item_name 为记录时对预设事件的快照;client_key 为前端幂等键(可空,唯一约束允许多 NULL)。
--      撤回/删除为物理删除,无 updated_at/deleted 列。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_schedule_record`;
CREATE TABLE `family_schedule_record` (
  `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`     BIGINT       NOT NULL COMMENT '归属用户ID(个人私有,只按此列过滤)',
  `family_id`   BIGINT       NOT NULL COMMENT '所属家庭ID(备份归档用)',
  `item_key`    VARCHAR(64)  NOT NULL COMMENT '预设事件稳定key(记录时快照)',
  `item_name`   VARCHAR(50)  NOT NULL COMMENT '预设事件名称(记录时快照)',
  `recorded_at` DATETIME     NOT NULL COMMENT '记录时间(服务端时间)',
  `client_key`  VARCHAR(64)  DEFAULT NULL COMMENT '客户端幂等键(可选;唯一约束允许多个NULL)',
  `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_sched_rec_client` (`user_id`, `client_key`),
  KEY `idx_sched_rec_user_time` (`user_id`, `recorded_at`),
  KEY `idx_sched_rec_user_item_time` (`user_id`, `item_key`, `recorded_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='日程记一笔记录表(个人私有)';

-- ------------------------------------------------------------
-- 36. 愿望单表（V3.4 家庭共享愿望:提出/标记达成/放弃,全员可见）
--     V10.92 起带来源三列:放映厅/纪念日/小游戏/家庭计划一键许愿,来源标题存快照
--     source_id 为字符串(媒体引擎条目ID是 GUID,不能存 BIGINT)
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `content_wish`;
CREATE TABLE `content_wish` (
  `id`           BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`    BIGINT        NOT NULL COMMENT '所属家庭ID',
  `title`        VARCHAR(100)  NOT NULL COMMENT '愿望标题',
  `reason`       VARCHAR(500)  DEFAULT NULL COMMENT '愿望理由/备注',
  `category`     VARCHAR(50)   DEFAULT NULL COMMENT '分类标签（逗号分隔）',
  `source_type`  VARCHAR(20)   DEFAULT NULL COMMENT '来源: CINEMA放映厅/ANNIVERSARY纪念日/GAME小游戏/PLAN家庭计划(NUL=直接添加)',
  `source_id`    VARCHAR(64)   DEFAULT NULL COMMENT '来源记录ID(字符串,兼容媒体引擎条目ID;可空)',
  `source_title` VARCHAR(100)  DEFAULT NULL COMMENT '来源标题快照(来源被删也能显示)',
  `status`       VARCHAR(20)   NOT NULL DEFAULT 'PENDING' COMMENT '状态: PENDING待实现/ACHIEVED已实现/ABANDONED放弃',
  `requester_id` BIGINT        NOT NULL COMMENT '提出人ID',
  `visibility`   VARCHAR(20)   NOT NULL DEFAULT 'FAMILY' COMMENT '可见范围：PRIVATE仅自己/CIRCLE亲友圈/FAMILY家庭可见/PUBLIC公开（默认家庭可见）',
  `achieved_at`  DATETIME      DEFAULT NULL COMMENT '达成时间（标记实现时记录）',
  `created_at`   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '提出时间',
  PRIMARY KEY (`id`),
  KEY `idx_family` (`family_id`, `status`, `created_at` DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='愿望单表';

-- ------------------------------------------------------------
-- 37. 记账明细表（V3.5 家庭共享账本:支出/收入/转账,月度统计）
--     V10.78 起支持多账户：account_id 记收支账户,from/to_account_id 记转账方向,
--     账户实体见文件末尾「68. 家庭记账账户」;旧记录三列为 NULL = 未归属账户
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_book_record`;
CREATE TABLE `family_book_record` (
  `id`          BIGINT          NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`   BIGINT          NOT NULL COMMENT '所属家庭ID',
  `type`        VARCHAR(20)     NOT NULL DEFAULT 'EXPENSE' COMMENT '类型: EXPENSE支出/INCOME收入/TRANSFER转账',
  `amount`      DECIMAL(10, 2)  NOT NULL COMMENT '金额',
  `category`    VARCHAR(30)     NOT NULL DEFAULT '其他' COMMENT '分类（餐饮/交通/工资等）',
  `remark`      VARCHAR(200)    DEFAULT NULL COMMENT '备注',
  `record_date` DATE            NOT NULL COMMENT '记账日期',
  `created_by`  BIGINT          NOT NULL COMMENT '记录人ID',
  `account_id`  BIGINT          DEFAULT NULL COMMENT '账户ID(EXPENSE=付款账户/INCOME=收款账户;V10.78)',
  `from_account_id` BIGINT      DEFAULT NULL COMMENT '转出账户(TRANSFER;可空=转到账户外,如买入理财/取现;V10.78)',
  `to_account_id`   BIGINT      DEFAULT NULL COMMENT '转入账户(TRANSFER;可空=账户外转入,如赎回/存现;V10.78)',
  `created_at`  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_family_date` (`family_id`, `record_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='记账明细表';

-- ============================================================
-- 初始化完成。
-- 应用连接请使用账号 ihomy（密码为你执行前替换的强密码，存于 external.yml），不要用 root。
-- 验证账号权限：
--   mysql -uihomy -p ihomy -e "show tables;"
-- 验证初始数据：
--   mysql -uihomy -p ihomy -e "SELECT role_code, role_name FROM sys_role;"
--   mysql -uihomy -p ihomy -e "SELECT auth_code, module FROM sys_auth;"
--   mysql -uihomy -p ihomy -e "SELECT u.username, r.role_code FROM sys_user u JOIN sys_user_role ur ON u.id=ur.user_id JOIN sys_role r ON ur.role_id=r.id;"
-- ============================================================

-- ------------------------------------------------------------
-- 38. 聊天室(V3.3):聊天消息记录(家庭房间)
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_chat_message`;
CREATE TABLE `family_chat_message` (
  `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`   BIGINT       NOT NULL COMMENT '所属家庭ID(房间)',
  `sender_id`   BIGINT       NOT NULL COMMENT '发送人ID',
  `content`     VARCHAR(2000) NOT NULL COMMENT '消息内容(文本正文/卡片标题等快照摘要)',
  `msg_type`    VARCHAR(20)  NOT NULL DEFAULT 'TEXT' COMMENT '消息类型: TEXT/IMAGE/LINK/CARD/GAME_INVITE/CALL',
  `payload`     TEXT         NULL COMMENT '结构化负载(JSON,≤4KB,按 msg_type 定义;TEXT 为 NULL)',
  `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '发送时间',
  PRIMARY KEY (`id`),
  KEY `idx_family` (`family_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='聊天消息表';

-- ------------------------------------------------------------
-- 39. 聊天已读位置(V3.3): 每用户每家庭最后已读消息ID,未读数由此计算
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_chat_read`;
CREATE TABLE `family_chat_read` (
  `id`             BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`        BIGINT   NOT NULL COMMENT '用户ID',
  `family_id`      BIGINT   NOT NULL COMMENT '家庭ID',
  `last_read_msg_id` BIGINT NOT NULL DEFAULT 0 COMMENT '最后已读消息ID',
  `updated_at`     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_family` (`user_id`, `family_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='聊天已读游标表';
-- ------------------------------------------------------------
-- 40. 字典表(V3.9): 全局枚举字典(字典组+值+含义)
--     各业务表的状态/类型字段从 tinyint(0/1/2/3) 迁移为 VARCHAR 存储
--     大写英文单词(如 FAMILY/PUBLIC/DONE),展示时经字典翻译
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `sys_dict_item`;
CREATE TABLE `sys_dict_item` (
  `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '字典ID',
  `dict_group`  VARCHAR(50)  NOT NULL COMMENT '字典组(业务表+字段,如 visibility/task_status)',
  `dict_value`  VARCHAR(30)  NOT NULL COMMENT '字典值(大写英文单词)',
  `meaning`     VARCHAR(100) NOT NULL COMMENT '含义(中文说明)',
  `status`      VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' COMMENT '状态: ACTIVE启用/INACTIVE停用',
  `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `created_by`  BIGINT       DEFAULT NULL COMMENT '创建人',
  `status_time` DATETIME     DEFAULT NULL COMMENT '状态时间',
  `updated_by`  BIGINT       DEFAULT NULL COMMENT '修改人',
  `flow_id`     VARCHAR(50)  DEFAULT NULL COMMENT '流程ID',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_group_value` (`dict_group`, `dict_value`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='数据字典项';

INSERT INTO `sys_dict_item` (`dict_group`, `dict_value`, `meaning`) VALUES
('visibility', 'PRIVATE',   '仅自己'),
('visibility', 'MEMBERS',   '指定成员'),
('visibility', 'GROUPS',    '指定群组'),
('visibility', 'FAMILY',    '家庭可见'),
('visibility', 'CIRCLE',    '亲友圈可见'),
('visibility', 'PUBLIC',    '公开'),
('user_status', 'ACTIVE',   '正常'),
('user_status', 'DISABLED', '禁用'),
('user_presence', 'ONLINE',  '在线'),
('user_presence', 'BUSY',    '忙碌'),
('user_presence', 'AWAY',    '离开'),
('user_presence', 'OFFLINE', '离线'),
('blog_status', 'DRAFT',    '草稿'),
('blog_status', 'PUBLISHED','已发布'),
('blog_status', 'HIDDEN',   '隐藏'),
('wish_status', 'PENDING',  '待实现'),
('wish_status', 'ACHIEVED', '已实现'),
('wish_status', 'ABANDONED','已放弃'),
('wish_source', 'CINEMA',      '放映厅'),
('wish_source', 'ANNIVERSARY', '纪念日'),
('wish_source', 'GAME',        '小游戏'),
('wish_source', 'PLAN',        '家庭计划'),
('video_wish_status', 'PENDING', '待入库'),
('video_wish_status', 'IMPORTED','已入库'),
('plan_status', 'ACTIVE',   '进行中'),
('plan_status', 'DONE',     '已完成'),
('plan_status', 'CANCELLED','已取消'),
('task_status', 'OPEN',     '待领取'),
('task_status', 'IN_PROGRESS','进行中'),
('task_status', 'REVIEW',   '待确认'),
('task_status', 'DONE',     '已完成'),
('task_status', 'CANCELLED','已取消'),
('reward_type', 'NONE',     '无奖励'),
('reward_type', 'POINTS',   '积分'),
('reward_type', 'ITEM',     '物品'),
('apply_status', 'PENDING', '待处理'),
('apply_status', 'APPROVED','已通过'),
('apply_status', 'REJECTED','已拒绝'),
('order_status', 'PENDING', '待核销'),
('order_status', 'REDEEMED','已核销'),
('reminder_repeat', 'ONCE',   '一次性'),
('reminder_repeat', 'DAILY',  '每日'),
('reminder_repeat', 'WEEKLY', '每周'),
('reminder_repeat', 'MONTHLY','每月'),
('reminder_repeat', 'YEARLY', '每年'),
('ann_recurring', 'ONCE',   '一次性'),
('ann_recurring', 'YEARLY', '每年'),
('ann_recurring', 'MONTHLY','每月'),
('book_type', 'EXPENSE',  '支出'),
('book_type', 'INCOME',   '收入'),
('book_type', 'TRANSFER', '转账'),
('log_result',  'SUCCESS', '成功'),
('log_result',  'FAILED',  '失败'),
('invite_status','UNUSED', '未使用'),
('invite_status','USED',   '已使用'),
('role_status', 'ENABLED',  '启用'),
('role_status', 'DISABLED', '停用'),
-- 厨房菜谱字典(V7.0)
('recipe_cuisine', 'CHUAN',  '川菜'),
('recipe_cuisine', 'YUE',    '粤菜'),
('recipe_cuisine', 'LU',     '鲁菜'),
('recipe_cuisine', 'SU',     '苏菜'),
('recipe_cuisine', 'ZHE',    '浙菜'),
('recipe_cuisine', 'MIN',    '闽菜'),
('recipe_cuisine', 'XIANG',  '湘菜'),
('recipe_cuisine', 'HUI',    '徽菜'),
('recipe_cuisine', 'OTHER',  '其他'),
('recipe_category', 'HOT',      '热菜'),
('recipe_category', 'HARD',     '硬菜'),
('recipe_category', 'COLD',     '凉菜'),
('recipe_category', 'STAPLE',   '主食'),
('recipe_category', 'PORRIDGE', '粥饮'),
('recipe_category', 'DESSERT',  '甜点'),
('recipe_flavor', 'SAVORY',     '咸鲜'),
('recipe_flavor', 'SPICY',      '麻辣'),
('recipe_flavor', 'SWEET_SOUR', '酸甜'),
('recipe_flavor', 'LIGHT',      '清淡'),
('recipe_flavor', 'OTHER',      '其他'),
('item_type', 'KITCHENWARE', '厨具'),
('item_type', 'INGREDIENT',  '食材'),
('item_type', 'DAILY',       '日化'),
('item_type', 'CLOTHES',     '衣服'),
('item_type', 'TOOL',        '工具'),
('item_type', 'OTHER',       '其他'),
('item_mark_source', 'NONE', '未标点'),
('item_mark_source', 'MANUAL', '手动标点'),
('item_operation_status', 'PENDING', '提交中'),
('item_operation_status', 'SAVED', '已保存'),
('item_operation_status', 'UNDONE', '已撤销'),
-- 电子图书字典(V7.1)
('book_format', 'EPUB', 'EPUB'),
('book_format', 'PDF',  'PDF'),
('book_format', 'TXT',  'TXT'),
('book_format', 'MOBI', 'MOBI'),
('borrow_status', 'WANT_READ',  '想读'),
('borrow_status', 'READING',    '在读'),
('borrow_status', 'FINISHED',   '已读完'),
-- 开源组件台账字典(V9.71)
('oss_component_type', 'NPM',     'NPM 依赖'),
('oss_component_type', 'MAVEN',   'Maven 依赖'),
('oss_component_type', 'SERVICE', '独立服务'),
('oss_update_type', 'MAJOR', '大版本更新'),
('oss_update_type', 'MINOR', '次版本更新'),
('oss_update_type', 'PATCH', '补丁更新'),
('oss_update_type', 'NONE',  '无更新'),
('oss_status', 'ACTIVE',   '启用'),
('oss_status', 'IGNORED',  '忽略'),
('oss_integration', 'FULL',     '已完整集成'),
('oss_integration', 'PARTIAL',  '部分集成'),
('oss_integration', 'PLANNED',  '规划中'),
-- 家庭保险箱字典(V9.98)
('vault_category', 'SITE',   '网站'),
('vault_category', 'APP',    '应用'),
('vault_category', 'BANK',   '银行卡'),
('vault_category', 'SOCIAL', '社交'),
('vault_category', 'DEVICE', '设备'),
('vault_category', 'WIFI',   '无线网络'),
('vault_category', 'OTHER',  '其他'),
('vault_kind', 'CREDENTIAL', '账号密码'),
('vault_kind', 'SECRET',     '保密文本'),
-- 家庭贷款记录字典(V9.101)
('loan_channel', 'COMMERCIAL', '商业贷款'),
('loan_channel', 'FUND',       '公积金贷款'),
('loan_channel', 'OTHER',      '其他贷款'),
('loan_method', 'EQUAL_INSTALLMENT', '等额本息'),
('loan_method', 'EQUAL_PRINCIPAL',   '等额本金'),
('loan_event_type', 'RATE_CHANGE', '利率调整'),
('loan_event_type', 'PREPAY',      '提前还款'),
('loan_event_type', 'ACCOUNT_CHANGE', '还款账户变更'),
('loan_prepay_strategy', 'SHORTEN', '缩短年限（月供不变）'),
('loan_prepay_strategy', 'REDUCE',  '减少月供（期限不变）'),
-- 放映厅媒体引擎字典(V9.106)
('media_server_type', 'JELLYFIN', 'Jellyfin'),
('media_server_type', 'EMBY',     'Emby'),
-- 记账账户类型字典(V10.78)
('book_account_type', 'CASH',   '现金'),
('book_account_type', 'BANK',   '银行卡'),
('book_account_type', 'ALIPAY', '支付宝'),
('book_account_type', 'WECHAT', '微信'),
('book_account_type', 'CREDIT', '信用卡'),
('book_account_type', 'OTHER',  '其他'),
-- 理财字典(V10.80)
('finance_type', 'DEPOSIT',       '定期存款'),
('finance_type', 'LARGE_DEPOSIT', '大额存单'),
('finance_type', 'BOND',          '国债'),
('finance_type', 'BANK_WMP',      '银行理财'),
('finance_type', 'FUND',          '基金'),
('finance_type', 'INSURANCE',     '保险理财'),
('finance_type', 'OTHER',         '其他'),
('finance_status', 'HOLDING',  '持有中'),
('finance_status', 'MATURED',  '已到期'),
('finance_status', 'REDEEMED', '已赎回'),
('finance_status', 'CANCELLED','已作废'),
('finance_interest_mode', 'BY_MONTH', '按月折算'),
('finance_interest_mode', 'BY_DAY',   '按日折算'),
('finance_interest_mode', 'COMPOUND', '复利');
-- ------------------------------------------------------------
-- 41. 身份标签表(V3.9): 成员在家庭内的身份标签(如"爸爸""妈妈"),每家庭一套
--     预设 爸爸/妈妈;其余(如"大宝")为自定义。user_id+family_id 唯一。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_user_label`;
CREATE TABLE `family_user_label` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`    BIGINT       NOT NULL COMMENT '用户ID',
  `family_id`  BIGINT       NOT NULL COMMENT '家庭ID',
  `label`      VARCHAR(20)  NOT NULL COMMENT '身份标签(预设: 爸爸/妈妈; 其余自定义)',
  `color`      VARCHAR(20)  DEFAULT NULL COMMENT '标签颜色(#hex, 可空取默认)',
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_family` (`user_id`, `family_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='身份标签表';

-- ------------------------------------------------------------
-- 42. 家谱成员表(V5.0 家庭关系树): 成员通过 father_id/mother_id/spouse_id 自关联,
--     构成多代血缘+婚姻关系;generation 从根(0)向下递增,支持世代视图。
--     user_id 关联家庭成员账号(V10.11):把家谱里的人物与其 ihomy 账号对上,可展示是谁。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_tree`;
CREATE TABLE `family_tree` (
  `id`          BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`   BIGINT        NOT NULL COMMENT '所属家庭ID',
  `name`        VARCHAR(50)   NOT NULL COMMENT '姓名',
  `gender`      TINYINT       NOT NULL DEFAULT 0 COMMENT '性别: 0未知 1男 2女',
  `birth_date`  DATE          DEFAULT NULL COMMENT '出生日期',
  `photo`       VARCHAR(255)  DEFAULT NULL COMMENT '头像照片URL',
  `user_id`     BIGINT        DEFAULT NULL COMMENT '关联的家庭成员账号ID(sys_user.id,空=未关联账号)',
  `father_id`   BIGINT        DEFAULT NULL COMMENT '父亲成员ID(自关联)',
  `mother_id`   BIGINT        DEFAULT NULL COMMENT '母亲成员ID(自关联)',
  `spouse_id`   BIGINT        DEFAULT NULL COMMENT '配偶成员ID(自关联,双向共用)',
  `generation`  INT           NOT NULL DEFAULT 0 COMMENT '世代: 0=第一代(祖先), 每代+1',
  `note`        VARCHAR(255)  DEFAULT NULL COMMENT '备注(生平/职业等)',
  `deleted`     TINYINT       NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  `created_at`  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_family` (`family_id`),
  KEY `idx_family_deleted_id` (`family_id`, `deleted`, `id`),
  KEY `idx_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家谱成员表';

-- ------------------------------------------------------------
-- 43. 物品定位(V5.0 家庭物品定位,1期): 房子表
--     部分家庭不止一套房产,先有房子再有楼层/房间:
--     五级粒度: 家(family_id) > 房子(house) > 房间 > 家具 > 位置(position)
--     2期户型图将按 房子+楼层 为单位绘制,以 room.id 为坐标挂载点
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_house`;
CREATE TABLE `family_house` (
  `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`   BIGINT       NOT NULL COMMENT '所属家庭ID',
  `name`        VARCHAR(50)  NOT NULL COMMENT '房子名(如 自住房/度假屋)',
  `address`     VARCHAR(200) DEFAULT NULL COMMENT '地址(可选)',
  `floor_plans` TEXT         DEFAULT NULL COMMENT '楼层户型图配置(JSON,key=楼层号:{imageUrl,scale},默认scale=100px/m)',
  `plan_version` BIGINT NOT NULL DEFAULT 0 COMMENT '房屋布局版本',
  `sort_order`  INT          NOT NULL DEFAULT 0 COMMENT '排序',
  `created_by`  BIGINT       DEFAULT NULL COMMENT '创建人ID',
  `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_family` (`family_id`),
  KEY `idx_house_image` ((JSON_CONTAINS_PATH(IF(JSON_VALID(floor_plans),floor_plans,'{}'),'one','$.*.imageUrl')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='房子表(物品定位)';

-- ------------------------------------------------------------
-- 44. 物品定位(V5.0,1期): 房间表(挂在房子下,floor 为房子内楼层)
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_room`;
CREATE TABLE `family_room` (
  `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`   BIGINT       NOT NULL COMMENT '所属家庭ID',
  `house_id`    BIGINT       NOT NULL COMMENT '所属房子ID',
  `name`        VARCHAR(50)  NOT NULL COMMENT '房间名(如 客厅/书房/主卧)',
  `floor`       INT          NOT NULL DEFAULT 1 COMMENT '所在楼层(默认1楼,负数地下)',
  `sort_order`  INT          NOT NULL DEFAULT 0 COMMENT '排序',
  `note`        VARCHAR(255) DEFAULT NULL COMMENT '备注',
  `geometry`    TEXT         DEFAULT NULL COMMENT '房间正交多边形几何(JSON顶点数组:[{x,y}...],空=未画户型图)',
  `design` TEXT DEFAULT NULL COMMENT '材质、墙高与已确认门窗（米）',
  `mount_version` BIGINT NOT NULL DEFAULT 0 COMMENT '设备挂点失效代次',
  `created_by`  BIGINT       DEFAULT NULL COMMENT '创建人ID',
  `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_house` (`house_id`),
  KEY `idx_family` (`family_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='房间表(物品定位)';

-- ------------------------------------------------------------
-- 45. 物品定位(V5.0,1期): 家具表(挂在房间下)
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_furniture`;
CREATE TABLE `family_furniture` (
  `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`   BIGINT       NOT NULL COMMENT '所属家庭ID',
  `room_id`     BIGINT       DEFAULT NULL COMMENT '所在房间ID(可空,空=家具库)',
  `name`        VARCHAR(50)  NOT NULL COMMENT '家具名(如 柜子/茶几/冰箱)',
  `type`        VARCHAR(20)  DEFAULT NULL COMMENT '家具类型(衣柜/床/冰箱/书桌/沙发/茶几/柜子/餐桌/书架/其他,可自定义)',
  `x`           DECIMAL(12,2) DEFAULT NULL COMMENT '画布X坐标(px,空=未摆放)',
  `y`           DECIMAL(12,2) DEFAULT NULL COMMENT '画布Y坐标(px,空=未摆放)',
  `w`           DECIMAL(12,2) DEFAULT NULL COMMENT '画布宽(px,空=未摆放)',
  `h`           DECIMAL(12,2) DEFAULT NULL COMMENT '画布高(px,空=未摆放)',
  `rotation` SMALLINT NOT NULL DEFAULT 0 COMMENT '顺时针朝向（0、90、180、270）',
  `note`        VARCHAR(255) DEFAULT NULL COMMENT '备注',
  `created_by`  BIGINT       DEFAULT NULL COMMENT '创建人ID',
  `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_room` (`room_id`),
  KEY `idx_family` (`family_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家具表(物品定位)';

-- ------------------------------------------------------------
-- 46. 物品定位(V5.0,1期): 物品表
--     aliases: 别名/同义词,逗号分隔(3期 AI 拆解名称+别名后按此匹配)
--     position: 位置文本(如 最上层抽屉/台面/挂墙)
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_item`;
CREATE TABLE `family_item` (
  `id`            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`     BIGINT       NOT NULL COMMENT '所属家庭ID',
  `furniture_id`  BIGINT       DEFAULT NULL COMMENT '所在家具ID(可空)',
  `room_id`       BIGINT       DEFAULT NULL COMMENT '所在房间ID(可空,散放物品锚房间)',
  `name`          VARCHAR(100) NOT NULL COMMENT '物品名(如 工具箱)',
  `aliases`       VARCHAR(200) DEFAULT NULL COMMENT '别名,逗号分隔(3期 AI 搜索匹配用)',
  `position`      VARCHAR(50)  DEFAULT NULL COMMENT '位置(最上层抽屉/台面/地面...)',
  `image_url`     VARCHAR(500) DEFAULT NULL COMMENT '物品图片URL',
  `type`          VARCHAR(20)  NOT NULL DEFAULT 'OTHER' COMMENT '类型:KITCHENWARE厨具/INGREDIENT食材/DAILY日化/CLOTHES衣服/TOOL工具/OTHER其他',
  `visibility`    VARCHAR(20)  NOT NULL DEFAULT 'FAMILY' COMMENT '可见范围:PRIVATE仅录入人+家长/CIRCLE亲友圈/FAMILY家庭/PUBLIC公开',
  `quantity`      DECIMAL(10,2) DEFAULT NULL COMMENT '数量(食材用)',
  `unit`          VARCHAR(20)  DEFAULT NULL COMMENT '单位(个/斤/瓶/袋/克)',
  `note`          VARCHAR(500) DEFAULT NULL COMMENT '备注',
  `stored_at`       DATETIME     DEFAULT NULL COMMENT '存入时间(食材,默认录入时)',
  `shelf_life`      INT          DEFAULT NULL COMMENT '保质期数值(食材)',
  `shelf_life_unit` VARCHAR(10)  DEFAULT NULL COMMENT '保质期单位:HOUR小时/DAY天/MONTH月(食材,录入默认天)',
  `rel_x`         DECIMAL(5,4) DEFAULT NULL COMMENT '相对锚点包围盒X(0~1,锚家具或房间)',
  `rel_y`         DECIMAL(5,4) DEFAULT NULL COMMENT '相对锚点包围盒Y(0~1,锚家具或房间)',
  `location_version` BIGINT NOT NULL DEFAULT 0 COMMENT '物品位置版本',
  `mark_source` VARCHAR(12) DEFAULT NULL COMMENT '标点来源，空为旧数据，NONE无标点，MANUAL手动',
  `created_by`    BIGINT       DEFAULT NULL COMMENT '创建人ID',
  `created_at`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_furniture` (`furniture_id`),
  KEY `idx_item_room` (`room_id`,`furniture_id`,`id`),
  KEY `idx_item_image` (`image_url`(191)),
  KEY `idx_family_type` (`family_id`, `type`),
  KEY `idx_family_visibility` (`family_id`, `visibility`),
  KEY `idx_touch_picker` (`family_id`, `id` DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='物品表(物品定位)';

DROP TABLE IF EXISTS `family_item_operation`;
CREATE TABLE `family_item_operation` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id` BIGINT NOT NULL COMMENT '资源归属家庭',
  `actor_family_id` BIGINT NOT NULL COMMENT '操作时所在家庭',
  `user_id` BIGINT NOT NULL COMMENT '操作者',
  `house_id` BIGINT DEFAULT NULL COMMENT '主要房屋',
  `request_id` CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '请求UUID',
  `action` VARCHAR(32) NOT NULL COMMENT '物品或户型动作',
  `payload_hash` CHAR(64) CHARACTER SET ascii NOT NULL COMMENT '规范化参数摘要',
  `status` VARCHAR(12) NOT NULL COMMENT 'PENDING/SAVED/UNDONE',
  `scope_ids` JSON DEFAULT NULL COMMENT '关联房屋与物品ID，用于重验权限',
  `result_id` BIGINT DEFAULT NULL COMMENT '新建或保留的对象ID',
  `plan_version` BIGINT DEFAULT NULL COMMENT '提交后的房屋版本',
  `undo_data` MEDIUMTEXT DEFAULT NULL COMMENT '拆并恢复字段，最多保留十分钟',
  `undo_until` DATETIME(3) DEFAULT NULL COMMENT '可恢复至',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '写入时间',
  `expires_at` DATETIME(3) NOT NULL COMMENT '回执到期时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_item_request` (`request_id`),
  KEY `idx_item_actor` (`house_id`,`actor_family_id`,`user_id`,`plan_version`,`id` DESC),
  KEY `idx_item_expires` (`expires_at`),
  KEY `idx_item_undo` (`undo_until`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='物品与户型写入回执（临时，不参与恢复）';

-- ------------------------------------------------------------
-- 47. 天气 API 凭证(V9.53 起多天气源 provider):多环境凭证账本,同时仅一条 status=1 启用
--     provider=QWEATHER/OPENWEATHER/AMAP(和风/OpenWeather/高德);和风用下方专属字段,
--     其他天气源凭证走 config_json(整体 ENC 加密 JSON,如 {"apiKey":"..."})
--     运行时优先读 status=1 的记录;yml 仍可作 fallback(仅和风)
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `sys_weather_credential`;
CREATE TABLE `sys_weather_credential` (
  `id`           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `env`          VARCHAR(20)  NOT NULL COMMENT '环境标识(test/prod)',
  `name`         VARCHAR(50)  NOT NULL COMMENT '凭证名称(如 Windows测试/Linux生产)',
  `provider`     VARCHAR(20)  NOT NULL DEFAULT 'QWEATHER' COMMENT '天气源:QWEATHER/OPENWEATHER/AMAP',
  `api_host`     VARCHAR(100) NOT NULL COMMENT '和风天气 API Host(如 xxx.qweatherapi.com)',
  `project_id`   VARCHAR(50)  NOT NULL COMMENT '项目ID(JWT sub,仅和风)',
  `key_id`       VARCHAR(50)  NOT NULL COMMENT '凭证ID(JWT kid,仅和风)',
  `public_key`   TEXT         DEFAULT NULL COMMENT 'Ed25519 公钥 PEM(对照用,验证签名)',
  `private_key`  TEXT         DEFAULT NULL COMMENT 'Ed25519 私钥 PEM(JWT 签名用,留空=禁用,部署后手动 UPDATE 填入)',
  `config_json`  TEXT         DEFAULT NULL COMMENT '非和风天气源凭证(ENC 加密 JSON,如 {"apiKey":"..."})',
  `status`       TINYINT      NOT NULL DEFAULT 0 COMMENT '0禁用 1启用(同时仅一条启用)',
  `remark`       VARCHAR(200) DEFAULT NULL COMMENT '备注',
  `created_at`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='天气 API 凭证表(多环境+多天气源账本)';

-- 种子:占位示例,部署后请替换为你自己在天气服务商控制台创建的凭证
-- ⚠️ 真实凭证(含私钥/API Key)不入 git:部署后手动 UPDATE 填入(或走 external.yml + ENC(...) 加密)
INSERT INTO `sys_weather_credential` (`env`, `name`, `provider`, `api_host`, `project_id`, `key_id`, `public_key`, `private_key`, `status`, `remark`) VALUES
('test', 'Windows 测试环境', 'QWEATHER', 'your-test-api-host.qweatherapi.com', 'YOUR_TEST_PROJECT_ID', 'YOUR_TEST_KEY_ID',
 NULL, NULL, 0, '占位示例,部署后替换为真实凭证'),
('prod', 'Linux 生产环境', 'QWEATHER', 'your-prod-api-host.qweatherapi.com', 'YOUR_PROD_PROJECT_ID', 'YOUR_PROD_KEY_ID',
 NULL, NULL, 0, '占位示例,部署后替换为真实凭证并 UPDATE status=1');

-- ------------------------------------------------------------
-- 48. 天气 API 调用日志(report_weather):每次 callApi 记录一条
--     天气数据本身公开,记录无泄露风险;不记录 JWT/凭证/quota 响应(可能含账号信息)
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `report_weather`;
CREATE TABLE `report_weather` (
  `id`           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `api_type`     VARCHAR(20)  NOT NULL COMMENT '接口类型(now/forecast/warning/indices/air/minutely/location/quota)',
  `location_id`  VARCHAR(20)  DEFAULT NULL COMMENT '城市ID(和风 location 参数)',
  `status`       VARCHAR(10)  NOT NULL COMMENT 'SUCCESS/FAIL',
  `cost_ms`      INT          DEFAULT NULL COMMENT '耗时(毫秒)',
  `response`     TEXT         DEFAULT NULL COMMENT '响应 JSON(天气数据公开可存;quota 不存)',
  `error_msg`    VARCHAR(500) DEFAULT NULL COMMENT '失败原因',
  `created_at`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '调用时间',
  PRIMARY KEY (`id`),
  KEY `idx_type_time` (`api_type`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='天气 API 调用日志';

-- ------------------------------------------------------------
-- 48b. report_ai 家庭 AI 调用日志(V9.72):每次 AI 调用记录一条
--      feature_code: ITEM_FIND/ITEM_PUT/CHAT/IMAGE/WEATHER_IMAGE/ASR
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `report_ai`;
CREATE TABLE `report_ai` (
  `id`            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`     BIGINT       NOT NULL COMMENT '家庭ID',
  `feature_code`  VARCHAR(30)  NOT NULL COMMENT '功能:ITEM_FIND/ITEM_PUT/CHAT/IMAGE/WEATHER_IMAGE/ASR',
  `model`         VARCHAR(100) DEFAULT NULL COMMENT '模型标识(真实模型名)',
  `provider`      VARCHAR(20)  DEFAULT NULL COMMENT '服务商:OPENAI/BAIDU',
  `status`        VARCHAR(10)  NOT NULL COMMENT 'SUCCESS/FAIL',
  `cost_ms`       INT          DEFAULT NULL COMMENT '耗时(毫秒)',
  `error_msg`     VARCHAR(500) DEFAULT NULL COMMENT '失败原因',
  `created_at`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '调用时间',
  PRIMARY KEY (`id`),
  KEY `idx_family_time` (`family_id`, `created_at`),
  KEY `idx_family_feature` (`family_id`, `feature_code`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭 AI 调用日志';

-- ------------------------------------------------------------
-- 48c. report_alert 同类异常聚合预警(V10.15):同类问题在窗口内达到阈值时落一条
--      fingerprint = 级别 + logger + 异常类型 + 首个应用栈帧(无异常时用归一化消息) 的哈希
--      status: OPEN待处理/ACKED已处理;sample_trace_id 供运维页跳「详细日志」按 tid 追查
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `report_alert`;
CREATE TABLE `report_alert` (
  `id`               BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `fingerprint`      VARCHAR(64)   NOT NULL COMMENT '同类问题指纹(归一化后哈希)',
  `level`            VARCHAR(10)   NOT NULL COMMENT '日志级别:ERROR/WARN',
  `logger`           VARCHAR(128)  DEFAULT NULL COMMENT '来源 logger',
  `title`            VARCHAR(255)  NOT NULL COMMENT '问题摘要(异常类型或归一化消息)',
  `sample_message`   VARCHAR(1000) DEFAULT NULL COMMENT '首次出现时的原始日志消息',
  `sample_trace_id`  VARCHAR(64)   DEFAULT NULL COMMENT '首次出现时的追踪号 tid(定时任务等可能为空)',
  `occurrence_count` INT           NOT NULL DEFAULT 0 COMMENT '窗口内出现次数',
  `window_seconds`   INT           NOT NULL DEFAULT 0 COMMENT '统计窗口(秒)',
  `threshold`        INT           NOT NULL DEFAULT 0 COMMENT '触发阈值',
  `first_seen`       DATETIME      NOT NULL COMMENT '窗口内首次出现时间',
  `last_seen`        DATETIME      NOT NULL COMMENT '窗口内末次出现时间',
  `status`           VARCHAR(20)   NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN待处理/ACKED已处理',
  `notified`         TINYINT       NOT NULL DEFAULT 0 COMMENT '0待推送 1已汇总推送 2跳过(通知关闭/超出合并窗口)',
  `acked_by`         BIGINT        DEFAULT NULL COMMENT '处理人ID',
  `acked_at`         DATETIME      DEFAULT NULL COMMENT '处理时间',
  `created_at`       DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_status_last` (`status`, `last_seen`),
  KEY `idx_last_seen` (`last_seen`),
  KEY `idx_fingerprint_last` (`fingerprint`, `last_seen`),
  KEY `idx_created` (`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='系统报表表(同类异常聚合预警)';

-- ------------------------------------------------------------
-- 48d. report_product_stat 产品访问与下载日统计(V10.75):每个产品每天一行
--      views=落地页打点次数,downloads=安装包下载计数接口命中次数
--      与访问日志解耦:nginx /files 静态直出,下载请求不进后端日志,日志口径统计不到
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `report_product_stat`;
CREATE TABLE `report_product_stat` (
  `id`           BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `stat_date`    DATE        NOT NULL COMMENT '统计日期',
  `product_code` VARCHAR(32) NOT NULL COMMENT '产品键:kada/bit_pouch',
  `views`        BIGINT      NOT NULL DEFAULT 0 COMMENT '落地页访问次数',
  `downloads`    BIGINT      NOT NULL DEFAULT 0 COMMENT '安装包下载次数',
  `created_at`   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_date_product` (`stat_date`, `product_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='产品访问与下载日统计';

-- ------------------------------------------------------------
-- 49. 系统参数表(V5.6续):name/value 键值对,存 AES 加密盐值等
--     盐值首次启动自动生成(16 字节 Base64),用于解密外挂文件中的 ENC(...) 密文
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `sys_parameter`;
CREATE TABLE `sys_parameter` (
  `name`        VARCHAR(50)  NOT NULL COMMENT '参数名(如 aes-salt)',
  `value`       VARCHAR(500) NOT NULL COMMENT '参数值',
  `description` VARCHAR(200) DEFAULT NULL COMMENT '说明',
  `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='系统参数表(键值对)';

-- ------------------------------------------------------------
-- 音乐曲库表(原 family_music 重构,前缀改 content_)
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `content_music`;
CREATE TABLE `content_music` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`  BIGINT       NOT NULL COMMENT '所属家庭ID',
  `url`        VARCHAR(500) NOT NULL COMMENT '音频URL(/files/...或外链)',
  `title`      VARCHAR(200) DEFAULT NULL COMMENT '歌曲名(元数据优先,回退文件名)',
  `artist`     VARCHAR(200) DEFAULT NULL COMMENT '艺术家/作家(元数据)',
  `album`      VARCHAR(200) DEFAULT NULL COMMENT '唱片集/专辑名(元数据)',
  `duration`   INT          DEFAULT NULL COMMENT '时长(秒)',
  `bitrate`    INT          DEFAULT NULL COMMENT '比特率(kbps)',
  `cover_url`  VARCHAR(500) DEFAULT NULL COMMENT '内嵌封面URL(提取后存为独立文件)',
  `source_path` VARCHAR(500) DEFAULT NULL COMMENT '设备映射去重键(dev:设备ID:路径),本地上传/外链为空',
  `source_device_id` BIGINT   DEFAULT NULL COMMENT '映射来源设备ID',
  `source_fs_id`     BIGINT   DEFAULT NULL COMMENT '设备文件ID(百度)',
  `source_dir` VARCHAR(500)   DEFAULT NULL COMMENT '映射根目录(相对设备)',
  `sync_status` VARCHAR(20)   DEFAULT NULL COMMENT '映射状态:VALID/OFFLINE/MISSING',
  `added_by`   BIGINT       DEFAULT NULL COMMENT '添加者ID',
  `deleted`    TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_family_album` (`family_id`, `album`, `deleted`),
  KEY `idx_family_created` (`family_id`, `deleted`, `created_at`),
  KEY `idx_family_source` (`family_id`, `deleted`, `source_device_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='音乐曲库表';

-- ------------------------------------------------------------
-- 音乐歌单表(背景音乐播放单元,家庭维度独立)
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `content_music_playlist`;
CREATE TABLE `content_music_playlist` (
  `id`             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`      BIGINT       NOT NULL COMMENT '所属家庭ID',
  `name`           VARCHAR(100) NOT NULL COMMENT '歌单名称',
  `cover_url`      VARCHAR(500) DEFAULT NULL COMMENT '歌单封面(默认取首曲目封面)',
  `track_count`    INT          NOT NULL DEFAULT 0 COMMENT '歌曲总数(冗余字段)',
  `is_background`  TINYINT      NOT NULL DEFAULT 0 COMMENT '1=当前家庭背景音乐歌单(每家庭最多1条)',
  `created_by`     BIGINT       DEFAULT NULL COMMENT '创建者ID',
  `deleted`        TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  `created_at`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_family_bg` (`family_id`, `is_background`, `deleted`),
  KEY `idx_family_created` (`family_id`, `deleted`, `created_at` DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='音乐歌单表';

-- ------------------------------------------------------------
-- 歌单-曲目关联表(多对多)
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `content_music_playlist_track`;
CREATE TABLE `content_music_playlist_track` (
  `id`          BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键',
  `playlist_id` BIGINT   NOT NULL COMMENT '歌单ID',
  `music_id`    BIGINT   NOT NULL COMMENT '曲目ID',
  `sort_order`  INT      NOT NULL DEFAULT 0 COMMENT '排序(小在前)',
  `added_at`    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_playlist_music` (`playlist_id`, `music_id`),
  KEY `idx_playlist` (`playlist_id`, `sort_order`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='歌单曲目关联表';

-- ------------------------------------------------------------
-- 49.1 family_recipe 厨房菜谱表(V7.0)
--     单表 + JSON 字段存素材/设备/步骤,不拆子表(无需反向查询)
--     ingredients:[{name,quantity,unit,ingredient_id?}]
--     equipment:[{name,item_id?}]
--     steps:[{order,content,image_url?,video_url?}]
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_touch_tag`;
CREATE TABLE `family_touch_tag` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `family_id` BIGINT NOT NULL,
  `created_by` BIGINT NOT NULL,
  `code` CHAR(22) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '标签随机码，与芯片 UID 无关',
  `title` VARCHAR(64) NOT NULL,
  `note` VARCHAR(480) NOT NULL DEFAULT '' COMMENT '卡片留言，纯文本',
  `theme` TINYINT NOT NULL DEFAULT 0,
  `glyph` VARCHAR(16) NOT NULL DEFAULT '',
  `cover_index` TINYINT NOT NULL DEFAULT -1 COMMENT '引用目标封面，-1 使用主题',
  `payload` JSON NOT NULL COMMENT '有序目标引用，不存任意跳转地址',
  `enabled` TINYINT NOT NULL DEFAULT 1,
  `revision` BIGINT NOT NULL DEFAULT 1,
  `opens` BIGINT NOT NULL DEFAULT 0,
  `recent` JSON NOT NULL COMMENT '最近八次有效打开时间，不记人员或设备',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `deleted` TINYINT NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_touch_code` (`code`),
  KEY `idx_touch_mine` (`family_id`,`created_by`,`deleted`,`id` DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='一碰即达家庭标签';

DROP TABLE IF EXISTS `family_kitchen_meal`;
-- 智慧厨房：每个家庭每餐一条，版本用于多设备条件更新，配方在首次保存时冻结。
CREATE TABLE `family_kitchen_meal` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id` BIGINT NOT NULL COMMENT '所属家庭',
  `meal_day` DATE NOT NULL COMMENT '家庭所选用餐日期',
  `slot` VARCHAR(12) NOT NULL COMMENT 'BREAKFAST/LUNCH/DINNER/SNACK',
  `revision` BIGINT NOT NULL DEFAULT 1 COMMENT '乐观锁版本',
  `status` VARCHAR(12) NOT NULL COMMENT 'PLAN/COOKING/PAUSED/DONE',
  `payload` JSON NOT NULL COMMENT '菜谱快照、备料、分工、计时及库存流水',
  `updated_by` BIGINT NOT NULL COMMENT '最后操作人',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_family_meal` (`family_id`,`meal_day`,`slot`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='厨房整餐计划与烹饪记录';

DROP TABLE IF EXISTS `family_recipe`;
CREATE TABLE `family_recipe` (
  `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`   BIGINT       NOT NULL COMMENT '家庭ID',
  `name`        VARCHAR(100) NOT NULL COMMENT '菜名',
  `cover_image` VARCHAR(500) DEFAULT NULL COMMENT '封面图URL',
  `cuisine`     VARCHAR(20)  NOT NULL DEFAULT 'OTHER' COMMENT '菜系:CHUAN/YUE/LU/SU/ZHE/MIN/XIANG/HUI/OTHER',
  `category`    VARCHAR(20)  NOT NULL DEFAULT 'HOT' COMMENT '类别:HOT热菜/HARD硬菜/COLD凉菜/STAPLE主食/PORRIDGE粥饮/DESSERT甜点',
  `flavor`      VARCHAR(20)  DEFAULT NULL COMMENT '风味:SAVORY咸鲜/SPICY麻辣/SWEET_SOUR酸甜/LIGHT清淡/OTHER',
  `description` VARCHAR(500) DEFAULT NULL COMMENT '简介',
  `ingredients` JSON         DEFAULT NULL COMMENT '素材列表[{name,quantity,unit,ingredient_id}]',
  `equipment`   JSON         DEFAULT NULL COMMENT '设备列表[{name,item_id}]',
  `steps`       JSON         DEFAULT NULL COMMENT '步骤列表[{order,content,image_url,video_url}]',
  `author_id`   BIGINT       NOT NULL COMMENT '作者ID',
  `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted`     TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`),
  KEY `idx_family_category` (`family_id`, `category`, `deleted`),
  KEY `idx_touch_picker` (`family_id`, `deleted`, `id` DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭菜谱表';

-- ------------------------------------------------------------
-- 50. sys_weather_location 和风天气地区表(V6.2)
--     数据来源:https://github.com/qwd/LocationList (China-City-List)
--     3577 个城市,通过脚本导入(见 scripts/gen_location_sql.py)
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `sys_weather_location`;
CREATE TABLE `sys_weather_location` (
  `id`          VARCHAR(12)   NOT NULL COMMENT '和风城市ID',
  `name`        VARCHAR(50)   NOT NULL COMMENT '城市名(中文)',
  `adm1`        VARCHAR(50)   DEFAULT NULL COMMENT '省份(一级行政区)',
  `adm2`        VARCHAR(50)   DEFAULT NULL COMMENT '地级市(二级行政区)',
  `lat`         DECIMAL(10,4) NOT NULL COMMENT '纬度',
  `lng`         DECIMAL(10,4) NOT NULL COMMENT '经度',
  PRIMARY KEY (`id`),
  KEY `idx_name` (`name`),
  KEY `idx_adm1` (`adm1`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='和风天气地区表';

-- ------------------------------------------------------------
-- 51. content_book 电子图书表(V7.1 家庭书架)
--     支持格式:EPUB/PDF/TXT/MOBI;文件存 books/{yyyyMM}/
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `content_book`;
CREATE TABLE `content_book` (
  `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `title`       VARCHAR(200) NOT NULL COMMENT '书名',
  `author`      VARCHAR(100) DEFAULT NULL COMMENT '作者',
  `description` TEXT         DEFAULT NULL COMMENT '简介',
  `cover_url`   VARCHAR(500) DEFAULT NULL COMMENT '封面图URL',
  `file_url`    VARCHAR(500) NOT NULL COMMENT '电子书文件URL',
  `file_format` VARCHAR(10)  NOT NULL COMMENT '格式:EPUB/PDF/TXT/MOBI',
  `file_size`   BIGINT       DEFAULT NULL COMMENT '文件大小(字节)',
  `category`    VARCHAR(50)  DEFAULT NULL COMMENT '分类(家庭级)',
  `tags`        VARCHAR(255) DEFAULT NULL COMMENT '标签(逗号分隔)',
  `status`      VARCHAR(20)  NOT NULL DEFAULT 'PUBLISHED' COMMENT 'DRAFT草稿 PUBLISHED已发布',
  `visibility`  VARCHAR(20)  NOT NULL DEFAULT 'FAMILY' COMMENT 'PRIVATE仅自己/CIRCLE亲友圈/FAMILY家庭可见/PUBLIC公开',
  `uploader_id` BIGINT       NOT NULL COMMENT '上传者ID',
  `family_id`   BIGINT       DEFAULT NULL COMMENT '所属家庭ID',
  `view_count`  INT          NOT NULL DEFAULT 0 COMMENT '浏览数',
  `like_count`  INT          NOT NULL DEFAULT 0 COMMENT '点赞数',
  `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted`     TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  `deleted_at`  DATETIME     DEFAULT NULL COMMENT '逻辑删除时间(回收站,7天后物理清理)',
  PRIMARY KEY (`id`),
  KEY `idx_family_created` (`family_id`, `deleted`, `created_at`),
  KEY `idx_touch_picker` (`family_id`, `deleted`, `status`, `id` DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='电子图书表';

-- ------------------------------------------------------------
-- 52. content_book_borrow 阅读状态表(V7.1)
--     跟踪家庭成员的阅读进度:想读/在读/已读完
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `content_book_borrow`;
CREATE TABLE `content_book_borrow` (
  `id`         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `book_id`    BIGINT      NOT NULL COMMENT '图书ID',
  `user_id`    BIGINT      NOT NULL COMMENT '读者ID',
  `family_id`  BIGINT      NOT NULL COMMENT '家庭ID',
  `status`     VARCHAR(20) NOT NULL DEFAULT 'WANT_READ' COMMENT 'WANT_READ想读/READING在读/FINISHED已读完',
  `progress`   INT         DEFAULT 0 COMMENT '阅读进度(0-100)',
  `cfi`        VARCHAR(500) DEFAULT NULL COMMENT '阅读位置(EPUB CFI)',
  `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted`    TINYINT     NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_book_user` (`book_id`, `user_id`, `deleted`),
  KEY `idx_family_status` (`family_id`, `status`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='图书阅读状态表';

-- ------------------------------------------------------------
-- 53. content_book_category 图书分类树表(V7.2)
--     支持层级树结构,家庭级隔离
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `content_book_category`;
CREATE TABLE `content_book_category` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `name`       VARCHAR(50)  NOT NULL COMMENT '分类名',
  `parent_id`  BIGINT       DEFAULT 0 COMMENT '父分类ID(0=根)',
  `family_id`  BIGINT       NOT NULL COMMENT '家庭ID',
  `sort_order` INT          NOT NULL DEFAULT 0 COMMENT '排序',
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `deleted`    TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`),
  KEY `idx_family_parent` (`family_id`, `parent_id`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='图书分类树表';

-- ------------------------------------------------------------
-- 54. content_book_category_rel 图书-分类关联表(V7.2)
--     多对多:一本书可归属多个分类
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `content_book_category_rel`;
CREATE TABLE `content_book_category_rel` (
  `id`          BIGINT  NOT NULL AUTO_INCREMENT COMMENT '主键',
  `book_id`     BIGINT  NOT NULL COMMENT '图书ID',
  `category_id` BIGINT  NOT NULL COMMENT '分类ID',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_book_cat` (`book_id`, `category_id`),
  KEY `idx_category` (`category_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='图书-分类关联表';

-- ------------------------------------------------------------
-- 55. content_book_bookmark 图书书签表(V7.2)
--     用户在阅读时标记的书签位置
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `content_book_bookmark`;
CREATE TABLE `content_book_bookmark` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `book_id`    BIGINT       NOT NULL COMMENT '图书ID',
  `user_id`    BIGINT       NOT NULL COMMENT '用户ID',
  `family_id`  BIGINT       NOT NULL COMMENT '家庭ID',
  `cfi`        VARCHAR(500) NOT NULL COMMENT 'EPUB CFI或页码',
  `label`      VARCHAR(200) DEFAULT NULL COMMENT '书签标签',
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `deleted`    TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`),
  KEY `idx_book_user` (`book_id`, `user_id`, `deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='图书书签表';

-- ------------------------------------------------------------
-- 脑图(工具箱-脑图设计):家庭级共享,data 存前端 simple-mind-map 的完整 JSON
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `content_mindmap`;
CREATE TABLE `content_mindmap` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`  BIGINT       NOT NULL COMMENT '所属家庭ID',
  `user_id`    BIGINT       NOT NULL COMMENT '创建人ID',
  `title`      VARCHAR(100) NOT NULL COMMENT '脑图标题',
  `data`       LONGTEXT     DEFAULT NULL COMMENT '脑图数据JSON(layout/root/theme/view/config)',
  `thumb_url`  MEDIUMTEXT   DEFAULT NULL COMMENT '列表缩略图(data URL,编辑器保存时生成)',
  `deleted`    TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_family_updated` (`family_id`, `deleted`, `updated_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='脑图表';

-- ------------------------------------------------------------
-- 脑图历史版本快照:编辑器定期/手动存档,误删可回滚(每图保留最近 20 份,超出自动清理)
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `content_mindmap_snapshot`;
CREATE TABLE `content_mindmap_snapshot` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `mindmap_id` BIGINT       NOT NULL COMMENT '脑图ID',
  `family_id`  BIGINT       NOT NULL COMMENT '所属家庭ID(冗余,隔离校验用)',
  `user_id`    BIGINT       NOT NULL COMMENT '创建快照的用户ID',
  `title`      VARCHAR(100) NOT NULL COMMENT '快照时标题',
  `data`       LONGTEXT     DEFAULT NULL COMMENT '脑图数据JSON(getData(true) 全量)',
  `source`     VARCHAR(20)  NOT NULL DEFAULT 'AUTO' COMMENT '来源:AUTO自动/MANUAL手动',
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_mindmap_created` (`mindmap_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='脑图历史版本快照表';

-- ------------------------------------------------------------
-- 56. sys_family_ai_model 家庭级 AI 模型池表(V9.48;V9.49 加 LOCAL 内置本地规则;V9.50 加 provider/secret_key):每家庭多条,type=LLM/IMAGE/ASR/LOCAL
--     AI 调用按功能从本表绑定的模型取配置,无全局兜底;api_key/secret_key ENC 加密存储不回传前端
--     LOCAL=内置本地规则(零 token 离线,不可删改,由 FamilyAiConfigService.ensureLocalModel 懒创建)
--     provider=OPENAI(OpenAI 兼容,默认)/BAIDU(百度短语音,仅 ASR,需 api_key=API Key + secret_key=Secret Key 换 access_token)
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `sys_family_ai_model`;
CREATE TABLE `sys_family_ai_model` (
  `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`   BIGINT       NOT NULL COMMENT '所属家庭ID',
  `name`        VARCHAR(50)  NOT NULL COMMENT '显示名(如 GLM 快模型)',
  `type`        VARCHAR(20)  NOT NULL COMMENT '模型类型:LLM/IMAGE/ASR/LOCAL(本地规则内置)',
  `provider`    VARCHAR(20)  NOT NULL DEFAULT 'OPENAI' COMMENT '服务商:OPENAI(OpenAI兼容)/BAIDU(百度短语音,仅ASR)',
  `base_url`    VARCHAR(200) DEFAULT NULL COMMENT 'OpenAI 兼容服务地址(不含路径,如 https://api.deepseek.com);百度为识别接口地址',
  `api_key`     VARCHAR(500) DEFAULT NULL COMMENT 'API Key(ENC 加密存储;百度为 API Key/client_id)',
  `secret_key`  VARCHAR(500) DEFAULT NULL COMMENT '第二密钥(ENC 加密存储;百度 Secret Key/client_secret,其余为空)',
  `model`       VARCHAR(100) NOT NULL COMMENT '真实模型标识(如 GLM-5.3-Flash / doubao-seedream-5-0-260128 / SenseVoice;百度为 dev_pid 如 1537)',
  `timeout_ms`  INT          DEFAULT NULL COMMENT '单次调用超时(毫秒),留空=默认 30000',
  `chat_rounds` INT DEFAULT NULL COMMENT '聊天历史轮数（默认 6）',
  `chat_max_tokens` INT DEFAULT NULL COMMENT '聊天最大输出 Token',
  `chat_temperature` DOUBLE DEFAULT NULL COMMENT '聊天温度（0–2）',
  `chat_protocol` VARCHAR(16) DEFAULT NULL COMMENT '聊天协议',
  `chat_thinking` VARCHAR(16) DEFAULT NULL COMMENT '思考模式',
  `chat_effort` VARCHAR(16) DEFAULT NULL COMMENT '推理等级',
  `sort_order`  INT          NOT NULL DEFAULT 0 COMMENT '排序',
  `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_family` (`family_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭级 AI 模型池表(每家庭多条,真实密钥不入 git,经界面或 SQL 手动填入)';

-- ------------------------------------------------------------
-- 57. sys_family_ai_feature 家庭级 AI 功能绑定表(V9.48;V9.52 加 fallback_model_id):每家庭每功能一行
--     model_id 指向 sys_family_ai_model.id(主模型),null=该功能未配置(停用)
--     fallback_model_id 指向兜底/辅助模型 id(可空),主模型不足时启用
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `sys_family_ai_feature`;
CREATE TABLE `sys_family_ai_feature` (
  `id`                BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`         BIGINT      NOT NULL COMMENT '所属家庭ID',
  `feature_code`      VARCHAR(30) NOT NULL COMMENT '功能:ITEM_FIND/ITEM_PUT/CHAT/IMAGE/WEATHER_IMAGE/ASR',
  `model_id`          BIGINT      DEFAULT NULL COMMENT '主模型 id(可空=未配置)',
  `fallback_model_id` BIGINT      DEFAULT NULL COMMENT '兜底/辅助模型 id(可空;主模型不足时启用)',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_family_feature` (`family_id`, `feature_code`),
  KEY `idx_model` (`model_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭级 AI 功能绑定表(每家庭每功能一行)';

-- ------------------------------------------------------------
-- 58. sys_synonym 同义词表(V9.52):全局可生长「规范词→别名」映射,录入联想别名 + 找物读表扩展共用
--     canonical=规范词(如 纸巾),alias=同义别名(如 手纸),source=BUILTIN/LLM/USER
--     内存缓存由 SynonymService 预热 + 懒加载兜底;写入 upsert 幂等(uk_syn)
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `sys_synonym`;
CREATE TABLE `sys_synonym` (
  `id`         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `canonical`  VARCHAR(50) NOT NULL COMMENT '规范词(如 纸巾)',
  `alias`      VARCHAR(50) NOT NULL COMMENT '同义别名(如 手纸)',
  `source`     VARCHAR(20) NOT NULL DEFAULT 'BUILTIN' COMMENT '来源:BUILTIN/LLM/USER',
  `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_syn` (`canonical`, `alias`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='同义词表(全局可生长;录入联想+找物扩展共用)';

-- 58. sys_synonym BUILTIN 种子(宁缺毋滥,多词一义示范;「面巾」因与「面巾纸」子串歧义暂不收录)
INSERT INTO `sys_synonym` (`canonical`, `alias`, `source`) VALUES
('纸巾', '卫生纸', 'BUILTIN'), ('纸巾', '厕纸', 'BUILTIN'), ('纸巾', '手纸', 'BUILTIN'), ('纸巾', '面巾纸', 'BUILTIN'),
('遥控器', '遥控', 'BUILTIN'), ('遥控器', '遥控板', 'BUILTIN'),
('剪刀', '剪子', 'BUILTIN'),
('充电器', '充电头', 'BUILTIN'), ('充电器', '充电线', 'BUILTIN'), ('充电器', '数据线', 'BUILTIN'),
('洗发水', '洗头膏', 'BUILTIN'), ('洗发水', '洗发液', 'BUILTIN'),
('拖鞋', '凉拖', 'BUILTIN'), ('拖鞋', '棉拖', 'BUILTIN'),
('毛巾', '洗脸巾', 'BUILTIN'),
('水杯', '杯子', 'BUILTIN'), ('水杯', '口杯', 'BUILTIN'),
('电饭煲', '电饭锅', 'BUILTIN'),
('吹风机', '电吹风', 'BUILTIN'), ('吹风机', '风筒', 'BUILTIN'),
('垃圾桶', '垃圾篓', 'BUILTIN'), ('垃圾桶', '纸篓', 'BUILTIN'),
('台灯', '床头灯', 'BUILTIN'),
('袜子', '短袜', 'BUILTIN'), ('袜子', '长袜', 'BUILTIN');

-- ------------------------------------------------------------
-- 59. sys_oss_component 开源组件台账(V9.71):登记 ihomy 集成的开源软件(直接依赖 + 独立服务)
--     版本检测纯规则(无 AI):npm registry / Maven Central / GitHub Releases;升级仅提示 + 生成方案(不改源码)
--     SERVICE 的当前版本可自动探测(probe_type,见 V9.109):Nextcloud /status.php、Jellyfin /System/Info/Public、HA /api/config
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `sys_oss_component`;
CREATE TABLE `sys_oss_component` (
  `id`                 BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `name`               VARCHAR(100) NOT NULL COMMENT '显示名',
  `component_type`     VARCHAR(20)  NOT NULL COMMENT '类型:NPM/MAVEN/SERVICE',
  `package_ref`        VARCHAR(255) NOT NULL COMMENT '包引用:NPM包名/MAVEN group:artifact/SERVICE owner/repo',
  `current_version`    VARCHAR(50)  DEFAULT NULL COMMENT '当前使用/运行版本(SERVICE 由管理员维护)',
  `latest_version`     VARCHAR(50)  DEFAULT NULL COMMENT '检测到的最新稳定版',
  `update_type`        VARCHAR(20)  NOT NULL DEFAULT 'NONE' COMMENT '更新类型:MAJOR/MINOR/PATCH/NONE',
  `license`            VARCHAR(50)  DEFAULT NULL COMMENT '许可证',
  `repo_url`           VARCHAR(255) DEFAULT NULL COMMENT '主页/仓库链接',
  `purpose`            VARCHAR(255) DEFAULT NULL COMMENT '用途说明',
  `integration_status` VARCHAR(20)  NOT NULL DEFAULT 'FULL' COMMENT '集成状态:FULL/PARTIAL/PLANNED',
  `status`             VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' COMMENT '状态:ACTIVE/IGNORED',
  `managed_by`         VARCHAR(20)  NOT NULL DEFAULT 'INTERNAL' COMMENT '管理方:RENOVATE/INTERNAL',
  `deploy_type`        VARCHAR(20)  DEFAULT NULL COMMENT 'SERVICE 部署方式:CONTAINER/SYSTEMD/OTHER',
  `probe_type`         VARCHAR(20)  DEFAULT NULL COMMENT 'SERVICE 当前版本探测方式:NEXTCLOUD_STATUS/JELLYFIN_INFO/HA_CONFIG(空=管理员手工维护)',
  `probe_url`          VARCHAR(255) DEFAULT NULL COMMENT '探测地址(空=自动取已接入配置里的服务地址)',
  `probe_token`        VARCHAR(255) DEFAULT NULL COMMENT '探测令牌(HA 必填,ENC 加密;接口只回 hasProbeToken)',
  `probed_at`          DATETIME     DEFAULT NULL COMMENT '最近一次当前版本探测时间',
  `probe_message`      VARCHAR(255) DEFAULT NULL COMMENT '最近一次探测结果说明(来源/失败原因,排查用)',
  `assess_json`        TEXT         DEFAULT NULL COMMENT '最近一次 AI 升级评估结果(JSON)',
  `assessed_at`        DATETIME     DEFAULT NULL COMMENT '最近一次 AI 评估时间',
  `vuln_count`         INT          DEFAULT NULL COMMENT '漏洞数(预留)',
  `vuln_severity`      VARCHAR(20)  DEFAULT NULL COMMENT '最高漏洞等级(预留)',
  `last_vuln_scan_at`  DATETIME     DEFAULT NULL COMMENT '最近漏洞扫描时间(预留)',
  `last_checked_at`    DATETIME     DEFAULT NULL COMMENT '最近检测时间',
  `remark`             VARCHAR(255) DEFAULT NULL COMMENT '备注',
  `created_at`         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_type_ref` (`component_type`, `package_ref`),
  KEY `idx_type_status` (`component_type`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='开源组件台账(登记+版本检测+当前版本探测+升级提示)';

-- 种子:61 项 = 前端 NPM 直接依赖 33 + 后端 Maven 显式依赖 23 + 独立服务 5(Nextcloud / Jellyfin / Home Assistant + MySQL / Redis)
-- 版本为实际锁定版本(与 package-lock.json / 解析后的 Maven 依赖一致),不是 package.json/pom.xml 里的声明区间下限
INSERT INTO `sys_oss_component` (`name`, `component_type`, `package_ref`, `current_version`, `license`, `repo_url`, `purpose`, `integration_status`) VALUES
('qrcode-generator', 'NPM', 'qrcode-generator', '2.0.4', 'MIT', 'https://github.com/kazuhikoarase/qrcode-generator', '离线生成家庭标签二维码', 'FULL'),
('jsQR', 'NPM', 'jsqr', '1.4.0', 'Apache-2.0', 'https://github.com/cozmo/jsQR', '本机识别家庭标签二维码', 'FULL'),
('Vue', 'NPM', 'vue', '3.5.44', 'MIT', 'https://github.com/vuejs/core', '前端框架', 'FULL'),
('Vue Router', 'NPM', 'vue-router', '5.4.0', 'MIT', 'https://github.com/vuejs/router', '前端路由', 'FULL'),
('Pinia', 'NPM', 'pinia', '4.1.0', 'MIT', 'https://github.com/vuejs/pinia', '状态管理', 'FULL'),
('Vue I18n', 'NPM', 'vue-i18n', '11.4.17', 'MIT', 'https://github.com/intlify/vue-i18n', '中英双语', 'FULL'),
('Element Plus', 'NPM', 'element-plus', '2.14.7', 'MIT', 'https://github.com/element-plus/element-plus', 'UI 组件库', 'FULL'),
('Element Plus Icons', 'NPM', '@element-plus/icons-vue', '2.3.2', 'MIT', 'https://github.com/element-plus/element-plus-icons', '图标', 'FULL'),
('Axios', 'NPM', 'axios', '1.21.0', 'MIT', 'https://github.com/axios/axios', 'HTTP 客户端', 'FULL'),
('GSAP', 'NPM', 'gsap', '3.15.0', 'Standard', 'https://github.com/greensock/GSAP', '动画引擎', 'FULL'),
('Three.js', 'NPM', 'three', '0.187.0', 'MIT', 'https://github.com/mrdoob/three.js', '3D 光影实验台', 'FULL'),
('epub.js', 'NPM', 'epubjs', '0.3.93', 'BSD-2-Clause', 'https://github.com/futurepress/epub.js', '书架 EPUB 阅读器', 'FULL'),
('PDF.js', 'NPM', 'pdfjs-dist', '6.5.438', 'Apache-2.0', 'https://github.com/mozilla/pdf.js', 'PDF 查看器/户型图底图', 'FULL'),
('simple-mind-map', 'NPM', 'simple-mind-map', '0.14.0', 'MIT', 'https://github.com/wanglin2/mind-map', '工具箱脑图设计', 'FULL'),
('Markdown-it', 'NPM', 'markdown-it', '15.2.1', 'MIT', 'https://github.com/markdown-it/markdown-it', 'Markdown 解析(全站富文本渲染)', 'FULL'),
('GitHub Markdown CSS', 'NPM', 'github-markdown-css', '5.9.0', 'MIT', 'https://github.com/sindresorhus/github-markdown-css', 'Markdown 正文排版基线', 'FULL'),
('highlight.js', 'NPM', 'highlight.js', '11.13.0', 'BSD-3-Clause', 'https://github.com/highlightjs/highlight.js', 'Markdown 代码块语法高亮(按需加载)', 'FULL'),
('DOMPurify', 'NPM', 'dompurify', '3.4.17', 'Apache-2.0', 'https://github.com/cure53/DOMPurify', '博客正文 Markdown 渲染消毒(防存储型 XSS)', 'FULL'),
('QWeather Icons', 'NPM', 'qweather-icons', '1.8.0', 'MIT', 'https://github.com/qwd/Icons', '天气图标字体', 'FULL'),
('Ruffle (Flash 播放器)', 'NPM', '@ruffle-rs/ruffle', '0.7.1', 'MIT/Apache-2.0', 'https://github.com/ruffle-rs/ruffle', '放映厅/小游戏 Flash 播放', 'FULL'),
('EmulatorJS (GBA 模拟器)', 'NPM', '@emulatorjs/emulatorjs', '4.2.3', 'GPL-3.0', 'https://github.com/EmulatorJS/EmulatorJS', '小游戏 GBA/FC 等复古游戏模拟', 'FULL'),
('hls.js', 'NPM', 'hls.js', '1.7.4', 'Apache-2.0', 'https://github.com/video-dev/hls.js', '放映厅 HLS 播放(浏览器放不了的片源回退转码流)', 'FULL'),
('Vitest', 'NPM', 'vitest', '5.0.5', 'MIT', 'https://github.com/vitest-dev/vitest', '前端单元测试(utils 纯逻辑)', 'FULL'),
('Vite', 'NPM', 'vite', '8.3.5', 'MIT', 'https://github.com/vitejs/vite', '前端构建工具', 'FULL'),
('@vitejs/plugin-vue', 'NPM', '@vitejs/plugin-vue', '6.0.10', 'MIT', 'https://github.com/vitejs/vite-plugin-vue', 'Vite 的 Vue 单文件组件支持', 'FULL'),
('unplugin-auto-import', 'NPM', 'unplugin-auto-import', '21.1.0', 'MIT', 'https://github.com/unplugin/unplugin-auto-import', '自动导入(Vue/Element Plus API)', 'FULL'),
('unplugin-vue-components', 'NPM', 'unplugin-vue-components', '32.1.0', 'MIT', 'https://github.com/unplugin/unplugin-vue-components', '组件自动注册(Element Plus 按需引入)', 'FULL'),
('vite-plugin-pwa', 'NPM', 'vite-plugin-pwa', '2.0.0', 'MIT', 'https://github.com/vite-pwa/vite-plugin-pwa', 'PWA(Service Worker/应用清单)', 'FULL'),
('ESLint', 'NPM', 'eslint', '10.14.0', 'MIT', 'https://github.com/eslint/eslint', '代码检查(前端 lint 闸门)', 'FULL'),
('@eslint/js', 'NPM', '@eslint/js', '10.0.1', 'MIT', 'https://github.com/eslint/eslint', 'ESLint 内置推荐规则集', 'FULL'),
('eslint-plugin-vue', 'NPM', 'eslint-plugin-vue', '10.12.0', 'MIT', 'https://github.com/vuejs/eslint-plugin-vue', 'Vue 单文件组件 lint 规则', 'FULL'),
('globals', 'NPM', 'globals', '17.14.0', 'MIT', 'https://github.com/sindresorhus/globals', 'ESLint 环境全局变量定义(浏览器/Node)', 'FULL'),
('Prettier', 'NPM', 'prettier', '3.9.10', 'MIT', 'https://github.com/prettier/prettier', '代码格式化(配置落地,未做全仓重排)', 'FULL'),
('js-yaml', 'NPM', 'js-yaml', '5.5.0', 'MIT', 'https://github.com/nodeca/js-yaml', '工具箱 JSON ↔ YAML 转换', 'FULL'),
('fflate', 'NPM', 'fflate', '0.8.3', 'MIT', 'https://github.com/101arrowz/fflate', '工具箱 ZIP 打包与解压', 'FULL'),
('yaml', 'NPM', 'yaml', '2.9.1', 'ISC', 'https://github.com/eemeli/yaml', '比特口袋数据格式转换 YAML 解析', 'FULL'),
('smol-toml', 'NPM', 'smol-toml', '1.9.1', 'BSD-3-Clause', 'https://github.com/squirrelchat/smol-toml', '比特口袋数据格式转换 TOML 解析', 'FULL'),
('Spring Boot', 'MAVEN', 'org.springframework.boot:spring-boot-starter-parent', '4.1.2', 'Apache-2.0', 'https://github.com/spring-projects/spring-boot', '后端框架', 'FULL'),
('Spring Boot Web', 'MAVEN', 'org.springframework.boot:spring-boot-starter-webmvc', '4.1.2', 'Apache-2.0', 'https://github.com/spring-projects/spring-boot', 'Web/REST(MVC)', 'FULL'),
('Spring Boot Security', 'MAVEN', 'org.springframework.boot:spring-boot-starter-security', '4.1.2', 'Apache-2.0', 'https://github.com/spring-projects/spring-boot', '认证授权(过滤链)', 'FULL'),
('Spring Boot Validation', 'MAVEN', 'org.springframework.boot:spring-boot-starter-validation', '4.1.2', 'Apache-2.0', 'https://github.com/spring-projects/spring-boot', '参数校验', 'FULL'),
('Spring Boot Data Redis', 'MAVEN', 'org.springframework.boot:spring-boot-starter-data-redis', '4.1.2', 'Apache-2.0', 'https://github.com/spring-projects/spring-boot', 'Redis(缓存/令牌/验证码)', 'FULL'),
('Spring Boot AOP', 'MAVEN', 'org.springframework.boot:spring-boot-starter-aspectj', '4.1.2', 'Apache-2.0', 'https://github.com/spring-projects/spring-boot', '切面(权限/操作日志)', 'FULL'),
('Spring Boot WebSocket', 'MAVEN', 'org.springframework.boot:spring-boot-starter-websocket', '4.1.2', 'Apache-2.0', 'https://github.com/spring-projects/spring-boot', '聊天室 WebSocket', 'FULL'),
('Spring Boot Mail', 'MAVEN', 'org.springframework.boot:spring-boot-starter-mail', '4.1.2', 'Apache-2.0', 'https://github.com/spring-projects/spring-boot', '密码找回邮件(SMTP)', 'FULL'),
('MyBatis-Plus', 'MAVEN', 'com.baomidou:mybatis-plus-spring-boot4-starter', '3.5.18', 'Apache-2.0', 'https://github.com/baomidou/mybatis-plus', 'ORM', 'FULL'),
('MyBatis-Plus JSQLParser', 'MAVEN', 'com.baomidou:mybatis-plus-jsqlparser', '3.5.18', 'Apache-2.0', 'https://github.com/baomidou/mybatis-plus', '分页插件(3.5.9 起拆为独立模块)', 'FULL'),
('MySQL Connector/J', 'MAVEN', 'com.mysql:mysql-connector-j', '9.7.0', 'GPL-2.0', 'https://github.com/mysql/mysql-connector-j', 'MySQL 驱动(跟踪 8.4 LTS,不跟 26.x 日历版本线)', 'FULL'),
('Hutool', 'MAVEN', 'cn.hutool:hutool-all', '5.8.48', 'MulanPSL-2.0', 'https://github.com/dromara/hutool', '工具库(农历/文本等)', 'FULL'),
('JJWT', 'MAVEN', 'io.jsonwebtoken:jjwt-api', '0.12.7', 'Apache-2.0', 'https://github.com/jwtk/jjwt', 'JWT 双 token', 'FULL'),
('JJWT Impl', 'MAVEN', 'io.jsonwebtoken:jjwt-impl', '0.12.7', 'Apache-2.0', 'https://github.com/jwtk/jjwt', 'JWT 实现(runtime)', 'FULL'),
('JJWT Jackson', 'MAVEN', 'io.jsonwebtoken:jjwt-jackson', '0.12.7', 'Apache-2.0', 'https://github.com/jwtk/jjwt', 'JWT JSON 序列化(runtime)', 'FULL'),
('SpringDoc OpenAPI', 'MAVEN', 'org.springdoc:springdoc-openapi-starter-webmvc-ui', '3.2.0', 'Apache-2.0', 'https://github.com/springdoc/springdoc-openapi', '接口文档', 'FULL'),
('Lombok', 'MAVEN', 'org.projectlombok:lombok', '1.18.48', 'MIT', 'https://github.com/projectlombok/lombok', '编译期样板代码生成(Boot 4.1.2 BOM 托管)', 'FULL'),
('mp3agic', 'MAVEN', 'com.mpatric:mp3agic', '0.9.1', 'MIT', 'https://github.com/mpatric/mp3agic', '音乐元数据解析', 'FULL'),
-- Android 壳专用(不进后端 jar):Google Maven 分发,升级巡检按 androidx 发布说明人工核对
('Health Connect Client', 'MAVEN', 'androidx.health.connect:connect-client', '1.1.0', 'Apache-2.0', 'https://developer.android.com/jetpack/androidx/releases/health-connect', 'Android 手环健康数据读取', 'FULL'),
('AndroidX Credential Manager', 'MAVEN', 'androidx.credentials:credentials', '1.6.0', 'Apache-2.0', 'https://developer.android.com/jetpack/androidx/releases/credentials', 'Android 系统密码记录器读写登录凭据', 'FULL'),
('Credential Manager Play Services Auth', 'MAVEN', 'androidx.credentials:credentials-play-services-auth', '1.6.0', 'Apache-2.0', 'https://developer.android.com/jetpack/androidx/releases/credentials', 'Android Credential Manager 的 Google Play 服务实现', 'FULL'),
('LatLongToTimezoneMaven', 'MAVEN', 'com.moodysalem:LatLongToTimezoneMaven', '1.2', 'MIT', 'https://github.com/moodysalem/LatLongToTimezoneMaven', '离线查询家庭地点时区', 'FULL'),
('Spring Boot Test', 'MAVEN', 'org.springframework.boot:spring-boot-starter-test', '4.1.2', 'Apache-2.0', 'https://github.com/spring-projects/spring-boot', '后端单元测试(JUnit5/AssertJ)', 'FULL'),
('Nextcloud', 'SERVICE', 'nextcloud/server', NULL, 'AGPL-3.0', 'https://github.com/nextcloud/server', 'WebDAV/Nextcloud 存储后端', 'PARTIAL'),
('Jellyfin', 'SERVICE', 'jellyfin/jellyfin', '10.9.11', 'GPL-2.0', 'https://github.com/jellyfin/jellyfin', '放映厅媒体引擎(刮削/转码/字幕轨/TV 客户端;API 集成,界面自建)', 'PARTIAL'),
('Home Assistant', 'SERVICE', 'home-assistant/core', NULL, 'Apache-2.0', 'https://github.com/home-assistant/core', '智能家居中控(实体状态采集/设备控制;API 集成,界面自建)', 'PARTIAL'),
('MySQL', 'SERVICE', 'mysql/mysql-server', '8.4.11', 'GPL-2.0', 'https://github.com/mysql/mysql-server', '关系型数据库(业务数据持久化,端口 6306);跟踪 8.4 LTS,不跟 26.x 创新版', 'FULL'),
('Redis', 'SERVICE', 'redis/redis', '8.10.3', 'AGPL-3.0', 'https://github.com/redis/redis', '缓存/令牌/验证码/限流(内存数据存储,只绑回环)', 'FULL');

-- NPM/MAVEN 直接依赖交由 Renovate 检测 + 生成 PR,SERVICE 独立服务由台账内部维护(默认 INTERNAL)

-- ------------------------------------------------------------
-- 60. family_vault_item 家庭保险箱条目(V9.98):家庭共享的账号密码与保密文本保管箱
--     kind 区分 CREDENTIAL账密 / SECRET保密文本(V18.85);
--     password_enc / secret_enc 存 ENC(Base64(iv+密文+tag)) 密文(盐值 sys_parameter.aes-salt);
--     列表接口只出掩码,明文仅经 /vault/{id}/password 或 /vault/{id}/secret 揭示(写操作日志)
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_vault_item`;
CREATE TABLE `family_vault_item` (
  `id`           BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`    BIGINT        NOT NULL COMMENT '所属家庭ID',
  `kind`         VARCHAR(20)   NOT NULL DEFAULT 'CREDENTIAL' COMMENT '条目类型: CREDENTIAL账密/SECRET保密文本',
  `name`         VARCHAR(100)  NOT NULL COMMENT '条目名称(如:家庭网盘)',
  `category`     VARCHAR(30)   NOT NULL DEFAULT 'OTHER' COMMENT '分类: SITE网站/APP应用/BANK银行卡/DEVICE设备/WIFI无线网络/SOCIAL社交/OTHER其他',
  `username`     VARCHAR(200)  DEFAULT NULL COMMENT '账号/用户名',
  `password_enc` VARCHAR(1024) DEFAULT NULL COMMENT '密码密文 ENC(...)(AES-GCM,盐值 sys_parameter.aes-salt)',
  `secret_enc`   MEDIUMTEXT    COMMENT '保密文本密文 ENC(...)(AES-GCM,盐值 sys_parameter.aes-salt,仅 SECRET)',
  `url`          VARCHAR(500)  DEFAULT NULL COMMENT '登录地址',
  `tags`         VARCHAR(200)  DEFAULT NULL COMMENT '标签(逗号分隔,可搜索)',
  `note`         VARCHAR(1000) DEFAULT NULL COMMENT '备注',
  `owner_id`     BIGINT        NOT NULL COMMENT '创建人ID(PRIVATE 条目仅创建人可见)',
  `visibility`   VARCHAR(20)   NOT NULL DEFAULT 'FAMILY' COMMENT '可见范围: PRIVATE仅自己/FAMILY家庭可见',
  `deleted`      TINYINT       NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0正常/1已删除',
  `created_at`   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_family_created` (`family_id`, `deleted`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭保险箱条目(账号密码与保密文本保管箱)';

-- ------------------------------------------------------------
-- 61. family_loan 家庭贷款记录(V9.101):登记真实贷款,还款流水由前端按事件时间轴重算
--     金额单位为元;rate 为年利率百分数(3.1 = 3.1%)。组合贷按渠道拆成多条记录。
--     loan_date/first_pay_date 填写后首期按实际天数计息;first_payment 可按账单覆盖首期还款额。
--     V11.43 加 account_id:绑定还款账户后,每期到期还款额自动记到该账户(记账本支出),
--     中途换账户走 family_loan_event 的 ACCOUNT_CHANGE 事件。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_loan`;
CREATE TABLE `family_loan` (
  `id`             BIGINT         NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`      BIGINT         NOT NULL COMMENT '所属家庭ID',
  `name`           VARCHAR(100)   NOT NULL COMMENT '贷款名称(如:建行房贷)',
  `contract_no`    VARCHAR(100)   DEFAULT NULL COMMENT '贷款合同编号(选填)',
  `channel`        VARCHAR(20)    NOT NULL DEFAULT 'OTHER' COMMENT '资金渠道: COMMERCIAL商业贷款/FUND公积金贷款/OTHER其他',
  `method`         VARCHAR(30)    NOT NULL DEFAULT 'EQUAL_INSTALLMENT' COMMENT '还款方式: EQUAL_INSTALLMENT等额本息/EQUAL_PRINCIPAL等额本金',
  `amount`         DECIMAL(14, 2) NOT NULL COMMENT '贷款本金(元)',
  `months`         INT            NOT NULL COMMENT '还款期数(月)',
  `loan_date`      DATE           DEFAULT NULL COMMENT '放款日(可空;与首期还款日一起推出首期计息天数)',
  `first_pay_date` DATE           DEFAULT NULL COMMENT '首期还款日(可空;期次换算真实年月与推算已还期数)',
  `first_payment`  DECIMAL(14, 2) DEFAULT NULL COMMENT '首期还款额(元,可空;空=按整月口径推算)',
  `rate`           DECIMAL(6, 4)  NOT NULL COMMENT '初始年利率(%)',
  `account_id`     BIGINT         DEFAULT NULL COMMENT '还款账户ID(family_book_account.id;空=不自动记账)',
  `group_name`     VARCHAR(100)   DEFAULT NULL COMMENT '贷款组名称(选填;同组贷款合并展示合计,如商贷+公积金同填「组合贷」)',
  `note`           VARCHAR(500)   DEFAULT NULL COMMENT '备注',
  `created_by`     BIGINT         NOT NULL COMMENT '创建人ID',
  `deleted`        TINYINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0正常/1已删除',
  `created_at`     DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`     DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_family_created` (`family_id`, `deleted`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭贷款记录(真实贷款登记)';

-- ------------------------------------------------------------
-- 62. family_loan_event 贷款事件时间轴(V9.101):利率调整/提前还款,编辑时整体重写(物理删,无逻辑删列)
--     事件在第 N 期还款之后生效:利率调整 → 第 N+1 期起按新利率;提前还款 → 第 N 期后减少剩余本金。
--     V11.43 加 ACCOUNT_CHANGE(换还款账户)与 account_id:同样「第 N 期还款之后生效」,第 N+1 期起
--     月供记到新账户;account_id 为空 = 从此不再自动记账。初始还款账户在 family_loan.account_id(第 1 期起)。
--     子表不带 family_id(家庭隔离由主记录保证)。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_loan_event`;
CREATE TABLE `family_loan_event` (
  `id`               BIGINT         NOT NULL AUTO_INCREMENT COMMENT '主键',
  `loan_id`          BIGINT         NOT NULL COMMENT '所属贷款ID(family_loan.id)',
  `effective_period` INT            NOT NULL COMMENT '生效期次:在第N期还款之后生效',
  `trigger_date`     DATE           DEFAULT NULL COMMENT '事件触发日(选填;与生效期次互为表述,重新拖拽时据它确认日期)',
  `type`             VARCHAR(20)    NOT NULL COMMENT '事件类型: RATE_CHANGE利率调整/PREPAY提前还款/ACCOUNT_CHANGE换还款账户',
  `rate`             DECIMAL(6, 4)  DEFAULT NULL COMMENT '调整后的年利率(%)(RATE_CHANGE时有效)',
  `amount`           DECIMAL(14, 2) DEFAULT NULL COMMENT '提前还款金额(元)(PREPAY时有效)',
  `strategy`         VARCHAR(20)    DEFAULT NULL COMMENT '提前还款处理: SHORTEN缩短年限/REDUCE减少月供',
  `account_id`       BIGINT         DEFAULT NULL COMMENT '变更后的还款账户ID(ACCOUNT_CHANGE时有效;空=从此不自动记账)',
  `note`             VARCHAR(500)   DEFAULT NULL COMMENT '备注',
  `created_at`       DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_loan` (`loan_id`, `effective_period`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭贷款事件时间轴(利率调整/提前还款)';

-- ------------------------------------------------------------
-- 63. sys_media_server 放映厅媒体引擎配置(V9.106):每家庭一条(一家庭一个媒体服务器)。
--     ihomy 只通过 HTTP 调它的 REST API(列表/详情/播放地址/观看状态),视频流量由客户端直连;
--     password 存 ENC(Base64(iv+密文+tag)) 密文(盐值 sys_parameter.aes-salt),接口只回 hasPassword。
--     配置表按家庭唯一,不做逻辑删除(清空即删行,避免 uk_family 与软删互斥)。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `sys_media_server`;
CREATE TABLE `sys_media_server` (
  `id`                BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`         BIGINT       NOT NULL COMMENT '所属家庭ID',
  `server_type`       VARCHAR(20)  NOT NULL DEFAULT 'JELLYFIN' COMMENT '引擎类型: JELLYFIN/EMBY',
  `server_url`        VARCHAR(255) NOT NULL COMMENT '后端访问地址(家庭网络/隧道地址)',
  `public_url`        VARCHAR(255) DEFAULT NULL COMMENT '客户端播放直连地址(空=同 server_url)',
  `username`          VARCHAR(100) NOT NULL COMMENT '媒体服务器账号',
  `password`          VARCHAR(500) NOT NULL COMMENT '账号密码(ENC 加密)',
  `enabled`           TINYINT      NOT NULL DEFAULT 1 COMMENT '是否启用: 1启用/0停用',
  `last_connected_at` DATETIME     DEFAULT NULL COMMENT '最近一次连接成功时间',
  `created_by`        BIGINT       DEFAULT NULL COMMENT '创建人',
  `created_at`        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_family` (`family_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='放映厅媒体引擎接入配置(家庭级)';

-- ------------------------------------------------------------
-- 64. sys_media_user_config 成员播放档案(V9.107):成员在放映厅用自己的媒体服务器账号看片,
--     各自的「继续观看/看过」互不干扰;没配的成员沿用家庭账号(全家共用一份进度)。
--     password 存 ENC(Base64(iv+密文+tag)) 密文;按「家庭 + 成员」唯一,不做逻辑删除。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `sys_media_user_config`;
CREATE TABLE `sys_media_user_config` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`  BIGINT       NOT NULL COMMENT '所属家庭ID',
  `user_id`    BIGINT       NOT NULL COMMENT '成员用户ID',
  `username`   VARCHAR(100) NOT NULL COMMENT '该成员在媒体服务器上的账号',
  `password`   VARCHAR(500) NOT NULL COMMENT '账号密码(ENC 加密)',
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_family_user` (`family_id`, `user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='成员在放映厅媒体服务器上的个人账号(各自续看)';

-- ------------------------------------------------------------
-- 65. sys_iot_config 智能家居接入配置(V10.5):每家庭一条,填 Home Assistant 站点地址与长期访问令牌。
--     ihomy 只调 HA 的 REST API(读实体状态 / 调服务控制设备),协议与设备接入全归 HA。
--     token 存 ENC(Base64(iv+密文+tag)) 密文(盐值 sys_parameter.aes-salt),接口只回 hasToken。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `sys_iot_config`;
CREATE TABLE `sys_iot_config` (
  `id`           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`    BIGINT       NOT NULL COMMENT '所属家庭ID',
  `base_url`     VARCHAR(300) NOT NULL COMMENT 'HA 站点地址(http(s)://host:8123,不含 /api)',
  `token`        VARCHAR(512) NOT NULL COMMENT '长期访问令牌(ENC 加密)',
  `enabled`      TINYINT      NOT NULL DEFAULT 1 COMMENT '是否启用采集: 1启用/0停用',
  `last_sync_at` DATETIME     DEFAULT NULL COMMENT '最近一次同步成功时间',
  `last_error`   VARCHAR(255) DEFAULT NULL COMMENT '最近一次同步失败原因',
  `created_by`   BIGINT       DEFAULT NULL COMMENT '创建人',
  `created_at`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_family` (`family_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='智能家居(Home Assistant)接入配置(家庭级)';

-- ------------------------------------------------------------
-- 66. sys_iot_device 家庭智能设备(V10.5):从 HA 实体状态同步,family_id 隔离。
--     entity_id 即 HA 实体 ID(sensor.xxx / switch.xxx),按家庭唯一;
--     room 为自由文本(仪表盘分组用),由家长在中控页填写;enabled=0 隐藏不参与展示与历史。
--     last_seen_at 取 HA 的 last_updated(实体最近一次上报),state 取最近状态值。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `sys_iot_device`;
CREATE TABLE `sys_iot_device` (
  `id`              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`       BIGINT       NOT NULL COMMENT '所属家庭ID',
  `entity_id`       VARCHAR(100) NOT NULL COMMENT 'HA 实体ID(如 sensor.living_room_temp)',
  `name`            VARCHAR(100) NOT NULL COMMENT '显示名称(取 HA friendly_name)',
  `domain`          VARCHAR(30)  NOT NULL COMMENT '实体域: sensor/binary_sensor/switch/light/climate/...',
  `device_class`    VARCHAR(40)  DEFAULT NULL COMMENT '设备类别(HA device_class,如 temperature/humidity)',
  `unit`            VARCHAR(20)  DEFAULT NULL COMMENT '计量单位(如 °C / %)',
  `room`            VARCHAR(50)  DEFAULT NULL COMMENT '所属房间(自由文本,中控页手工分组)',
  `state`           VARCHAR(255) DEFAULT NULL COMMENT '最近状态值',
  `state_attrs` TEXT DEFAULT NULL COMMENT '允许展示的设备属性',
  `state_micros` BIGINT DEFAULT NULL COMMENT 'HA 状态更新时间（微秒）',
  `plan_anchor` TEXT DEFAULT NULL COMMENT '户型挂点及复核依据',
  `anchor_version` BIGINT NOT NULL DEFAULT 0 COMMENT '户型挂点版本',
  `enabled`         TINYINT      NOT NULL DEFAULT 1 COMMENT '是否展示: 1展示/0隐藏',
  `visibility`      VARCHAR(20)  NOT NULL DEFAULT 'FAMILY' COMMENT '可见范围:PRIVATE仅家长/FAMILY家庭成员(设备无作者,只支持两档)',
  `last_seen_at`    DATETIME     DEFAULT NULL COMMENT 'HA 最近一次上报时间',
  `last_sample_at`  DATETIME     DEFAULT NULL COMMENT '最近一次写入历史的时间(采样节流用)',
  `created_at`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_family_entity` (`family_id`, `entity_id`),
  KEY `idx_family_enabled_room` (`family_id`, `enabled`, `room`),
  KEY `idx_family_visibility` (`family_id`, `visibility`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭智能设备(从 Home Assistant 同步)';

-- ------------------------------------------------------------
-- 67. sys_iot_data 智能设备时序数据(V10.5):温湿度等传感值按变更/最短 10 分钟采样一条,
--     每晚清理 90 天前旧数据(家庭规模数据量小)。历史曲线按 (device_id, created_at) 查。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `sys_iot_data`;
CREATE TABLE `sys_iot_data` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `device_id`  BIGINT       NOT NULL COMMENT '设备ID(sys_iot_device.id)',
  `value`      VARCHAR(255) NOT NULL COMMENT '状态值',
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '采样时间',
  PRIMARY KEY (`id`),
  KEY `idx_device_created` (`device_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='智能设备历史数据(按天清理,只留近期)';

-- ------------------------------------------------------------
-- V10.9 family_announcement 家庭公告/广告位表(自建,不接第三方)
--   家长维护图片横幅 + 跳转链接,按 sort_order 升序展示;成员与公开家庭访客可读。
--   start_date/end_date 可空=长期有效;enabled=0 停用(仅家长可见)。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_announcement`;
CREATE TABLE `family_announcement` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`  BIGINT       NOT NULL COMMENT '所属家庭ID',
  `title`      VARCHAR(100) NOT NULL COMMENT '公告标题',
  `image_url`  VARCHAR(500) DEFAULT NULL COMMENT '横幅图片URL',
  `link_url`   VARCHAR(500) DEFAULT NULL COMMENT '跳转链接',
  `sort_order` INT          NOT NULL DEFAULT 0 COMMENT '排序值(小在前)',
  `enabled`    TINYINT      NOT NULL DEFAULT 1 COMMENT '0停用 1启用',
  `start_date` DATE         DEFAULT NULL COMMENT '生效开始(空=立即)',
  `end_date`   DATE         DEFAULT NULL COMMENT '生效结束(空=长期)',
  `created_by` BIGINT       DEFAULT NULL COMMENT '创建人ID',
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted`    TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`),
  KEY `idx_family_deleted` (`family_id`, `deleted`, `enabled`),
  KEY `idx_family_sort` (`family_id`, `deleted`, `sort_order`, `id` DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭公告/广告位表(自建,图片+链接)';

-- 家庭文件:通用文件入口(分享收件「存到文件」与文件页上传都落这里);
-- 与相册/图书馆/放映厅并列,不参与游客公开(FileAccessMapper 刻意不登记)
DROP TABLE IF EXISTS `family_file`;
CREATE TABLE `family_file` (
  `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`   BIGINT       NOT NULL COMMENT '所属家庭ID',
  `uploader_id` BIGINT       DEFAULT NULL COMMENT '上传人ID',
  `file_name`   VARCHAR(255) NOT NULL COMMENT '原始文件名(展示用)',
  `file_url`    VARCHAR(500) NOT NULL COMMENT '文件URL(/files/...)',
  `mime_type`   VARCHAR(120) DEFAULT NULL COMMENT 'MIME 类型',
  `file_size`   BIGINT       DEFAULT NULL COMMENT '字节数',
  `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted`     TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  `deleted_at`  DATETIME     DEFAULT NULL COMMENT '删除时间',
  PRIMARY KEY (`id`),
  KEY `idx_family_deleted_created` (`family_id`, `deleted`, `created_at` DESC),
  KEY `idx_family_deleted_name` (`family_id`, `deleted`, `file_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭文件(通用文件列表,不进相册/图书馆)';

-- 首页模块:智能家居中控入口(家庭组,排工具箱前);sys_home_module 无唯一约束兜底,用 NOT EXISTS 防重
INSERT INTO `sys_home_module` (`code`, `title`, `icon`, `path`, `category`, `position`, `sort_order`, `enabled`)
SELECT 'iot', '智能家居', 'icon-iot', '/iot', 'family', 'left', 16, 1
WHERE NOT EXISTS (SELECT 1 FROM `sys_home_module` WHERE `code` = 'iot' AND `family_id` IS NULL);

-- 首页模块:家庭公告入口(家庭组)
INSERT INTO `sys_home_module` (`code`, `title`, `icon`, `path`, `category`, `position`, `sort_order`, `enabled`)
SELECT 'announcement', '家庭公告', 'icon-announcement', '/announcement', 'family', 'left', 15, 1
WHERE NOT EXISTS (SELECT 1 FROM `sys_home_module` WHERE `code` = 'announcement' AND `family_id` IS NULL);

-- 首页模块:回收站入口(系统组,排在设置之前)
INSERT INTO `sys_home_module` (`code`, `title`, `icon`, `path`, `category`, `position`, `sort_order`, `enabled`)
SELECT 'recycle', '回收站', 'icon-recycle', '/recycle', 'system', 'left', 88, 1
WHERE NOT EXISTS (SELECT 1 FROM `sys_home_module` WHERE `code` = 'recycle' AND `family_id` IS NULL);

-- NPM/MAVEN 直接依赖交由 Renovate 检测 + 生成 PR,SERVICE 独立服务由台账内部维护(默认 INTERNAL)
UPDATE `sys_oss_component` SET `managed_by` = 'RENOVATE' WHERE `component_type` IN ('NPM', 'MAVEN');

-- SERVICE 当前版本探测方式:Nextcloud/Jellyfin 走各自公开状态接口(免令牌),HA 走带令牌的配置接口
UPDATE `sys_oss_component` SET `probe_type` = 'NEXTCLOUD_STATUS' WHERE `component_type` = 'SERVICE' AND `package_ref` = 'nextcloud/server';
UPDATE `sys_oss_component` SET `probe_type` = 'JELLYFIN_INFO'    WHERE `component_type` = 'SERVICE' AND `package_ref` = 'jellyfin/jellyfin';
UPDATE `sys_oss_component` SET `probe_type` = 'HA_CONFIG'        WHERE `component_type` = 'SERVICE' AND `package_ref` = 'home-assistant/core';

-- 基础设施服务部署方式:MySQL 生产为本机部署,Redis 走 Docker(见 docs/部署指导-Linux.md)
UPDATE `sys_oss_component` SET `deploy_type` = 'SYSTEMD'   WHERE `component_type` = 'SERVICE' AND `package_ref` = 'mysql/mysql-server';
UPDATE `sys_oss_component` SET `deploy_type` = 'CONTAINER' WHERE `component_type` = 'SERVICE' AND `package_ref` = 'redis/redis';

-- 版本轨道降噪:MySQL 服务与 Connector/J 只跟随 8.4 LTS 补丁线,
-- 不跟 GitHub 的 mysql-cluster-26.x 创新版与 Connector 26.x 日历版本线,置 IGNORED 防误报升级项
UPDATE `sys_oss_component` SET `status` = 'IGNORED'
 WHERE `component_type` = 'SERVICE' AND `package_ref` = 'mysql/mysql-server';
UPDATE `sys_oss_component` SET `status` = 'IGNORED'
 WHERE `component_type` = 'MAVEN' AND `package_ref` = 'com.mysql:mysql-connector-j';

-- ------------------------------------------------------------
-- 66. 演示家庭内容补满（V10.28）
--     未登录访客默认落到演示家庭（is_default=1 且 is_public=1），他能看到的只有公开内容：
--     游客首页只显示「家人动态 / 天气 / 纪念日 / 相册」四类卡片，相册取
--     PhotoMapper.selectLatestPublicByFamily（要求相册 type='public' 且照片 visibility='PUBLIC'），
--     动态流取 ActivityFeedService 的 publicOnly 分支（blog/diary/photo/video/wish/book 的 PUBLIC 项）。
--     原先演示家庭一张照片都没有、公开博客仅 2 篇、stats 为空，游客页近乎空白，故在此铺满。
--     演示照片为 scripts/gen-demo-photos.py 生成的矢量风景，URL 指向前端静态目录 /demo/
--     （随 frontend/dist 一起部署；不走 /files/ 故无需 FileAccessMapper 反查登记）。
--     ⚠ 本段必须在全部建表之后：它要写 content_wish 等在建表序列上靠后的表
--     （§28 的演示种子插在建表中间，那里只能写早于它的表）。
-- ------------------------------------------------------------
SET @demo_owner  = (SELECT id FROM `sys_user` WHERE username = 'demo_owner');
SET @demo_member = (SELECT id FROM `sys_user` WHERE username = 'demo_member');
SET @demo_child  = (SELECT id FROM `sys_user` WHERE username = 'demo_child');

-- share_token 显式给固定值：空库安装（只跑 schema.sql，不跑 migrations 的兜底回填）时相册也有分享链接
INSERT INTO `content_photo_album` (`name`, `type`, `visibility`, `share_token`, `family_id`, `created_by`) VALUES
('四季风景', 'public', 'PUBLIC', 'd3m0seasons2026v', @fid, @demo_owner),
('周末出游', 'public', 'PUBLIC', 'd3m0weekend2026v', @fid, @demo_member);
SET @album_season = (SELECT id FROM `content_photo_album` WHERE `name` = '四季风景' AND `family_id` = @fid LIMIT 1);
SET @album_trip   = (SELECT id FROM `content_photo_album` WHERE `name` = '周末出游' AND `family_id` = @fid LIMIT 1);

-- taken_at 铺在最近几天；created_at 用插入时刻（首页拍立得按 created_at 取「近 7 天」那批）
INSERT INTO `content_photo` (`album_id`, `url`, `description`, `taken_at`, `location`, `author_id`, `family_id`, `visibility`) VALUES
(@album_season, '/demo/sunrise-mountain.svg', '清晨的山顶，云海翻涌',      NOW() - INTERVAL 2 DAY, '泰山',   @demo_owner,  @fid, 'PUBLIC'),
(@album_season, '/demo/autumn-park.svg',      '公园里的银杏黄了',          NOW() - INTERVAL 3 DAY, '城市公园', @demo_member, @fid, 'PUBLIC'),
(@album_season, '/demo/sakura.svg',           '春天的樱花开了',            NOW() - INTERVAL 4 DAY, '武大',   @demo_member, @fid, 'PUBLIC'),
(@album_season, '/demo/snow-village.svg',     '下雪后的村子，安静得像画',    NOW() - INTERVAL 5 DAY, '姥姥家', @demo_owner,  @fid, 'PUBLIC'),
(@album_trip,   '/demo/seaside-dusk.svg',     '海边的黄昏，风很温柔',      NOW() - INTERVAL 1 DAY, '青岛',   @demo_member, @fid, 'PUBLIC'),
(@album_trip,   '/demo/forest-path.svg',      '林间小径，适合慢慢走',      NOW() - INTERVAL 1 DAY, '森林公园', @demo_owner,  @fid, 'PUBLIC'),
(@album_trip,   '/demo/starry-lake.svg',      '湖边看星星，银河很亮',      NOW() - INTERVAL 6 DAY, '郊外营地', @demo_child,  @fid, 'PUBLIC'),
(@album_trip,   '/demo/city-night.svg',       '城市夜景，万家灯火',        NOW() - INTERVAL 6 DAY, '市中心', @demo_owner,  @fid, 'PUBLIC');

-- 补充公开博客（§28 种子里只有 2 篇 PUBLIC）
INSERT INTO `content_blog` (`title`, `content`, `author_id`, `family_id`, `status`, `visibility`, `view_count`, `category`) VALUES
('秋日登山记', '秋高气爽，约上山友一起去爬泰山。\n\n从红门出发，一路石阶，走到中天门已经中午。山里的树叶黄了一半，风一吹哗啦啦地落。\n\n- 出发：早上 6 点\n- 登顶：中午 12 点半\n- 教训：带的水不够喝，下次至少背 3 升\n\n山顶的云海真的值得爬这一趟。',
 @demo_owner, @fid, 'PUBLISHED', 'PUBLIC', 26, '旅行游记'),
('番茄牛腩：一锅炖出的周末味道', '周末在家炖了一锅番茄牛腩，记录下来下次照着做。\n\n**材料**：牛腩 800g、番茄 4 个、洋葱 1 个、姜片、番茄膏一小勺。\n\n**步骤**：\n1. 牛腩冷水下锅焯水，撇沫捞出；\n2. 少油炒香洋葱姜片，下番茄炒出沙，加番茄膏；\n3. 下牛腩翻匀，加热水没过，小火炖 90 分钟；\n4. 出锅前收汁，撒葱花。\n\n小宝说比饭店的好吃。',
 @demo_member, @fid, 'PUBLISHED', 'PUBLIC', 19, '美食记录'),
('阳台改造：给孩子一块小花园', '一直想在阳台上给小宝弄块能自己种点东西的地方，这个周末终于动手了。\n\n- 买了两组长条花箱 + 营养土\n- 种了薄荷、小番茄、向日葵\n- 做了一个浇水排班表，贴在冰箱上\n\n每天放学第一件事就是去看看有没有发芽。',
 @demo_member, @fid, 'PUBLISHED', 'PUBLIC', 14, '生活随笔'),
('读《小王子》：每个大人都曾是孩子', '重读《小王子》，和第一次看的感觉完全不一样。\n\n> 重要的东西用眼睛是看不见的。\n\n小时候觉得是童话，现在觉得是写给大人的提醒：别把好奇心弄丢了。读完了，也念给小宝听了一章。',
 @demo_owner, @fid, 'PUBLISHED', 'PUBLIC', 9, '读书笔记');

-- 公开日记（§28 种子里两条都是 FAMILY，游客看不到）
INSERT INTO `content_diary` (`content`, `mood`, `weather`, `author_id`, `family_id`, `visibility`) VALUES
('秋天真的来了，早晚开始凉，出门要加件外套。下班路上闻到了桂花香。', '平静', '晴', @demo_owner, @fid, 'PUBLIC'),
('把今年出去玩的照片整理进了相册，一张张翻过去，好像又重新走了一遍。', '开心', '多云', @demo_member, @fid, 'PUBLIC'),
('今天美术课画了大海，老师说我画的海是金色的，因为灯塔的光照上去啦。', '自豪', '晴', @demo_child, @fid, 'PUBLIC');

-- 公开愿望（游客在动态流里能看到）
INSERT INTO `content_wish` (`title`, `reason`, `category`, `status`, `requester_id`, `family_id`, `visibility`) VALUES
('全家一起去看一次海', '想带小宝在沙滩上堆一次城堡', '旅行', 'PENDING', @demo_child, @fid, 'PUBLIC'),
('学会做提拉米苏', '生日的时候可以自己做蛋糕', '美食', 'PENDING', @demo_owner, @fid, 'PUBLIC'),
('换一台更大的烤箱', '现在的烤箱放不下整只鸡', '生活', 'PENDING', @demo_member, @fid, 'PUBLIC'),
('去北方看一次雪', '长这么大还没见过真的下雪', '旅行', 'ACHIEVED', @demo_child, @fid, 'PUBLIC');

-- 家庭公告（游客可读：AnnouncementService.list 对非家长只返回「启用且在有效期内」的项，
-- start_date/end_date 留 NULL 即永不过期，演示内容不会被时间淘汰）
INSERT INTO `family_announcement` (`title`, `image_url`, `sort_order`, `enabled`, `created_by`, `family_id`) VALUES
('周末全家去秋游', '/demo/autumn-park.svg', 1, 1, @demo_owner, @fid),
('欢迎来到 ihomy 演示家庭', '/demo/sunrise-mountain.svg', 2, 1, @demo_owner, @fid),
('本月读书会：《小王子》', '/demo/starry-lake.svg', 3, 1, @demo_member, @fid);

-- 厨房菜谱（游客可读：RecipeController 未登录时按演示家庭取数；封面为 scripts/gen-demo-photos.py 的餐盘插画）
INSERT INTO `family_recipe` (`name`, `cover_image`, `cuisine`, `category`, `flavor`, `description`, `ingredients`, `equipment`, `steps`, `author_id`, `family_id`) VALUES
('番茄炒蛋', '/demo/dish-tomato-egg.svg', 'OTHER', 'HOT', 'SAVORY', '酸甜开胃的家常快手菜，十分钟上桌。',
 '[{"name":"鸡蛋","quantity":"3","unit":"个"},{"name":"番茄","quantity":"2","unit":"个"},{"name":"食盐","quantity":"适量","unit":""},{"name":"白糖","quantity":"1","unit":"小勺"}]',
 '[{"name":"炒锅"}]',
 '[{"content":"鸡蛋打散加一小撮盐；番茄去蒂切滚刀块。"},{"content":"热锅倒油，倒入蛋液，边缘凝固后翻散盛出。"},{"content":"锅内留底油，下番茄炒出汁，加白糖和盐。"},{"content":"倒回鸡蛋翻炒均匀，撒葱花出锅。"}]',
 @demo_member, @fid),
('红烧肉', '/demo/dish-braised-pork.svg', 'OTHER', 'HARD', 'SAVORY', '小火慢炖，肥而不腻，配米饭一绝。',
 '[{"name":"五花肉","quantity":"800","unit":"克"},{"name":"冰糖","quantity":"30","unit":"克"},{"name":"生抽","quantity":"2","unit":"勺"},{"name":"老抽","quantity":"1","unit":"勺"},{"name":"姜片","quantity":"4","unit":"片"},{"name":"八角","quantity":"2","unit":"个"}]',
 '[{"name":"砂锅"}]',
 '[{"content":"五花肉切麻将块，冷水下锅焯水，撇去浮沫捞出。"},{"content":"锅中少油下冰糖，小火炒出糖色，下肉块翻匀上色。"},{"content":"加姜片、八角、生抽老抽，加热水没过肉。"},{"content":"小火炖 60 分钟，最后大火收汁。"}]',
 @demo_owner, @fid),
('凉拌黄瓜', '/demo/dish-cucumber.svg', 'OTHER', 'COLD', 'LIGHT', '清脆爽口，夏天餐桌的常客。',
 '[{"name":"黄瓜","quantity":"2","unit":"根"},{"name":"大蒜","quantity":"3","unit":"瓣"},{"name":"香醋","quantity":"2","unit":"勺"},{"name":"生抽","quantity":"1","unit":"勺"},{"name":"香油","quantity":"半","unit":"勺"}]',
 '[{"name":"拌菜盆"}]',
 '[{"content":"黄瓜洗净，用刀背拍裂后切段；大蒜切末。"},{"content":"加盐抓匀，静置 5 分钟杀出水分，倒掉多余的水。"},{"content":"加入醋、生抽、香油和蒜末拌匀，冷藏 10 分钟更爽脆。"}]',
 @demo_member, @fid),
('葱油拌面', '/demo/dish-noodles.svg', 'OTHER', 'STAPLE', 'SAVORY', '一勺葱油，一碗好面。',
 '[{"name":"面条","quantity":"200","unit":"克"},{"name":"小葱","quantity":"6","unit":"根"},{"name":"生抽","quantity":"2","unit":"勺"},{"name":"老抽","quantity":"半","unit":"勺"},{"name":"白糖","quantity":"1","unit":"小勺"}]',
 '[{"name":"煮锅"}]',
 '[{"content":"小葱切段，葱白葱绿分开。"},{"content":"冷油下葱白，小火慢炸至微黄，再下葱绿炸香，捞出葱段留油。"},{"content":"葱油中加生抽、老抽、白糖，小火煮开关火。"},{"content":"面条煮熟过一遍凉水，淋上葱油酱汁拌匀。"}]',
 @demo_owner, @fid),
('皮蛋瘦肉粥', '/demo/dish-congee.svg', 'YUE', 'PORRIDGE', 'SAVORY', '广式早餐的经典，米粒开花才够绵。',
 '[{"name":"大米","quantity":"1","unit":"杯"},{"name":"皮蛋","quantity":"1","unit":"个"},{"name":"猪里脊","quantity":"100","unit":"克"},{"name":"姜丝","quantity":"少许","unit":""},{"name":"食盐","quantity":"适量","unit":""}]',
 '[{"name":"砂锅"}]',
 '[{"content":"大米洗净，加少许油和盐拌匀，浸泡 30 分钟。"},{"content":"里脊切丝用少许盐抓匀；皮蛋切小块。"},{"content":"锅中加足量水烧开，下米转小火熬 40 分钟至米粒开花。"},{"content":"下肉丝、皮蛋和姜丝再煮 5 分钟，加盐调味，滴几滴香油。"}]',
 @demo_member, @fid),
('芒果班戟', '/demo/dish-mango-crepe.svg', 'OTHER', 'DESSERT', 'SWEET_SOUR', '薄皮裹着奶油和芒果，一勺挖下去很满足。',
 '[{"name":"低筋面粉","quantity":"60","unit":"克"},{"name":"牛奶","quantity":"150","unit":"毫升"},{"name":"鸡蛋","quantity":"1","unit":"个"},{"name":"芒果","quantity":"1","unit":"个"},{"name":"淡奶油","quantity":"100","unit":"克"},{"name":"白糖","quantity":"20","unit":"克"}]',
 '[{"name":"平底锅"}]',
 '[{"content":"面粉、牛奶、鸡蛋混合过筛，静置 20 分钟。"},{"content":"平底锅小火摊成薄饼皮，晾凉备用。"},{"content":"淡奶油加糖打发至硬挺；芒果切条。"},{"content":"饼皮上放奶油和芒果条，四边折起包成方块，冷藏后食用。"}]',
 @demo_child, @fid);

-- ------------------------------------------------------------
-- 67. 演示家庭书架（V10.30）
--     书架是「未登录访客可读」的模块之一（`/library/list` 在 GET 白名单里，
--     LibraryService.page 对游客只回 `visibility='PUBLIC'` 的书），但演示家庭原本一本书都没有，
--     游客点进「书架」只见「暂无公开图书」。此处种 2 个分类 + 4 本公开电子书。
--     电子书与封面由 scripts/gen-demo-books.py 生成，file_url / cover_url 指向前端静态目录
--     /demo/books/（随 frontend/dist 一起部署；不走 /files/ 故无需 FileAccessMapper 反查登记，
--     与演示照片同一口径）。
-- ------------------------------------------------------------
INSERT INTO `content_book_category` (`name`, `parent_id`, `family_id`, `sort_order`) VALUES
('家庭藏书', 0, @fid, 1),
('给孩子的书', 0, @fid, 2);
SET @cat_family = (SELECT `id` FROM `content_book_category` WHERE `family_id` = @fid AND `name` = '家庭藏书' LIMIT 1);
SET @cat_kids   = (SELECT `id` FROM `content_book_category` WHERE `family_id` = @fid AND `name` = '给孩子的书' LIMIT 1);

INSERT INTO `content_book` (`title`, `author`, `description`, `cover_url`, `file_url`, `file_format`, `file_size`, `category`, `tags`, `status`, `visibility`, `uploader_id`, `family_id`, `view_count`) VALUES
('家常食记', '演示家庭 · 厨房', '三顿家常饭的随手记录：番茄炒蛋、红烧肉、皮蛋瘦肉粥。',
 '/demo/books/cover-home-kitchen.svg', '/demo/books/home-kitchen.epub', 'EPUB', 4184, '家庭藏书', '美食,家常,记录', 'PUBLISHED', 'PUBLIC', @demo_member, @fid, 12),
('周末去哪儿', '演示家庭 · 生活', '三次短途出游的随笔：海边的黄昏、林间的小路、湖边看星星。',
 '/demo/books/cover-weekend-escape.svg', '/demo/books/weekend-escape.epub', 'EPUB', 3951, '家庭藏书', '出游,随笔', 'PUBLISHED', 'PUBLIC', @demo_owner, @fid, 9),
('给小宝的睡前故事', '演示家庭 · 儿童', '两个讲给孩子的短故事：小熊与月亮、会发光的小石头。',
 '/demo/books/cover-bedtime-stories.svg', '/demo/books/bedtime-stories.txt', 'TXT', 830, '给孩子的书', '睡前,故事', 'PUBLISHED', 'PUBLIC', @demo_child, @fid, 7),
('四季风景 · 摄影手记', '演示家庭 · 相册', '跟着相册里的四季走一遍：春樱、夏湖、秋叶、冬雪。',
 '/demo/books/cover-seasons-notes.svg', '/demo/books/seasons-notes.txt', 'TXT', 882, '家庭藏书', '摄影,四季', 'PUBLISHED', 'PUBLIC', @demo_owner, @fid, 5);

INSERT INTO `content_book_category_rel` (`book_id`, `category_id`)
SELECT b.`id`, d.`cat_id` FROM (
            SELECT '/demo/books/home-kitchen.epub'   AS url, @cat_family AS cat_id
  UNION ALL SELECT '/demo/books/weekend-escape.epub', @cat_family
  UNION ALL SELECT '/demo/books/seasons-notes.txt',   @cat_family
  UNION ALL SELECT '/demo/books/bedtime-stories.txt', @cat_kids
) d
JOIN `content_book` b ON b.`file_url` = d.`url` AND b.`family_id` = @fid AND b.`deleted` = 0;

-- ------------------------------------------------------------
-- 68. 家庭记账账户（V10.78）
--     现金/银行卡/支付宝/微信/信用卡等，一个家庭多本账户。
--     余额不落库，按「期初 + 收入 − 支出 − 转出 + 转入」实时算（前后端同一口径，
--     前端 utils/bookLedger.js 有单测）。历史记账记录 account_id 为 NULL = 未归属账户，
--     不迁移、不重算，只提示。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_book_account`;
CREATE TABLE `family_book_account` (
  `id`              BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`       BIGINT        NOT NULL COMMENT '所属家庭ID',
  `name`            VARCHAR(50)   NOT NULL COMMENT '账户名称(如 招行工资卡/支付宝/现金)',
  `account_type`    VARCHAR(20)   NOT NULL DEFAULT 'BANK' COMMENT '类型: CASH现金/BANK银行卡/ALIPAY支付宝/WECHAT微信/CREDIT信用卡/OTHER其他',
  `institution`     VARCHAR(60)   DEFAULT NULL COMMENT '开户行/平台(选填)',
  `card_tail`       VARCHAR(10)   DEFAULT NULL COMMENT '卡号后四位(只存尾号,选填)',
  `initial_balance` DECIMAL(14,2) NOT NULL DEFAULT 0 COMMENT '期初余额(元,启用该账户时的余额,信用卡可为负)',
  `sort_order`      INT           NOT NULL DEFAULT 0 COMMENT '排序(小的在前)',
  `note`            VARCHAR(200)  DEFAULT NULL COMMENT '备注',
  `created_by`      BIGINT        NOT NULL COMMENT '创建人ID',
  `deleted`         TINYINT       NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0正常/1已删除',
  `created_at`      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_family` (`family_id`, `deleted`, `sort_order`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭记账账户(现金/银行卡/支付平台)';

-- ------------------------------------------------------------
-- 69. 家庭理财持仓（V10.80）
--     存款/大额存单/国债/银行理财/基金/保险等，一个家庭多条持仓。
--     本金不计支出（现金流 vs 资产分开）：只有收益进收支，且由用户在赎回时勾选。
--     到期状态不定时任务：到期日已过而 status 仍为 HOLDING 时，前端派生「已到期·待赎回」。
--     已入账防重复：invest/redeem/interest_record_id 指向 family_book_record，
--     命中即拒绝重复记账；interest_booked 记录收益是否已进记账本。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_finance_product`;
CREATE TABLE `family_finance_product` (
  `id`                 BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`          BIGINT        NOT NULL COMMENT '所属家庭ID',
  `name`               VARCHAR(100)  NOT NULL COMMENT '产品名称(如 招行3年期大额存单)',
  `product_type`       VARCHAR(30)   NOT NULL DEFAULT 'DEPOSIT' COMMENT '类型: DEPOSIT定期存款/LARGE_DEPOSIT大额存单/BOND国债/BANK_WMP银行理财/FUND基金/INSURANCE保险理财/OTHER其他',
  `institution`        VARCHAR(60)   DEFAULT NULL COMMENT '银行/平台',
  `account_id`         BIGINT        DEFAULT NULL COMMENT '资金出自/回款账户(family_book_account.id,选填)',
  `principal`          DECIMAL(14,2) NOT NULL COMMENT '本金(元)',
  `annual_rate`        DECIMAL(6,4)  DEFAULT NULL COMMENT '年化利率%(空=浮动收益,如基金)',
  `interest_mode`      VARCHAR(20)   NOT NULL DEFAULT 'BY_MONTH' COMMENT '计息: BY_MONTH按月折算/BY_DAY按日折算/COMPOUND复利',
  `day_count`          SMALLINT      NOT NULL DEFAULT 365 COMMENT '计息基准天数(BY_DAY 用): 365/360',
  `term_months`        INT           DEFAULT NULL COMMENT '期限(月,空=活期/不定期)',
  `start_date`         DATE          NOT NULL COMMENT '起息日/买入日',
  `end_date`           DATE          DEFAULT NULL COMMENT '到期日(空=按 term_months 推算/活期)',
  `status`             VARCHAR(20)   NOT NULL DEFAULT 'HOLDING' COMMENT 'HOLDING持有中/MATURED已到期/REDEEMED已赎回/CANCELLED已作废',
  `redeem_date`        DATE          DEFAULT NULL COMMENT '赎回/了结日期',
  `redeem_amount`      DECIMAL(14,2) DEFAULT NULL COMMENT '赎回到账本息合计(元)',
  `actual_interest`    DECIMAL(14,2) DEFAULT NULL COMMENT '已实现收益(元,可负=亏损)',
  `interest_booked`    TINYINT       NOT NULL DEFAULT 0 COMMENT '收益是否已记入记账本: 0未记/1已记',
  `invest_record_id`   BIGINT        DEFAULT NULL COMMENT '购买转出对应的记账明细ID(防重复)',
  `redeem_record_id`   BIGINT        DEFAULT NULL COMMENT '赎回转入对应的记账明细ID(防重复)',
  `interest_record_id` BIGINT        DEFAULT NULL COMMENT '收益收入对应的记账明细ID(防重复)',
  `risk_level`         VARCHAR(10)   DEFAULT NULL COMMENT '风险等级 R1~R5(选填)',
  `note`               VARCHAR(500)  DEFAULT NULL COMMENT '备注',
  `created_by`         BIGINT        NOT NULL COMMENT '创建人ID',
  `deleted`            TINYINT       NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0正常/1已删除',
  `created_at`         DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`         DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_family_status` (`family_id`, `deleted`, `status`, `end_date`),
  KEY `idx_family_created` (`family_id`, `deleted`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭理财持仓(存款/理财/基金/国债等)';

-- ------------------------------------------------------------
-- 70. 家庭记账预算（V10.89）
--     按支出分类设置月度预算，一个分类一条、家庭共享，金额每月复用同一份。
--     当月已花从 family_book_record 实时汇总（不落库），剩余/超支由「预算 − 支出」派生。
--     同一家庭同一分类只允许一条有效预算：逻辑删列存在，故不加唯一索引，由服务层校验。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_book_budget`;
CREATE TABLE `family_book_budget` (
  `id`         BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`  BIGINT        NOT NULL COMMENT '所属家庭ID',
  `category`   VARCHAR(30)   NOT NULL COMMENT '支出分类(与记账分类同名)',
  `amount`     DECIMAL(10,2) NOT NULL COMMENT '每月预算金额(元)',
  `note`       VARCHAR(200)  DEFAULT NULL COMMENT '备注',
  `created_by` BIGINT        NOT NULL COMMENT '创建人ID',
  `deleted`    TINYINT       NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0正常/1已删除',
  `created_at` DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_family` (`family_id`, `deleted`, `category`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭记账预算(按支出分类的月度预算)';

-- ------------------------------------------------------------
-- 71. 法定节假日与调休（V10.93 日程提醒重构阶段A）
--     全局数据(不区分家庭):一行一天,type=HOLIDAY 放假 / WORKDAY 补班。
--     按年维护:每年国办发布次年通知后补下一年的行;缺年份时日历照常显示
--     农历/节日/节气,只是没有「休/班」角标(优雅降级,不报错)。
--     2026 数据以国办通知为准(gov.cn/zhengce/zhengceku/202511/content_7047091.htm)。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `sys_holiday`;
CREATE TABLE `sys_holiday` (
  `id`           BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `year`         SMALLINT    NOT NULL COMMENT '年份',
  `holiday_date` DATE        NOT NULL COMMENT '日期',
  `name`         VARCHAR(50) NOT NULL COMMENT '名称(如 国庆节、春节补班)',
  `type`         VARCHAR(20) NOT NULL COMMENT 'HOLIDAY 放假 / WORKDAY 补班',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_date` (`holiday_date`),
  KEY `idx_year` (`year`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='法定节假日与调休(全局,按年维护)';

INSERT INTO `sys_holiday` (`year`, `holiday_date`, `name`, `type`) VALUES
('2026', '2026-01-01', '元旦', 'HOLIDAY'),
('2026', '2026-01-02', '元旦', 'HOLIDAY'),
('2026', '2026-01-03', '元旦', 'HOLIDAY'),
('2026', '2026-01-04', '元旦', 'WORKDAY'),
('2026', '2026-02-14', '春节', 'WORKDAY'),
('2026', '2026-02-15', '春节', 'HOLIDAY'),
('2026', '2026-02-16', '春节', 'HOLIDAY'),
('2026', '2026-02-17', '春节', 'HOLIDAY'),
('2026', '2026-02-18', '春节', 'HOLIDAY'),
('2026', '2026-02-19', '春节', 'HOLIDAY'),
('2026', '2026-02-20', '春节', 'HOLIDAY'),
('2026', '2026-02-21', '春节', 'HOLIDAY'),
('2026', '2026-02-22', '春节', 'HOLIDAY'),
('2026', '2026-02-23', '春节', 'HOLIDAY'),
('2026', '2026-02-28', '春节', 'WORKDAY'),
('2026', '2026-04-04', '清明节', 'HOLIDAY'),
('2026', '2026-04-05', '清明节', 'HOLIDAY'),
('2026', '2026-04-06', '清明节', 'HOLIDAY'),
('2026', '2026-05-01', '劳动节', 'HOLIDAY'),
('2026', '2026-05-02', '劳动节', 'HOLIDAY'),
('2026', '2026-05-03', '劳动节', 'HOLIDAY'),
('2026', '2026-05-04', '劳动节', 'HOLIDAY'),
('2026', '2026-05-05', '劳动节', 'HOLIDAY'),
('2026', '2026-05-09', '劳动节', 'WORKDAY'),
('2026', '2026-06-19', '端午节', 'HOLIDAY'),
('2026', '2026-06-20', '端午节', 'HOLIDAY'),
('2026', '2026-06-21', '端午节', 'HOLIDAY'),
('2026', '2026-09-20', '国庆节', 'WORKDAY'),
('2026', '2026-09-25', '中秋节', 'HOLIDAY'),
('2026', '2026-09-26', '中秋节', 'HOLIDAY'),
('2026', '2026-09-27', '中秋节', 'HOLIDAY'),
('2026', '2026-10-01', '国庆节', 'HOLIDAY'),
('2026', '2026-10-02', '国庆节', 'HOLIDAY'),
('2026', '2026-10-03', '国庆节', 'HOLIDAY'),
('2026', '2026-10-04', '国庆节', 'HOLIDAY'),
('2026', '2026-10-05', '国庆节', 'HOLIDAY'),
('2026', '2026-10-06', '国庆节', 'HOLIDAY'),
('2026', '2026-10-07', '国庆节', 'HOLIDAY'),
('2026', '2026-10-10', '国庆节', 'WORKDAY');

-- 日历用的字典组:休/班角标文案
INSERT INTO `sys_dict_item` (`dict_group`, `dict_value`, `meaning`) VALUES
('holiday_type', 'HOLIDAY', '放假'),
('holiday_type', 'WORKDAY', '补班');

-- ------------------------------------------------------------
-- 72. 家庭记账周期模板（V10.98 记账本进阶）
--     按周期（每日/每周/每月/每年）自动生成普通记账流水：房租、工资、定投等固定收支。
--     生成出来的就是 family_book_record 里的普通记录，统计/总账/预算对比全部沿用既有口径，
--     不改记账明细结构；模板本身只管「什么时候再生成一笔」。
--     last_generated_date = 已生成到哪一天（判定幂等的唯一依据，生成前用条件更新抢占）；
--     首次生成从 start_date 起算，停机补跑最多回溯 90 天；月度 31 号在短月取月末，
--     每年 2/29 在平年取 2/28（与贷款期次同一口径思路，纯函数见 common/BookRecurringSchedule）。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_book_recurring`;
CREATE TABLE `family_book_recurring` (
  `id`                  BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`           BIGINT        NOT NULL COMMENT '所属家庭ID',
  `type`                VARCHAR(20)   NOT NULL DEFAULT 'EXPENSE' COMMENT '类型: EXPENSE支出/INCOME收入',
  `amount`              DECIMAL(10,2) NOT NULL COMMENT '每次金额(元)',
  `category`            VARCHAR(30)   NOT NULL DEFAULT '其他' COMMENT '分类(与记账明细同名)',
  `account_id`          BIGINT        DEFAULT NULL COMMENT '账户ID(可空=不挂账户)',
  `remark`              VARCHAR(200)  DEFAULT NULL COMMENT '备注',
  `period_type`         VARCHAR(20)   NOT NULL DEFAULT 'MONTHLY' COMMENT '周期: DAILY每日/WEEKLY每周/MONTHLY每月/YEARLY每年',
  `start_date`          DATE          NOT NULL COMMENT '起始日期(同时是周期锚点:每周看星期、每月看日号、每年看月日)',
  `end_date`            DATE          DEFAULT NULL COMMENT '结束日期(含当天,可空=长期有效)',
  `enabled`             TINYINT       NOT NULL DEFAULT 1 COMMENT '是否启用: 1启用/0暂停',
  `last_generated_date` DATE          DEFAULT NULL COMMENT '已生成到哪一天(空=从未生成)',
  `created_by`          BIGINT        NOT NULL COMMENT '创建人ID',
  `deleted`             TINYINT       NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0正常/1已删除',
  `created_at`          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_scan` (`enabled`, `deleted`, `last_generated_date`),
  KEY `idx_family` (`family_id`, `deleted`, `start_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭记账周期模板(自动生成固定收支)';

-- ------------------------------------------------------------
-- 73. 家庭记账本权限（V10.99 账本细粒度可见性）
--     家长（OWNER）按成员设置整本账本的可见与读写档位；没有配置行的成员按默认「可记账」，
--     维持历史口径「家庭成员都能读写账本」；家长本人恒为可管理，不能被降级。
--     档位：NONE 不可见 / READ 只读 / WRITE 可记账（改删仅限自己记的）/ MANAGE 可管理。
--     一行一个成员，按 (family_id, user_id) 唯一；改档立即生效（服务端不做缓存）。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_book_permission`;
CREATE TABLE `family_book_permission` (
  `id`         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`  BIGINT      NOT NULL COMMENT '所属家庭ID',
  `user_id`    BIGINT      NOT NULL COMMENT '成员用户ID',
  `perm_level` VARCHAR(20) NOT NULL DEFAULT 'WRITE' COMMENT '账本档位: NONE不可见/READ只读/WRITE可记账/MANAGE可管理',
  `created_by` BIGINT      DEFAULT NULL COMMENT '配置人ID(家长)',
  `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_family_user` (`family_id`, `user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭记账本权限(家长按成员配置账本档位)';

INSERT INTO `sys_dict_item` (`dict_group`, `dict_value`, `meaning`) VALUES
('book_perm_level', 'NONE',   '不可见'),
('book_perm_level', 'READ',   '只读'),
('book_perm_level', 'WRITE',  '可记账'),
('book_perm_level', 'MANAGE', '可管理');

-- 小游戏分类(game_info.category):页面按分类筛选,未知值统一落 OTHER
INSERT INTO `sys_dict_item` (`dict_group`, `dict_value`, `meaning`) VALUES
('game_category', 'ACTION',     '动作'),
('game_category', 'PUZZLE',     '益智'),
('game_category', 'BOARD',      '棋类'),
('game_category', 'CARD',       '纸牌'),
('game_category', 'CASUAL',     '休闲'),
('game_category', 'SIMULATION', '模拟养成'),
('game_category', 'ADVENTURE',  '冒险'),
('game_category', 'RPG',        '角色扮演'),
('game_category', 'STRATEGY',   '策略'),
('game_category', 'ARCADE',     '街机'),
('game_category', 'OTHER',      '其他');

-- ------------------------------------------------------------
-- 74. family_loan_repay 贷款还款记账台账(V11.43 贷款绑定账户)
--     一行 = 「某笔贷款的某一期已记进记账本的支出」,(loan_id, period) 唯一,用于幂等:
--     前端按流水算出已到期期次后调 /loan/repay/sync,后端只补插缺的期次,重复调用不会再记账。
--     amount/principal/interest 是记账当时的快照(贷款改参数或换账户都不回改历史);
--     record_id 指向生成的 family_book_record,仅作追溯(用户删掉那条流水后该期仍算已记,不再自动生成)。
--     不带 deleted 列:台账是系统凭证,只随贷款删除保留(不提供单独删除入口)。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_loan_repay`;
CREATE TABLE `family_loan_repay` (
  `id`         BIGINT         NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`  BIGINT         NOT NULL COMMENT '所属家庭ID',
  `loan_id`    BIGINT         NOT NULL COMMENT '所属贷款ID(family_loan.id)',
  `period`     INT            NOT NULL COMMENT '第 N 期(1 起,与流水期次一致)',
  `due_date`   DATE           NOT NULL COMMENT '本期还款日(按期次从首期还款日递推)',
  `amount`     DECIMAL(12, 2) NOT NULL COMMENT '本期还款额(元,记账当时快照)',
  `principal`  DECIMAL(12, 2) DEFAULT NULL COMMENT '本期本金(元)',
  `interest`   DECIMAL(12, 2) DEFAULT NULL COMMENT '本期利息(元)',
  `account_id` BIGINT         NOT NULL COMMENT '扣款账户ID(family_book_account.id)',
  `record_id`  BIGINT         DEFAULT NULL COMMENT '生成的记账流水ID(family_book_record.id;仅作追溯)',
  `created_at` DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_loan_period` (`loan_id`, `period`),
  KEY `idx_family_account` (`family_id`, `account_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='贷款还款记账台账(按期次幂等生成记账支出)';

-- ------------------------------------------------------------
-- 75. family_game_match 家庭游戏对战(V11.55 聊天室增强 P4)
--     同种子赛(ASYNC_SEED:2048,双方同一 seed 各自打完上报)与实时对战(REALTIME:贪吃蛇,
--     WS game-signal 输入级同步);结算幂等:同一用户重复 finish 不覆盖首报成绩。
--     胜者按双方已报成绩在第二人 finish 时判定;积分走 family_points_rule(game_match_win)。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_game_match`;
CREATE TABLE `family_game_match` (
  `id`         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`  BIGINT      NOT NULL COMMENT '所属家庭ID',
  `game_code`  VARCHAR(32) NOT NULL COMMENT '游戏code(game_2048/game_snake,见 GameConst.H5_GAME_CODES)',
  `mode`       VARCHAR(20) NOT NULL COMMENT '赛制: ASYNC_SEED同种子赛/REALTIME实时对战',
  `seed`       BIGINT      NOT NULL DEFAULT 0 COMMENT '随机种子(ASYNC_SEED/REALTIME 共用,保证双端可重放)',
  `host_id`    BIGINT      NOT NULL COMMENT '发起人ID',
  `guest_id`   BIGINT      DEFAULT NULL COMMENT '对手ID(join 后填)',
  `status`     VARCHAR(20) NOT NULL DEFAULT 'WAITING' COMMENT '状态: WAITING待加入/PLAYING进行中/FINISHED已结束/CANCELLED已取消',
  `host_score` BIGINT      DEFAULT NULL COMMENT '发起人成绩(NULL=未上报)',
  `guest_score` BIGINT     DEFAULT NULL COMMENT '对手成绩(NULL=未上报)',
  `winner_id`  BIGINT      DEFAULT NULL COMMENT '胜者ID(平局为 NULL)',
  `result_json` TEXT       DEFAULT NULL COMMENT '结算明细(JSON,预留)',
  `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted`    TINYINT     NOT NULL DEFAULT 0 COMMENT '软删:0正常 1删除',
  PRIMARY KEY (`id`),
  KEY `idx_family_status` (`family_id`, `deleted`, `status`, `id`),
  KEY `idx_guest` (`guest_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭游戏对战(同种子赛/实时对战)';

-- ------------------------------------------------------------
-- 76. family_game_room / family_game_room_member 家庭「一起玩」房间(V12.8)
--     一位成员发起即开房,2~8 人加入/准备,房主开赛;mode: PK 对抗 / COOP 合作。
--     PK 先完成制(连连看)与高分制(2048/贪吃蛇/俄罗斯方块/纸牌)在服务端结算;
--     COOP(扫雷/数独/连连看)由房主上报完成,不判胜负。
--     实时盘面状态由房主经 WS game-signal 广播,服务端不落盘(房间只存 seed 与成绩)。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_game_room`;
CREATE TABLE `family_game_room` (
  `id`           BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`    BIGINT      NOT NULL COMMENT '所属家庭ID',
  `game_code`    VARCHAR(32) NOT NULL COMMENT '游戏code(见 GameConst.ROOM_GAMES)',
  `mode`         VARCHAR(10) NOT NULL COMMENT '玩法: PK对抗/COOP合作',
  `seed`         BIGINT      NOT NULL DEFAULT 0 COMMENT '随机种子(同盘/同题,保证各端可重放)',
  `host_id`      BIGINT      NOT NULL COMMENT '房主ID',
  `max_players`  INT         NOT NULL DEFAULT 4 COMMENT '人数上限(2~8)',
  `status`       VARCHAR(20) NOT NULL DEFAULT 'WAITING' COMMENT '状态: WAITING待加入/PLAYING进行中/FINISHED已结束/CANCELLED已取消',
  `winner_id`    BIGINT      DEFAULT NULL COMMENT '胜者ID(合作/平局为 NULL)',
  `started_at`   DATETIME    DEFAULT NULL COMMENT '开赛时间',
  `finished_at`  DATETIME    DEFAULT NULL COMMENT '结束时间',
  `created_at`   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted`      TINYINT     NOT NULL DEFAULT 0 COMMENT '软删:0正常 1删除',
  PRIMARY KEY (`id`),
  KEY `idx_family_status` (`family_id`, `deleted`, `status`, `id`),
  KEY `idx_host` (`host_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭游戏房间(一起玩:PK/合作)';

DROP TABLE IF EXISTS `family_game_room_member`;
CREATE TABLE `family_game_room_member` (
  `id`          BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `room_id`     BIGINT      NOT NULL COMMENT '房间ID',
  `family_id`   BIGINT      NOT NULL COMMENT '所属家庭ID(冗余,便于隔离校验)',
  `user_id`     BIGINT      NOT NULL COMMENT '成员ID',
  `role`        VARCHAR(10) NOT NULL DEFAULT 'PLAYER' COMMENT '角色: HOST房主/PLAYER成员',
  `ready`       TINYINT     NOT NULL DEFAULT 0 COMMENT '是否已准备:0否 1是',
  `score`       BIGINT      DEFAULT NULL COMMENT '成绩(NULL=未上报)',
  `finished_at` DATETIME    DEFAULT NULL COMMENT '完成/上报时间(幂等:只在首次上报写入)',
  `created_at`  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '加入时间',
  `updated_at`  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted`     TINYINT     NOT NULL DEFAULT 0 COMMENT '软删:0正常 1已离开',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_room_user_deleted` (`room_id`, `user_id`, `deleted`),
  KEY `idx_room` (`room_id`, `deleted`, `id`),
  KEY `idx_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭游戏房间成员(准备/成绩/完成时间)';

-- ------------------------------------------------------------
-- 77. sys_user_pref 用户界面偏好(V12.13):首页布局这类「跟人走」的前端偏好上云,
--     换设备/清缓存/重装 App 后登录即恢复自己的布局。pref_key 是点分小写键
--     (home.layout.v3 光尘仪表盘 / home.warm.v3 暖居首页),pref_value 是不透明 JSON 文本,
--     服务端不解析结构,键里带版本号即完成布局语义升级。
--     刻意不带 family_id:布局是人的习惯,换家庭也该跟着人走;
--     不做逻辑删除:恢复默认是覆盖写,没有「删了还要留痕」的语义。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `sys_user_pref`;
CREATE TABLE `sys_user_pref` (
  `id`         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`    BIGINT      NOT NULL COMMENT '用户ID',
  `pref_key`   VARCHAR(64) NOT NULL COMMENT '偏好键(点分小写,键里带布局版本号)',
  `pref_value` TEXT        NOT NULL COMMENT '偏好值(JSON 文本,原样存取)',
  `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_key` (`user_id`, `pref_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户界面偏好(跨设备同步)';

-- ------------------------------------------------------------
-- 78. family_circle 亲友圈(V12.18):家庭之间「可以被分享 / 可以分享给」的关系容器。
--     入圈不共享任何内容:圈只是分享时的可选受众,内容默认仍仅本家庭可见。
--     公婆圈与岳父母圈默认互不相通(双圈结构,自家是交汇点)。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_circle`;
CREATE TABLE `family_circle` (
  `id`                BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `name`              VARCHAR(50)  NOT NULL COMMENT '圈名',
  `cover_image`       VARCHAR(500) DEFAULT NULL COMMENT '封面图片URL',
  `owner_family_id`   BIGINT       NOT NULL COMMENT '发起家庭(可改圈名/邀请/移除/解散)',
  `invite_code`       VARCHAR(16)  DEFAULT NULL COMMENT '邀请码',
  `invite_expires_at` DATETIME     DEFAULT NULL COMMENT '邀请码过期时间',
  `max_families`      INT          NOT NULL DEFAULT 6 COMMENT '家庭数上限(含发起家庭)',
  `status`            VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE进行中/CLOSED已解散',
  `created_by`        BIGINT       DEFAULT NULL COMMENT '创建人用户ID',
  `created_at`        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  `deleted`           TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_invite_code` (`invite_code`),
  KEY `idx_owner` (`owner_family_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='亲友圈(家庭关联)';

-- ------------------------------------------------------------
-- 79. family_circle_member 圈内家庭(V12.18):别名只为「同圈其他家庭」可见,
--     不承载成员名单——圈内看不到对方家庭成员与家谱。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_circle_member`;
CREATE TABLE `family_circle_member` (
  `id`                   BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `circle_id`            BIGINT      NOT NULL COMMENT '圈ID',
  `family_id`            BIGINT      NOT NULL COMMENT '家庭ID',
  `alias`                VARCHAR(30) DEFAULT NULL COMMENT '圈内称呼(仅本圈可见)',
  `invited_by_family_id` BIGINT      DEFAULT NULL COMMENT '邀请方家庭ID',
  `joined_at`            DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '加入时间',
  `status`               VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE在圈/LEFT已退出',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_circle_family` (`circle_id`, `family_id`),
  KEY `idx_family` (`family_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='亲友圈-家庭';

-- ------------------------------------------------------------
-- 80. content_audience 内容分享受众(V12.18):分享时把圈展开成逐家庭行。
--     列表命中只多一个等值条件(target_id=当前家庭),分页语义不变;
--     中途入圈的新家庭看不到历史分享;退出/解散圈时按 source_circle_id 批量收回。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `content_audience`;
CREATE TABLE `content_audience` (
  `id`               BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `content_type`     VARCHAR(20) NOT NULL COMMENT '内容类型: photo/album/video/blog/diary/wish/book/anniversary/reminder/game/item',
  `content_id`       BIGINT      NOT NULL COMMENT '内容ID',
  `owner_family_id`  BIGINT      NOT NULL COMMENT '内容所属家庭ID',
  `target_type`      VARCHAR(20) NOT NULL DEFAULT 'FAMILY' COMMENT '接收方类型(仅 FAMILY,圈在写入时已展开)',
  `target_id`        BIGINT      NOT NULL COMMENT '接收家庭ID',
  `source_circle_id` BIGINT      DEFAULT NULL COMMENT '由哪个圈展开(退出/解散时按此批量收回;NULL=单独给某家)',
  `granted_by`       BIGINT      DEFAULT NULL COMMENT '分享人用户ID',
  `created_at`       DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '分享时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_audience` (`content_type`, `content_id`, `target_type`, `target_id`),
  KEY `idx_target` (`target_type`, `target_id`, `content_type`, `content_id`),
  KEY `idx_content` (`content_type`, `content_id`),
  KEY `idx_circle` (`source_circle_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='内容分享受众(展开为逐家庭行)';

-- ------------------------------------------------------------
-- 81. 亲友圈相关字典(V12.18)
-- ------------------------------------------------------------
INSERT INTO `sys_dict_item` (`dict_group`, `dict_value`, `meaning`) VALUES
('circle_status', 'ACTIVE', '正常'),
('circle_status', 'CLOSED', '已解散'),
('circle_member_status', 'ACTIVE', '在圈'),
('circle_member_status', 'LEFT',   '已退出'),
('share_policy', 'SELF_ONLY',  '只能分享自己创建的'),
('share_policy', 'OWNER_ONLY', '家长可分享家庭共有内容'),
('share_policy', 'OFF',        '禁止对外分享');

-- ------------------------------------------------------------
-- 82. family_share_default 家庭默认分享目标(V12.23)
--     「选亲友圈时默认勾选哪些家庭」的家庭级配置;只做预选,发布时仍可逐条取消。
--     目标必须是本家庭当前所在活跃亲友圈里的其他家庭(写入时校验)。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_share_default`;
CREATE TABLE `family_share_default` (
  `id`             BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`      BIGINT   NOT NULL COMMENT '本家庭ID',
  `target_family_id` BIGINT NOT NULL COMMENT '默认分享到的圈内家庭ID',
  `created_by`     BIGINT   DEFAULT NULL COMMENT '设置人用户ID',
  `created_at`     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_family_target` (`family_id`, `target_family_id`),
  KEY `idx_target` (`target_family_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭默认分享目标(亲友圈预选)';

-- ------------------------------------------------------------
-- 83. sys_chat_dm_message 私聊消息(V12.47):成员与成员之间的私信。
--     准入:同家庭,或双方家庭在同一亲友圈(同圈可见成员名单、可私聊);
--     不设 family_id——私聊跟人不跟家庭;read_at 为收件人已读时间(NULL=未读)。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `sys_chat_dm_message`;
CREATE TABLE `sys_chat_dm_message` (
  `id`           BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `sender_id`    BIGINT        NOT NULL COMMENT '发送人ID',
  `recipient_id` BIGINT        NOT NULL COMMENT '收件人ID',
  `content`      VARCHAR(2000) NOT NULL COMMENT '消息内容(文本正文/卡片标题等快照摘要)',
  `msg_type`     VARCHAR(20)   NOT NULL DEFAULT 'TEXT' COMMENT '消息类型: TEXT/IMAGE/LINK/CARD/GAME_INVITE',
  `payload`      TEXT          NULL COMMENT '结构化负载(JSON,≤4KB,按 msg_type 定义;TEXT 为 NULL)',
  `created_at`   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '发送时间',
  `read_at`      DATETIME      DEFAULT NULL COMMENT '收件人已读时间(NULL=未读)',
  PRIMARY KEY (`id`),
  KEY `idx_recipient` (`recipient_id`, `id`),
  KEY `idx_sender` (`sender_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='私聊消息表(同家庭/同亲友圈)';

-- ------------------------------------------------------------
-- 84. family_game_room_round 房间对局成绩(V12.47):「一起玩」房间排行榜。
--     每局每个参战成员一行快照,跨「再来一局」按 round_no 累计;只记本房间,房间取消即止。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_game_room_round`;
CREATE TABLE `family_game_room_round` (
  `id`          BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `room_id`     BIGINT      NOT NULL COMMENT '房间ID',
  `family_id`   BIGINT      NOT NULL COMMENT '所属家庭ID',
  `game_code`   VARCHAR(32) NOT NULL COMMENT '本局游戏code',
  `round_no`    INT         NOT NULL DEFAULT 1 COMMENT '本房间第几局(从 1 递增)',
  `user_id`     BIGINT      NOT NULL COMMENT '成员ID',
  `seat_name`   VARCHAR(50) DEFAULT NULL COMMENT '成员名快照(排行榜展示兜底)',
  `score`       BIGINT      DEFAULT NULL COMMENT '本局成绩(NULL=未计分,如 COOP)',
  `is_winner`   TINYINT     NOT NULL DEFAULT 0 COMMENT '是否本局胜者:0否 1是',
  `created_at`  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '结算时间',
  PRIMARY KEY (`id`),
  KEY `idx_room_round` (`room_id`, `round_no`),
  KEY `idx_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='房间对局成绩(一起玩排行榜)';

-- ------------------------------------------------------------
-- 85. sys_backup_job 备份与迁移任务(V12.54):站内备份/迁移的执行记录。
--     目录与文件是事实,本表只记状态与统计;status=PURGED 表示文件已清理但保留审计。
--     scope=INSTANCE 为全实例(OPS),scope=FAMILY 为单家庭导出(家长)。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `sys_backup_job`;
CREATE TABLE `sys_backup_job` (
  `id`              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `kind`            VARCHAR(20)  NOT NULL COMMENT '类型:BASIC基础/CONTENT内容/FULL全量/MIGRATION迁移包/POLICY策略备份',
  `scope`           VARCHAR(20)  NOT NULL DEFAULT 'INSTANCE' COMMENT '范围:INSTANCE全实例/FAMILY单家庭',
  `trigger_type`    VARCHAR(20)  NOT NULL DEFAULT 'MANUAL' COMMENT '触发:MANUAL手动/SCHEDULED定时',
  `status`          VARCHAR(20)  NOT NULL DEFAULT 'RUNNING' COMMENT '状态:RUNNING执行中/SUCCESS成功/FAILED失败/PURGED已清理',
  `family_id`       BIGINT       DEFAULT NULL COMMENT '家庭导出时的家庭ID(全实例为NULL)',
  `policy_id`       BIGINT       DEFAULT NULL COMMENT '来源备份策略ID(手动固定类型为NULL)',
  `modules`         VARCHAR(255) DEFAULT NULL COMMENT '策略备份勾选的模块码(逗号分隔)',
  `operator_id`     BIGINT       DEFAULT NULL COMMENT '发起人用户ID(定时任务为NULL)',
  `dir_name`        VARCHAR(120) NOT NULL COMMENT '备份目录名(位于备份根目录下)',
  `size_bytes`      BIGINT       NOT NULL DEFAULT 0 COMMENT '快照逻辑字节(含增量硬链接)',
  `db_bytes`        BIGINT       NOT NULL DEFAULT 0 COMMENT '数据库转储字节',
  `file_count`      INT          NOT NULL DEFAULT 0 COMMENT '文件数量',
  `db_row_count`    BIGINT       NOT NULL DEFAULT 0 COMMENT '数据库行数合计',
  `duration_ms`     BIGINT       NOT NULL DEFAULT 0 COMMENT '耗时毫秒',
  `message`         VARCHAR(1000) DEFAULT NULL COMMENT '失败原因或摘要',
  `manifest_sha256` CHAR(64)     DEFAULT NULL COMMENT 'meta.json 的 SHA-256(完整性校验用)',
  `started_at`      DATETIME     NOT NULL COMMENT '开始时间',
  `finished_at`     DATETIME     DEFAULT NULL COMMENT '结束时间',
  `purged_at`       DATETIME     DEFAULT NULL COMMENT '备份文件清理时间',
  `created_at`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_kind_status` (`kind`, `status`),
  KEY `idx_scope_family` (`scope`, `family_id`, `created_at`),
  KEY `idx_policy` (`policy_id`, `started_at`),
  KEY `idx_created` (`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='备份与迁移任务记录';

-- ------------------------------------------------------------
-- 85a. sys_backup_policy 备份策略(V14.51):一条策略 = 模块 + 周期 + 保留天数 + 启停。
--     模块码见 BackupModule;保留天数 NULL 表示不自动清理;执行记录仍落 sys_backup_job。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `sys_backup_policy`;
CREATE TABLE `sys_backup_policy` (
  `id`              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `name`            VARCHAR(60)  NOT NULL COMMENT '策略名称',
  `modules`         VARCHAR(255) NOT NULL COMMENT '备份模块码,逗号分隔(见 BackupModule)',
  `schedule_type`   VARCHAR(10)  NOT NULL DEFAULT 'DAILY' COMMENT '周期:DAILY每天/WEEKLY每周/MONTHLY每月',
  `schedule_time`   VARCHAR(5)   NOT NULL DEFAULT '03:30' COMMENT '执行时间 HH:mm',
  `schedule_day`    TINYINT      DEFAULT NULL COMMENT '每周1-7(周一=1)或每月1-28,每天为NULL',
  `retention_days`  INT          DEFAULT NULL COMMENT '保留天数,NULL=不自动清理',
  `enabled`         TINYINT      NOT NULL DEFAULT 1 COMMENT '是否启用:0否 1是',
  `created_by`      BIGINT       DEFAULT NULL COMMENT '创建人用户ID',
  `created_at`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_enabled` (`enabled`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='备份策略';

-- 默认策略:每天 03:30 备份全部模块与上传文件,保留 7 天;运维可在列表里调整
INSERT INTO `sys_backup_policy` (`name`, `modules`, `schedule_type`, `schedule_time`, `schedule_day`, `retention_days`, `enabled`)
VALUES ('每日全量备份',
        'MEMBER,LIFE,SCHEDULE,BOOK,CONTENT,CHAT,HEALTH,GAME,REPORT,CONFIG,FILES',
        'DAILY', '03:30', NULL, 7, 1);

-- ------------------------------------------------------------
-- 86. 健康数据(V12.88):家庭成员睡眠与体征(设计见 docs/设计想法/功能/健康数据接入-计划.md)
--     family_health_sleep / family_health_sleep_stage 是服务端从上报区间聚合出的派生数据,
--     重算即整窗替换,故不设 deleted 逻辑删列(物理删一律走 Mapper XML,禁 MP deleteById)。
--     sys_health_token 是账号级上报令牌(不属家庭内容),family_id 只作签发时快照。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_health_sleep`;
CREATE TABLE `family_health_sleep` (
  `id`           BIGINT      NOT NULL AUTO_INCREMENT,
  `family_id`    BIGINT      NOT NULL COMMENT '所属家庭',
  `user_id`      BIGINT      NOT NULL COMMENT '成员',
  `sleep_date`   DATE        NOT NULL COMMENT '入睡日(凌晨入睡归前一天)',
  `kind`         VARCHAR(10) NOT NULL DEFAULT 'NIGHT' COMMENT 'NIGHT夜睡/NAP小睡',
  `start_time`   DATETIME    NOT NULL COMMENT '入睡时刻',
  `end_time`     DATETIME    NOT NULL COMMENT '醒来时刻',
  `total_min`    INT         NOT NULL COMMENT '在床总时长(含中途清醒)',
  `deep_min`     INT         DEFAULT NULL COMMENT '深睡分钟',
  `light_min`    INT         DEFAULT NULL COMMENT '浅睡分钟',
  `rem_min`      INT         DEFAULT NULL COMMENT 'REM 分钟',
  `awake_min`    INT         DEFAULT NULL COMMENT '清醒分钟',
  `stage_level`  VARCHAR(10) NOT NULL DEFAULT 'NONE' COMMENT 'NONE仅起止/SUMMARY含清醒/FULL含深浅REM',
  `source`       VARCHAR(20) NOT NULL COMMENT 'GARMIN/HUAWEI/APPLE/XIAOMI/OPPO/SAMSUNG/OTHER',
  `source_app`   VARCHAR(120) NOT NULL COMMENT '来源 App(Health Connect 包名 / 快捷指令固定 APPLE_HEALTH)',
  `provider`     VARCHAR(20) NOT NULL COMMENT 'SHORTCUT/HEALTH_CONNECT/IOS_NATIVE',
  `computed_at`  DATETIME    NOT NULL COMMENT '本次聚合时间',
  `created_at`   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at`   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_src_start` (`user_id`, `source_app`, `start_time`),
  KEY `idx_family_date` (`family_id`, `sleep_date`),
  KEY `idx_user_date` (`user_id`, `sleep_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭成员睡眠会话(派生数据)';

DROP TABLE IF EXISTS `family_health_sleep_stage`;
CREATE TABLE `family_health_sleep_stage` (
  `id`           BIGINT      NOT NULL AUTO_INCREMENT,
  `family_id`    BIGINT      NOT NULL,
  `user_id`      BIGINT      NOT NULL,
  `sleep_id`     BIGINT      NOT NULL COMMENT '指向 family_health_sleep.id(派生数据,重算时物理删)',
  `stage`        VARCHAR(10) NOT NULL COMMENT 'AWAKE/LIGHT/DEEP/REM/INBED/UNKNOWN',
  `start_time`   DATETIME    NOT NULL,
  `end_time`     DATETIME    NOT NULL,
  `duration_min` INT         NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_sleep` (`sleep_id`),
  KEY `idx_user_time` (`user_id`, `start_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='睡眠分段区间';

DROP TABLE IF EXISTS `family_health_sample`;
CREATE TABLE `family_health_sample` (
  `id`           BIGINT        NOT NULL AUTO_INCREMENT,
  `family_id`    BIGINT        NOT NULL,
  `user_id`      BIGINT        NOT NULL,
  `metric`       VARCHAR(40)   NOT NULL COMMENT '指标码,见 HealthMetric',
  `period`       VARCHAR(10)   NOT NULL COMMENT 'POINT单点或小时聚合/DAY日聚合',
  `start_time`   DATETIME      NOT NULL COMMENT 'POINT=区段起点;DAY=当日 00:00',
  `end_time`     DATETIME      DEFAULT NULL COMMENT 'POINT=区段终点;DAY 为空',
  `value_num`    DECIMAL(10,2) NOT NULL COMMENT '值(心率取平均)',
  `value_min`    DECIMAL(10,2) DEFAULT NULL COMMENT '小时聚合最小值',
  `value_max`    DECIMAL(10,2) DEFAULT NULL COMMENT '小时聚合最大值',
  `sample_count` INT           DEFAULT NULL COMMENT '聚合内样本数',
  `unit`         VARCHAR(16)   NOT NULL COMMENT '冗余单位,便于导出可读',
  `source`       VARCHAR(20)   NOT NULL,
  `source_app`   VARCHAR(120)  NOT NULL,
  `provider`     VARCHAR(20)   NOT NULL,
  `created_at`   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_metric_start` (`user_id`, `metric`, `start_time`, `source_app`),
  KEY `idx_family_metric_time` (`family_id`, `metric`, `start_time`),
  KEY `idx_user_metric_time` (`user_id`, `metric`, `start_time`),
  KEY `idx_period_start` (`period`, `start_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭成员健康样本(日聚合/小时聚合)';

DROP TABLE IF EXISTS `family_health_workout`;
CREATE TABLE `family_health_workout` (
  `id`           BIGINT       NOT NULL AUTO_INCREMENT,
  `family_id`    BIGINT       NOT NULL,
  `user_id`      BIGINT       NOT NULL,
  `workout_type` VARCHAR(30)  NOT NULL COMMENT 'WALKING/RUNNING/CYCLING/HIKING/SWIMMING/BADMINTON/BASKETBALL/FOOTBALL/STRENGTH/YOGA/CARDIO/MIND_BODY/OTHER',
  `start_time`   DATETIME     NOT NULL,
  `end_time`     DATETIME     NOT NULL,
  `duration_min` INT          NOT NULL COMMENT '时长(分钟),取上报值或起止推算',
  `distance_km`  DECIMAL(8,2) DEFAULT NULL COMMENT '距离(徒步/骑行/游泳有,力量训练没有)',
  `energy_kcal`  DECIMAL(8,1) DEFAULT NULL COMMENT '活动消耗',
  `avg_hr`       DECIMAL(5,1) DEFAULT NULL COMMENT '平均心率',
  `source`       VARCHAR(20)  NOT NULL,
  `source_app`   VARCHAR(120) NOT NULL,
  `provider`     VARCHAR(20)  NOT NULL,
  `created_at`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_app_start` (`user_id`, `source_app`, `start_time`),
  KEY `idx_user_time` (`user_id`, `start_time`),
  KEY `idx_family_time` (`family_id`, `start_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭成员训练记录(一次训练一行)';

DROP TABLE IF EXISTS `family_health_view_log`;
CREATE TABLE `family_health_view_log` (
  `id`             BIGINT      NOT NULL AUTO_INCREMENT,
  `family_id`      BIGINT      NOT NULL,
  `viewer_id`      BIGINT      DEFAULT NULL COMMENT '查看者;分享链接匿名访问为 NULL',
  `target_user_id` BIGINT      NOT NULL COMMENT '被查看的成员',
  `scope`          VARCHAR(20) NOT NULL COMMENT 'SLEEP/OVERVIEW/METRIC/SUMMARY/EXPORT/SHARE',
  `metric`         VARCHAR(40) DEFAULT NULL COMMENT 'scope=METRIC 时的指标码',
  `from_date`      DATE        DEFAULT NULL COMMENT '查询区间起(排障/纠纷时定位范围用)',
  `to_date`        DATE        DEFAULT NULL,
  `viewer_ip`      VARCHAR(45) DEFAULT NULL COMMENT 'IPv4/IPv6',
  `created_at`     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_target_time` (`target_user_id`, `created_at`),
  KEY `idx_family_time` (`family_id`, `created_at`),
  KEY `idx_viewer_time` (`viewer_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='健康数据查看审计(90 天保留)';

DROP TABLE IF EXISTS `family_health_share`;
CREATE TABLE `family_health_share` (
  `id`                BIGINT       NOT NULL AUTO_INCREMENT,
  `family_id`         BIGINT       DEFAULT NULL COMMENT '生成时快照',
  `owner_user_id`     BIGINT       NOT NULL COMMENT '数据本人(报表归属)',
  `token`             VARCHAR(32)  NOT NULL COMMENT '分享令牌(32 位随机串,持有即可查看)',
  `cards`             VARCHAR(255) NOT NULL COMMENT 'JSON 数组:本报告包含的卡片 id',
  `snapshot`          MEDIUMTEXT   NOT NULL COMMENT '冻结的报表数据(JSON);删除或到期后不可恢复',
  `include_sensitive` TINYINT      NOT NULL DEFAULT 0 COMMENT '是否包含敏感指标(月经类)',
  `anchor_date`       DATE         DEFAULT NULL COMMENT '报表锚定日期(默认最近一天)',
  `expire_at`         DATETIME     NOT NULL COMMENT '到期即删(默认生成后 7 天)',
  `view_count`        INT          NOT NULL DEFAULT 0,
  `last_viewed_at`    DATETIME     DEFAULT NULL,
  `created_at`        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_token` (`token`),
  KEY `idx_owner` (`owner_user_id`),
  KEY `idx_expire` (`expire_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='健康报表临时分享(快照,7 天自动删除)';

DROP TABLE IF EXISTS `sys_health_token`;
CREATE TABLE `sys_health_token` (
  `id`             BIGINT       NOT NULL AUTO_INCREMENT,
  `user_id`        BIGINT       NOT NULL,
  `family_id`      BIGINT       DEFAULT NULL COMMENT '签发时快照;家庭变更后按成员实时解析',
  `name`           VARCHAR(50)  NOT NULL COMMENT '设备名,如「iPhone 快捷指令」',
  `token_hash`     CHAR(64)     NOT NULL COMMENT 'SHA-256(明文只在生成时返回一次)',
  `token_prefix`   VARCHAR(16)  NOT NULL COMMENT '前 8 位,列表展示用',
  `last_used_at`   DATETIME     DEFAULT NULL,
  `last_ingest_at` DATETIME     DEFAULT NULL,
  `revoked`        TINYINT      NOT NULL DEFAULT 0,
  `created_at`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_hash` (`token_hash`),
  KEY `idx_user` (`user_id`, `revoked`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='健康数据上报令牌';

-- ------------------------------------------------------------
-- 87. 健康指标字典(V12.88;V13.26 起健康数据本人独占,不再有跨成员查看权限)
--     读侧只允许本人:他人要看得由本人生成临时分享链接(快照,7 天自动删除)。
--     MENSTRUAL_FLOW(月经流量)属敏感组:默认不采,成员在设置页自开后仅本人可见,
--     分享时是否包含由本人逐次决定。
-- ------------------------------------------------------------
INSERT INTO `sys_dict_item` (`dict_group`, `dict_value`, `meaning`) VALUES
('health_metric', 'SLEEP',           '睡眠'),
('health_metric', 'STEPS',           '步数'),
('health_metric', 'DISTANCE',        '步行跑步距离'),
('health_metric', 'ACTIVE_ENERGY',   '活动消耗'),
('health_metric', 'TOTAL_ENERGY',    '总消耗'),
('health_metric', 'FLIGHTS',         '爬楼层数'),
('health_metric', 'EXERCISE_MIN',    '锻炼分钟'),
('health_metric', 'STAND_HOUR',      '站立小时'),
('health_metric', 'STAND_TIME_MIN',                '站立分钟'),
('health_metric', 'MINDFUL_MIN',     '正念分钟'),
('health_metric', 'HEART_RATE',      '心率'),
('health_metric', 'RESTING_HR',      '静息心率'),
('health_metric', 'HEART_RATE_RECOVERY',           '运动后 1 分钟心率恢复'),
('health_metric', 'HRV',             '心率变异性'),
('health_metric', 'SPO2',            '血氧饱和度'),
('health_metric', 'RESP_RATE',       '呼吸频率'),
('health_metric', 'BODY_TEMP',       '体温'),
('health_metric', 'BASAL_TEMP',      '基础体温'),
('health_metric', 'BLOOD_GLUCOSE',   '血糖'),
('health_metric', 'BP_SYSTOLIC',     '收缩压'),
('health_metric', 'BP_DIASTOLIC',    '舒张压'),
('health_metric', 'WEIGHT',          '体重'),
('health_metric', 'BODY_FAT',        '体脂率'),
('health_metric', 'HEIGHT',          '身高'),
('health_metric', 'WAIST',           '腰围'),
('health_metric', 'VO2MAX',          '最大摄氧量'),
('health_metric', 'RUNNING_SPEED',                 '跑步速度'),
('health_metric', 'RUNNING_POWER',                 '跑步功率'),
('health_metric', 'RUNNING_STRIDE_LENGTH',         '跑步步长'),
('health_metric', 'RUNNING_GROUND_CONTACT_TIME',   '跑步触地时间'),
('health_metric', 'RUNNING_VERTICAL_OSCILLATION',  '跑步垂直振幅'),
('health_metric', 'RUNNING_CADENCE',               '跑步步频'),
('health_metric', 'BMI',             '身体质量指数'),
('health_metric', 'WALKING_SPEED',   '步行速度'),
('health_metric', 'WALKING_STEP_LENGTH', '步长'),
('health_metric', 'WALKING_DOUBLE_SUPPORT', '双支撑时间占比'),
('health_metric', 'WALKING_ASYMMETRY', '步行不对称度'),
('health_metric', 'WALKING_STEADINESS', '步行稳定性'),
('health_metric', 'HEADPHONE_AUDIO', '耳机音量'),
('health_metric', 'AMBIENT_AUDIO',   '环境音量'),
('health_metric', 'MENSTRUAL_FLOW',  '月经流量');

-- 训练类型字典(health_workout_type):上报端只传这些码,认不出的一律归 OTHER
INSERT INTO `sys_dict_item` (`dict_group`, `dict_value`, `meaning`) VALUES
('health_workout_type', 'WALKING',   '步行'),
('health_workout_type', 'RUNNING',   '跑步'),
('health_workout_type', 'CYCLING',   '骑行'),
('health_workout_type', 'HIKING',    '徒步'),
('health_workout_type', 'SWIMMING',  '游泳'),
('health_workout_type', 'BADMINTON', '羽毛球'),
('health_workout_type', 'BASKETBALL','篮球'),
('health_workout_type', 'FOOTBALL',  '足球'),
('health_workout_type', 'STRENGTH',  '力量训练'),
('health_workout_type', 'YOGA',      '瑜伽'),
('health_workout_type', 'CARDIO',    '混合有氧'),
('health_workout_type', 'MIND_BODY', '身心训练'),
('health_workout_type', 'OTHER',     '其他运动');

DROP TABLE IF EXISTS `sys_ai_turn`;
CREATE TABLE `sys_ai_turn` (
  id CHAR(36) NOT NULL,
  thread_id CHAR(36) NOT NULL,
  family_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  title VARCHAR(80) NOT NULL,
  prompt TEXT NOT NULL,
  reply MEDIUMTEXT NOT NULL,
  source_image CHAR(36) DEFAULT NULL,
  output_image CHAR(36) DEFAULT NULL,
  status VARCHAR(16) NOT NULL,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  PRIMARY KEY (id),
  KEY idx_ai_thread (family_id,user_id,thread_id,created_at,id),
  KEY idx_ai_recent (family_id,user_id,created_at,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='私人 AI 聊天轮次，删除后仅保留当日额度记录';

DROP TABLE IF EXISTS `sys_ai_conversation`;
CREATE TABLE `sys_ai_conversation` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL,
  `family_id` BIGINT NOT NULL,
  `title` VARCHAR(60) NOT NULL DEFAULT '',
  `turn_key` VARCHAR(36) DEFAULT NULL COMMENT '进行中的请求标识,清空或超时后旧请求不能回写',
  `busy_until` DATETIME DEFAULT NULL,
  `last_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_family` (`user_id`,`family_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='私人助手会话';

DROP TABLE IF EXISTS `sys_ai_message`;
CREATE TABLE `sys_ai_message` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `conversation_id` BIGINT NOT NULL,
  `role` VARCHAR(16) NOT NULL,
  `content` MEDIUMTEXT NOT NULL,
  `payload` MEDIUMTEXT COMMENT '供本人展开的工具摘要与提示',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_conv` (`conversation_id`,`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='私人助手消息';

DROP TABLE IF EXISTS `sys_ai_action`;
CREATE TABLE `sys_ai_action` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `conversation_id` BIGINT NOT NULL,
  `message_id` BIGINT NOT NULL,
  `user_id` BIGINT NOT NULL,
  `family_id` BIGINT NOT NULL,
  `tool_name` VARCHAR(64) NOT NULL,
  `args_json` MEDIUMTEXT NOT NULL,
  `preview` TEXT NOT NULL,
  `status` VARCHAR(16) NOT NULL DEFAULT 'PENDING',
  `result_json` TEXT,
  `error` VARCHAR(500),
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `decided_at` DATETIME DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_message` (`conversation_id`,`message_id`),
  KEY `idx_scope_status` (`user_id`,`family_id`,`status`,`id`),
  KEY `idx_expire` (`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='私人助手确认卡与执行记录';

-- ------------------------------------------------------------
-- 88. family_achievement 成就解锁记录(V15.17):
--     成就目录内置在 common/AchievementCatalog(不入库),本表只落「已解锁」行;
--     未解锁进度每次读取成就页时按指标实时聚合,不落进度列。
--     UNIQUE(user_id, code) 兼作并发兜底;score 是解锁时的成就分快照,防目录调整影响家庭榜。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_achievement`;
CREATE TABLE `family_achievement` (
  `id`          BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`     BIGINT      NOT NULL COMMENT '解锁用户ID',
  `family_id`   BIGINT      NOT NULL COMMENT '解锁时所处家庭ID(展示用)',
  `code`        VARCHAR(40) NOT NULL COMMENT '成就编码(见 AchievementCatalog)',
  `score`       INT         NOT NULL DEFAULT 0 COMMENT '解锁时的成就分快照',
  `unlocked_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '解锁时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_code` (`user_id`, `code`),
  KEY `idx_user` (`user_id`),
  KEY `idx_family` (`family_id`, `unlocked_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='成就解锁记录';

-- ------------------------------------------------------------
-- 89. family_game_record 游戏完成记录(V15.17):
--     成就指标的唯一游戏口径——单人小游戏 reward、一起玩房间结算、家庭对战终局各落一行;
--     只记「完成/胜负」这一层,不存分数与过程(分数在 room_round)。
--     source: SOLO单人 / ROOM一起玩 / MATCH家庭对战;result: FINISH完成 / WIN胜 / LOSE负。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_game_record`;
CREATE TABLE `family_game_record` (
  `id`         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`    BIGINT      NOT NULL COMMENT '用户ID',
  `family_id`  BIGINT      NOT NULL COMMENT '所属家庭ID',
  `game_code`  VARCHAR(20) NOT NULL COMMENT '游戏编码(petlink/sudoku/mahjong...)',
  `source`     VARCHAR(10) NOT NULL DEFAULT 'SOLO' COMMENT '来源: SOLO单人/ROOM一起玩/MATCH家庭对战',
  `result`     VARCHAR(10) NOT NULL DEFAULT 'FINISH' COMMENT '结果: FINISH完成/WIN胜/LOSE负',
  `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '记录时间',
  PRIMARY KEY (`id`),
  KEY `idx_user_result` (`user_id`, `result`, `game_code`),
  KEY `idx_family_created` (`family_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='游戏完成记录(成就指标)';

-- ------------------------------------------------------------
-- 90. 成就相关种子:字典 + 首页模块入口
--     首页/侧栏/移动端导航同源于 sys_home_module,新功能必须插一条;NAV_PATHS 需有同名映射。
-- ------------------------------------------------------------
INSERT INTO `sys_dict_item` (`dict_group`, `dict_value`, `meaning`) VALUES
('ACHIEVEMENT_CATEGORY', 'CHECKIN', '签到'),
('ACHIEVEMENT_CATEGORY', 'POINTS',  '积分'),
('ACHIEVEMENT_CATEGORY', 'CONTENT', '内容发布'),
('ACHIEVEMENT_CATEGORY', 'GAME',    '游戏'),
('ACHIEVEMENT_CATEGORY', 'TASK',    '任务');

INSERT INTO `sys_home_module` (`code`, `title`, `icon`, `path`, `category`, `position`, `sort_order`, `enabled`) VALUES
('achievement', '成就', 'icon-achievement', '/achievements', 'life', 'left', 13, 1);

-- ------------------------------------------------------------
-- 91. family_house_share 房子协作共享(V15.33):
--     物品定位的房子可授权给另一个家庭共同维护(房间/家具/物品增删改查)。
--     房子与子数据仍归房主家庭(family_house.family_id),协作方操作的 created_by 记实际操作人;
--     一行 = 一条授权,撤销即物理删除;删房子与调整共享只归房主家庭家长。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_house_share`;
CREATE TABLE `family_house_share` (
  `id`                BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键',
  `house_id`          BIGINT   NOT NULL COMMENT '被共享的房子ID(family_house.id)',
  `grantee_family_id` BIGINT   NOT NULL COMMENT '被共享家庭ID(sys_family_info.id)',
  `created_by`        BIGINT   DEFAULT NULL COMMENT '授权人ID',
  `created_at`        DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '授权时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_house_grantee` (`house_id`, `grantee_family_id`),
  KEY `idx_grantee` (`grantee_family_id`, `house_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='房子协作共享表(物品定位)';

-- ------------------------------------------------------------
-- 92. game_homestead_* 小院慢生活(V15.47):
--     服务端权威的放置游戏存档——进度只由服务端结算,离线时长按 last_settle_at 补算(上限 24 小时)。
--     player 一人一行;skill / item / tool / building 按 user_id + 编码各一行;
--     gear 是「装备实例」(同一蓝本可有多件,带品质/词缀/强化/锁定);wear 一人一部位一行(12 格,穿的是实例 id);
--     loadout 换装预设(前 2 套免费,第 3–5 套铜板解锁);expedition 探险(每天 3 趟,与挂机并行);
--     rare_stat 稀有硬保底计数(一人一物一行,由结算回写);buff 一人最多 3 条(到期删除);
--     quest_state 任务格状态(板面内容按 (用户, 轮次, 格位) 现算,接取时才快照)、
--     quest_meta 屏蔽牌与访客赠礼、quest_exchange 兑换所周限购;
--     meta 是全局键值(当前只放存档重置守卫)。
--     家庭榜指数不落列:读取时由 HomesteadIndex 现算(等级×1000 + 铜板 + 库存半价),
--     避免内容调价后留下陈旧分数,也杜绝客户端上报。时间列一律毫秒精度(离线补算锚点)。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `game_homestead_player`;
CREATE TABLE `game_homestead_player` (
  `id`                 BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`            BIGINT      NOT NULL COMMENT '用户ID',
  `family_id`          BIGINT      DEFAULT NULL COMMENT '最近一次进入时的家庭ID(仅冗余,榜单按 sys_user_role 现算)',
  `coins`              BIGINT      NOT NULL DEFAULT 0 COMMENT '铜板',
  `action_code`        VARCHAR(32) DEFAULT NULL COMMENT '当前挂机动作(NULL=空闲)',
  `action_seq`         BIGINT      NOT NULL DEFAULT 0 COMMENT '当前动作累计完成次数(确定性掷点序号,换动作归零)',
  `action_progress_ms` BIGINT      NOT NULL DEFAULT 0 COMMENT '当前动作已积累毫秒',
  `last_settle_at`     DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '上次结算时刻(离线补算锚点)',
  `total_actions`      BIGINT      NOT NULL DEFAULT 0 COMMENT '历史完成动作总数(成就指标)',
  `total_battles`      BIGINT      NOT NULL DEFAULT 0 COMMENT '历史战斗场次(成就指标)',
  `total_wins`         BIGINT      NOT NULL DEFAULT 0 COMMENT '历史战斗胜场(成就指标)',
  `market_date`        DATE        DEFAULT NULL COMMENT '上次赶集卖货日期(与今天不同即当天额度已重置)',
  `market_used`        INT         NOT NULL DEFAULT 0 COMMENT '当天已用掉的集市收购额度(件)',
  `explore_points`     BIGINT      NOT NULL DEFAULT 0 COMMENT '探险积分(商店换宝箱/物品)',
  `expedition_date`    DATE        DEFAULT NULL COMMENT '上次派遣探险的日期(按自然日重置次数)',
  `expedition_used`    INT         NOT NULL DEFAULT 0 COMMENT '当天已派遣探险次数',
  `shop_seq`           BIGINT      NOT NULL DEFAULT 0 COMMENT '积分商店兑换累计次数(确定性掷点序号)',
  `quest_points`       INT NOT NULL DEFAULT 0,
  `gift_seq`           BIGINT NOT NULL DEFAULT 0,
  `task_token`         INT         NOT NULL DEFAULT 0 COMMENT '任务凭证(兑换所货币,只落本列,不进背包)',
  `crowned_sets`       VARCHAR(255) NOT NULL DEFAULT '' COMMENT '已加冕的套装编码(逗号分隔;档位 3/6/9、效果 ×1.5、磨损阈值 ×2)',
  `workshop_projects` JSON DEFAULT NULL COMMENT '在途工具、工艺、装备项目',
  `craft_blueprints` JSON DEFAULT NULL COMMENT '制造、合并蓝图与活动发现进度',
  `gem_legacy_tier` TINYINT DEFAULT NULL COMMENT '旧档已取得的宝石工艺最高档位',
  `gear_craft_tier` TINYINT DEFAULT NULL COMMENT '已完成的装备工艺档位',
  `combat_journal` JSON DEFAULT NULL COMMENT '生命、复活、挑战序号与最近二十份战报',
  `service_job` JSON DEFAULT NULL COMMENT '在途服务类工作(换物/换钱/强化/分解/兑换/副本)与最近一次完成回执',
  `queue_slots` TINYINT NOT NULL DEFAULT 2 COMMENT '技能动作队列格数(含正在做的那格,默认 2 = 正在做一件 + 排一件;铜板扩容到 5)',
  `action_queue` JSON DEFAULT NULL COMMENT '技能动作队列([{action,times,done}];队头即 action_code)',
  `combat_skills` JSON DEFAULT NULL COMMENT '主动战斗技能:各流派技能栏顺序、技能等级与施放熟练度',
  `professions` JSON DEFAULT NULL COMMENT '七维战斗等级与修为',
  `battle_log` JSON DEFAULT NULL COMMENT '最近一场对局的逐回合日志(副本十五波或挂机一场)',
  `active_hand` VARCHAR(16) NOT NULL DEFAULT 'WEAPON' COMMENT '选用的攻击手',
  `content_version`    CHAR(64)    DEFAULT NULL COMMENT '落库时的内容版本',
  `created_at`         DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '建档时间',
  `updated_at`         DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活玩家档';

DROP TABLE IF EXISTS `game_homestead_skill`;
CREATE TABLE `game_homestead_skill` (
  `id`         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`    BIGINT      NOT NULL COMMENT '用户ID',
  `skill_code` VARCHAR(16) NOT NULL COMMENT '技能编码(19 门,见 content/homestead/skills.json)',
  `level`      INT         NOT NULL DEFAULT 1 COMMENT '当前等级(1–150)',
  `xp`         BIGINT      NOT NULL DEFAULT 0 COMMENT '当前等级内经验(满级后不再增长)',
  `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '建档时间',
  `updated_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_skill` (`user_id`, `skill_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活技能档';

DROP TABLE IF EXISTS `game_homestead_item`;
CREATE TABLE `game_homestead_item` (
  `id`         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`    BIGINT      NOT NULL COMMENT '用户ID',
  `item_code`  VARCHAR(24) NOT NULL COMMENT '物品编码(见 content/homestead/items.json)',
  `qty`        BIGINT      NOT NULL DEFAULT 0 COMMENT '持有数量(0 行保留,卖出不清行)',
  `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '建档时间',
  `updated_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_item` (`user_id`, `item_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活背包';

DROP TABLE IF EXISTS `game_homestead_tool`;
CREATE TABLE `game_homestead_tool` (
  `id`         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`    BIGINT      NOT NULL COMMENT '用户ID',
  `tool_code`  VARCHAR(24) NOT NULL COMMENT '工具编码(T_<技能编码>,一门技能一件)',
  `tier`       INT         NOT NULL DEFAULT 0 COMMENT '阶数(0=未制造,9=最高)',
  `enhance`    INT         NOT NULL DEFAULT 0 COMMENT '强化等级(0–20,升阶不清零)',
  `wear`       INT         NOT NULL DEFAULT 0 COMMENT '磨损计数(0–decay_actions,到阈值掉 1 级强化)',
  `worn_level` INT         NOT NULL DEFAULT 0 COMMENT '磨损欠账(0=无;>0=掉级前等级,修复补到它为止)',
  `craft_spec` JSON DEFAULT NULL COMMENT '制作选材与工艺快照',
  `crowned`    TINYINT     NOT NULL DEFAULT 0 COMMENT '已加冕(1=满阶加冕;+2% 速度、磨损阈值 ×2)',
  `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '建档时间',
  `updated_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_tool` (`user_id`, `tool_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活工具档';

DROP TABLE IF EXISTS `game_homestead_gear`;
CREATE TABLE `game_homestead_gear` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键(装备实例 id)',
  `user_id`    BIGINT       NOT NULL COMMENT '用户ID',
  `gear_code`  VARCHAR(24)  NOT NULL COMMENT '装备蓝本编码(见 content/homestead/equipment.json,同一蓝本可多件)',
  `quality`    VARCHAR(16)  NOT NULL DEFAULT 'COMMON' COMMENT '品质(COMMON/FINE/RARE/EPIC/LEGENDARY,打造固定 COMMON)',
  `affixes`    VARCHAR(255) NOT NULL DEFAULT '' COMMENT '词缀(SPEED:ALL:120,XP:FARM:80;打造装为空串)',
  `enhance`    INT          NOT NULL DEFAULT 0 COMMENT '强化等级(0–20)',
  `craft_spec` JSON DEFAULT NULL COMMENT '制作选材与工艺快照',
  `legacy_enhance` INT      NOT NULL DEFAULT 0 COMMENT '旧版强化保值锚点',
  `wear`       INT          NOT NULL DEFAULT 0 COMMENT '磨损计数(0–decay_actions,到阈值掉 1 级强化)',
  `worn_level` INT          NOT NULL DEFAULT 0 COMMENT '磨损欠账(0=无;>0=掉级前等级,修复补到它为止)',
  `locked`     TINYINT      NOT NULL DEFAULT 0 COMMENT '锁定(1=防误分解/重铸)',
  `reroll_seq` INT          NOT NULL DEFAULT 0 COMMENT '词缀重铸累计次数(确定性掷点序号,换词缀必变)',
  `refine`     VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '洗练分配(atk:def:hp:powerBp;空串=按部位权重)',
  `gems`       VARCHAR(64)  NOT NULL DEFAULT '' COMMENT '已镶宝石(GEM_<家族>_T<阶> 逗号分隔,空位留空;档位决定槽数)',
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '获得时间',
  `updated_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_user_code` (`user_id`, `gear_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活装备实例(打造 / 探险 / 宝箱掉落)';

DROP TABLE IF EXISTS `game_homestead_wear`;
CREATE TABLE `game_homestead_wear` (
  `id`         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`    BIGINT      NOT NULL COMMENT '用户ID',
  `slot_code`  VARCHAR(16) NOT NULL COMMENT '穿戴格(HEAD/NECK/SHOULDER/BODY/CLOAK/WRIST/HANDS/WAIST/FEET/RING_A/RING_B/CHARM)',
  `gear_id`    BIGINT      DEFAULT NULL COMMENT '穿着的装备实例 id(NULL=空着,同一实例只能穿一格)',
  `tool_code`  VARCHAR(24) DEFAULT NULL COMMENT '穿着的工具编码(主手 T_<技能> / 副手 OFF_GATHER|OFF_PROCESS|OFF_SERVICE;与 gear_id 互斥)',
  `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '建档时间',
  `updated_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_slot` (`user_id`, `slot_code`),
  KEY `idx_user_gear` (`user_id`, `gear_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活穿戴(一人 12 格)';

DROP TABLE IF EXISTS `game_homestead_building`;
CREATE TABLE `game_homestead_building` (
  `id`            BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`       BIGINT      NOT NULL COMMENT '用户ID',
  `building_code` VARCHAR(24) NOT NULL COMMENT '场地编码(见 content/homestead/buildings.json)',
  `level`         INT         NOT NULL DEFAULT 0 COMMENT '等级(0=未建,10=满级)',
  `construction_at` BIGINT NOT NULL DEFAULT 0 COMMENT '施工开始的 Unix 毫秒，空闲为 0',
  `finish_at`       BIGINT NOT NULL DEFAULT 0 COMMENT '竣工的 Unix 毫秒，空闲为 0',
  `workers`         INT    NOT NULL DEFAULT 0 COMMENT '当前施工已雇工人数，空闲为 0',
  `created_at`    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '建档时间',
  `updated_at`    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_building` (`user_id`, `building_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活场地';

DROP TABLE IF EXISTS `game_homestead_buff`;
CREATE TABLE `game_homestead_buff` (
  `id`         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`    BIGINT      NOT NULL COMMENT '用户ID',
  `item_code`  VARCHAR(24) NOT NULL COMMENT '来源料理编码',
  `kind`       VARCHAR(16) NOT NULL COMMENT '效果类型(SPEED/XP/YIELD/RARE)',
  `target`     VARCHAR(16) NOT NULL COMMENT '作用类别(GATHER/PROCESS/ALL)',
  `bp`         INT         NOT NULL DEFAULT 0 COMMENT '加成基点',
  `expire_at`  DATETIME(3) NOT NULL COMMENT '到期时刻(服务端按它清理)',
  `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '食用时间',
  PRIMARY KEY (`id`),
  KEY `idx_user_expire` (`user_id`, `expire_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活料理 buff(同时最多 3 条)';

DROP TABLE IF EXISTS `game_homestead_loadout`;
CREATE TABLE `game_homestead_loadout` (
  `id`         BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`    BIGINT        NOT NULL COMMENT '用户ID',
  `slot_index` INT           NOT NULL COMMENT '预设序号(1–50,1/2 建号即有,3 起铜板解锁)',
  `name`       VARCHAR(24)   NOT NULL DEFAULT '' COMMENT '预设名(空则前端按序号展示)',
  `payload`    VARCHAR(1024) NOT NULL DEFAULT '' COMMENT '穿戴快照(HEAD:蓝本编码,RING_A:15;数字=旧实例 id;空串=空预设)',
  `combat_skills` JSON       DEFAULT NULL COMMENT '技能栏快照(流派→slots/triggers;NULL=不随配装切换)',
  `created_at` DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '建档时间',
  `updated_at` DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_index` (`user_id`, `slot_index`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活换装预设(最多 50 套,开打前手动切换)';

DROP TABLE IF EXISTS `game_homestead_expedition`;
CREATE TABLE `game_homestead_expedition` (
  `id`          BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键(也是掉落掷点序号的一部分)',
  `user_id`     BIGINT        NOT NULL COMMENT '用户ID',
  `region_code` VARCHAR(24)   NOT NULL COMMENT '探险区域编码(见 content/homestead/expeditions.json)',
  `star_route` VARCHAR(24) DEFAULT NULL COMMENT '出发时绑定的观星路线',
  `status`      VARCHAR(16)   NOT NULL DEFAULT 'ACTIVE' COMMENT '状态(ACTIVE 在途 / DONE 已结算)',
  `started_at`  DATETIME(3)   NOT NULL COMMENT '出发时刻',
  `ends_at`     DATETIME(3)   NOT NULL COMMENT '返回时刻(到点由结算惰性收尾)',
  `report`      VARCHAR(2048) DEFAULT NULL COMMENT '探险手记(结算后写入的紧凑 JSON,含事件判定与掉落)',
  `created_at`  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '建档时间',
  PRIMARY KEY (`id`),
  KEY `idx_user_status` (`user_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活探险(每天 3 趟,与挂机并行)';

DROP TABLE IF EXISTS `game_homestead_rare_stat`;
CREATE TABLE `game_homestead_rare_stat` (
  `id`         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`    BIGINT      NOT NULL COMMENT '用户ID',
  `item_code`  VARCHAR(24) NOT NULL COMMENT '稀有物编码(见 content/homestead/items.json)',
  `since`      BIGINT      NOT NULL DEFAULT 0 COMMENT '距上次命中的完成次数(硬保底计数,命中归零)',
  `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '建档时间',
  `updated_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_item` (`user_id`, `item_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活稀有保底计数';

DROP TABLE IF EXISTS `game_homestead_enhance_stat`;
CREATE TABLE `game_homestead_enhance_stat` (
  `id`             BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`        BIGINT      NOT NULL COMMENT '用户ID',
  `owner_type`     VARCHAR(8)  NOT NULL COMMENT '对象类型(GEAR 装备实例 / TOOL 工具)',
  `owner_id`       VARCHAR(24) NOT NULL COMMENT '对象标识(装备实例 id / 工具编码)',
  `attempt_seq`    BIGINT      NOT NULL DEFAULT 0 COMMENT '掷点序号(强化/洗练/重铸共用,每次 +1;失败也 +1)',
  `total_attempts` BIGINT      NOT NULL DEFAULT 0 COMMENT '累计尝试次数',
  `total_fails`    BIGINT      NOT NULL DEFAULT 0 COMMENT '累计失败次数',
  `created_at`     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '建档时间',
  `updated_at`     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_owner` (`user_id`, `owner_type`, `owner_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活强化掷点序列(可复算)';

DROP TABLE IF EXISTS `game_homestead_carry`;
CREATE TABLE `game_homestead_carry` (
  `id`         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`    BIGINT      NOT NULL COMMENT '用户ID',
  `bag`        VARCHAR(8)  NOT NULL COMMENT '袋子(FOOD 食盒 / DRINK 水囊)',
  `slot`       INT         NOT NULL COMMENT '格位(1 起,顺序即自动续用取货顺序)',
  `item_code`  VARCHAR(24) NOT NULL COMMENT '物品编码(食物只能进食盒、饮品只能进水囊)',
  `qty`        BIGINT      NOT NULL DEFAULT 0 COMMENT '份数(划拨守恒:背包扣数,卸下原数回背包)',
  `updated_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_bag_slot` (`user_id`, `bag`, `slot`),
  UNIQUE KEY `uk_user_bag_item` (`user_id`, `bag`, `item_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活随身格(食盒/水囊)';

DROP TABLE IF EXISTS `game_homestead_quest_state`;
CREATE TABLE `game_homestead_quest_state` (
  `id`             BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`        BIGINT      NOT NULL COMMENT '用户ID',
  `slot`           INT         NOT NULL COMMENT '任务行号(0–49,重删后复用最小空位)',
  `state`          VARCHAR(12) NOT NULL DEFAULT 'IDLE' COMMENT 'IDLE 空闲 / QUEUED 排队 / ACTIVE 进行中',
  `board_epoch`    BIGINT      NOT NULL DEFAULT 0 COMMENT '接取时的板面轮次(保留列,新模型不再按轮次过期)',
  `spawn_epoch`    BIGINT      NOT NULL DEFAULT 0 COMMENT '生成该任务的 8 小时轮次(未接取时按此现算内容)',
  `nonce`          INT         NOT NULL DEFAULT 0 COMMENT '刷新次数(并入确定性种子,成本 基础价×2^nonce)',
  `quest_code`     VARCHAR(24) DEFAULT NULL COMMENT '任务模板编码(Q_DELIVER_C 等,见 quests.json)',
  `type`           VARCHAR(12) DEFAULT NULL COMMENT '任务类型(DELIVER/PRACTICE/HUNT/REFINE)',
  `rarity`         VARCHAR(12) DEFAULT NULL COMMENT '任务品质(COMMON/FINE/RARE/EPIC)',
  `target_code`    VARCHAR(24) DEFAULT NULL COMMENT '归属编码(讨伐存地图码,其余存技能码)',
  `action_code`    VARCHAR(32) DEFAULT NULL COMMENT '目标动作编码',
  `item_code`      VARCHAR(24) DEFAULT NULL COMMENT '交付物编码(仅 DELIVER)',
  `target`         INT         NOT NULL DEFAULT 0 COMMENT '目标值(次数/件数/累计伤害)',
  `hits`           INT         NOT NULL DEFAULT 0 COMMENT '讨伐场数(仅 HUNT,奖励按它折算)',
  `minutes`        INT         NOT NULL DEFAULT 0 COMMENT '模板时长(分钟)',
  `coins`          BIGINT      NOT NULL DEFAULT 0 COMMENT '奖励铜板(接取时锁定)',
  `tokens`         INT         NOT NULL DEFAULT 0 COMMENT '奖励任务凭证',
  `progress`       INT         NOT NULL DEFAULT 0 COMMENT '已完成进度(结算累计,不跨格共享)',
  `blocked_code`   VARCHAR(24) DEFAULT NULL COMMENT '屏蔽的归属编码(地图码或技能码,NULL=按牌面档位)',
  `blocked`        TINYINT     NOT NULL DEFAULT 0 COMMENT '此格已用屏蔽牌(不再出杂务)',
  `cooldown_until` DATETIME(3) DEFAULT NULL COMMENT '冷却结束时刻(领取/放弃后开始计时)',
  `accepted_at`    DATETIME(3) DEFAULT NULL COMMENT '接取时刻',
  `updated_at`     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_slot` (`user_id`, `slot`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活任务格状态(板面内容不落库,接取时快照)';

DROP TABLE IF EXISTS `game_homestead_quest_meta`;
CREATE TABLE `game_homestead_quest_meta` (
  `id`           BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`      BIGINT NOT NULL COMMENT '用户ID',
  `blocks`       INT    NOT NULL DEFAULT 0 COMMENT '旧屏蔽牌计数(保留兼容,筛选改存 block_slots)',
  `upgrades` JSON DEFAULT NULL,
  `block_slots`  JSON DEFAULT NULL COMMENT '屏蔽槽选择(JSON: slots 技能码数组, combat 是否屏蔽讨伐)',
  `last_spawn_epoch` BIGINT NOT NULL DEFAULT 0 COMMENT '上次补充任务的生成轮次(满了也照常前移,间隙不补)',
  `visitor_date` DATE   DEFAULT NULL COMMENT '上次领取访客赠礼的日期(等于今天即已领)',
  `created_at`   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '建档时间',
  `updated_at`   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活任务元数据(屏蔽槽/访客赠礼)';

DROP TABLE IF EXISTS `game_homestead_quest_exchange`;
CREATE TABLE `game_homestead_quest_exchange` (
  `id`            BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`       BIGINT      NOT NULL COMMENT '用户ID',
  `exchange_code` VARCHAR(24) NOT NULL COMMENT '兑换所条目编码(QEX_BADGE 等)',
  `week_key`      VARCHAR(12) NOT NULL DEFAULT '' COMMENT '统计周(ISO 周键,如 2026-W48;跨周自动清零)',
  `used`          INT         NOT NULL DEFAULT 0 COMMENT '本周已兑换次数(对照 quests.json 的 week 限购)',
  `updated_at`    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_code` (`user_id`, `exchange_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活凭证兑换所每周限购计数';

DROP TABLE IF EXISTS `game_homestead_apprentice`;
CREATE TABLE `game_homestead_apprentice` (
  `id`             BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`        BIGINT      NOT NULL COMMENT '用户ID',
  `skill_code`     VARCHAR(16) NOT NULL COMMENT '技能编码(一门技能最多一名学徒)',
  `level`          INT         NOT NULL DEFAULT 1 COMMENT '雇佣时的技能等级(展示用)',
  `hired_at`       DATETIME(3) NOT NULL COMMENT '雇佣时刻',
  `last_settle_at` DATETIME(3) NOT NULL COMMENT '上次结算时刻(最多攒 12 小时)',
  `pending`        JSON        DEFAULT NULL COMMENT '待领取产出(物品编码 → 数量)',
  `tier`           INT         NOT NULL DEFAULT 1 COMMENT '学徒档位(1–5,影响聘金与初始升级)',
  `upgrades`       JSON        DEFAULT NULL COMMENT '升级等级(JSON:{DURATION:..,QUANTITY:..,SPEED:..,COOLDOWN:..,EFFICIENCY:..,INSIGHT:..})',
  `work_day`       VARCHAR(10) DEFAULT NULL COMMENT '当前工作日(yyyy-MM-dd,本地自然日)',
  `work_used_ms`   BIGINT      NOT NULL DEFAULT 0 COMMENT '当日已用工作时长(毫秒)',
  `cooldown_until` DATETIME(3) DEFAULT NULL COMMENT '当日工时耗尽后的冷却截止时刻',
  `pipeline_id`    BIGINT      DEFAULT NULL COMMENT '当前绑定的流水线 id(game_homestead_apprentice_meta.pipelines)',
  `created_at`     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '建档时间',
  `updated_at`     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_skill` (`user_id`, `skill_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活学徒(学堂解锁,每日工时与冷却,按技能工作)';

DROP TABLE IF EXISTS `game_homestead_apprentice_meta`;
CREATE TABLE `game_homestead_apprentice_meta` (
  `user_id`        BIGINT   NOT NULL COMMENT '用户ID(一人一行)',
  `pipeline_level` INT      NOT NULL DEFAULT 0 COMMENT '流水线扩容等级(0=基础 1 条,每级 +1 条)',
  `pipelines`      JSON     DEFAULT NULL COMMENT '已保存流水线(JSON 数组:[{id,name,steps:[{skill,action,config}]}])',
  `created_at`     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '建档时间',
  `updated_at`     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活学徒流水线(每人一行)';

DROP TABLE IF EXISTS `game_homestead_weekly`;
CREATE TABLE `game_homestead_weekly` (
  `id`         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`    BIGINT      NOT NULL COMMENT '用户ID',
  `skill_code` VARCHAR(16) NOT NULL COMMENT '技能编码',
  `week_key`   VARCHAR(10) NOT NULL COMMENT 'ISO 周键(如 2026-W49),周一零点换周',
  `target`     INT         NOT NULL COMMENT '本周目标次数',
  `progress`   INT         NOT NULL DEFAULT 0 COMMENT '本周已完成次数',
  `claimed`    TINYINT     NOT NULL DEFAULT 0 COMMENT '0未领取 1已领取',
  `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '建档时间',
  `updated_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_skill_week` (`user_id`, `skill_code`, `week_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活技能周常委托(每门每周一单)';

DROP TABLE IF EXISTS `game_homestead_meta`;
CREATE TABLE `game_homestead_meta` (
  `k`          VARCHAR(48) NOT NULL COMMENT '键(存档重置守卫 reset_v16 / reset_v17 / reset_v18)',
  `v`          VARCHAR(64) NOT NULL COMMENT '值',
  `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '写入时间',
  PRIMARY KEY (`k`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活全局键值(迁移守卫)';
INSERT INTO `game_homestead_meta` (`k`, `v`) VALUES ('enhance_20', 'fresh');


-- iOS 商店版，默认关闭，仅全站备份包含敏感工单
DROP TABLE IF EXISTS `sys_store_case`;
CREATE TABLE `sys_store_case` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `kind` VARCHAR(24) NOT NULL COMMENT '事项类型',
  `family_id` BIGINT NOT NULL COMMENT '发起家庭，账号级为0',
  `actor_id` BIGINT NOT NULL COMMENT '发起人',
  `subject_id` BIGINT NOT NULL DEFAULT 0 COMMENT '相对方成员',
  `object_id` BIGINT NOT NULL DEFAULT 0 COMMENT '关联内容或申请',
  `state` VARCHAR(24) NOT NULL,
  `note` VARCHAR(240) NOT NULL DEFAULT '' COMMENT '最少必要说明或政策版本',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_store_item` (`actor_id`,`family_id`,`kind`,`subject_id`,`object_id`),
  KEY `idx_store_inbox` (`subject_id`,`family_id`,`kind`,`state`,`id`),
  KEY `idx_store_queue` (`kind`,`state`,`id`),
  KEY `idx_store_actor` (`actor_id`,`kind`,`state`,`id`),
  KEY `idx_store_family` (`family_id`,`kind`,`state`,`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商店版授权、家庭移交、举报与注销处理记录';
