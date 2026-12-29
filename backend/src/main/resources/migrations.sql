-- ============================================================
-- ihomy 增量数据库迁移脚本(idempotent,每次部署自动执行)
-- 规则:
--   1. DDL 用 IF NOT EXISTS / IF EXISTS(MySQL 8 支持)
--   2. DML 用 INSERT IGNORE / REPLACE INTO / ON DUPLICATE KEY UPDATE
--   3. 每次新增变更追加到文件末尾,标注日期和说明
--   4. deploy.ps1 部署时自动上传并 source 本文件
--   5. 已执行过的变更注释掉,保留记录供参考
-- ============================================================

-- 2026-08-26: 清理废弃旧表 + 创建书架相关表(已执行)

-- -- 删除早期遗留的废弃表(已被 content_blog/content_diary/sys_family_info/content_music/sys_home_module 替代)
-- DROP TABLE IF EXISTS `blog`;
-- DROP TABLE IF EXISTS `diary`;
-- DROP TABLE IF EXISTS `family`;
-- DROP TABLE IF EXISTS `family_music`;
-- DROP TABLE IF EXISTS `home_module`;

-- -- 创建书架相关表(若不存在)
-- CREATE TABLE IF NOT EXISTS `content_book` (
--   `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
--   `family_id` bigint NOT NULL COMMENT '家庭ID',
--   `title` varchar(200) NOT NULL COMMENT '书名',
--   `author` varchar(100) DEFAULT NULL COMMENT '作者',
--   `description` text COMMENT '简介',
--   `cover_url` varchar(500) DEFAULT NULL COMMENT '封面图URL',
--   `file_url` varchar(500) NOT NULL COMMENT '电子书文件URL',
--   `file_format` varchar(10) NOT NULL COMMENT '格式:EPUB/PDF/TXT/MOBI',
--   `file_size` bigint DEFAULT NULL COMMENT '文件大小(字节)',
--   `category` varchar(50) DEFAULT NULL COMMENT '分类(家庭自定义)',
--   `tags` varchar(255) DEFAULT NULL COMMENT '标签(逗号分隔)',
--   `visibility` varchar(20) NOT NULL DEFAULT 'FAMILY' COMMENT 'PRIVATE/FAMILY/PUBLIC',
--   `status` varchar(20) NOT NULL DEFAULT 'PUBLISHED' COMMENT 'DRAFT/PUBLISHED',
--   `view_count` int NOT NULL DEFAULT '0' COMMENT '阅读次数',
--   `created_by` bigint NOT NULL COMMENT '上传者ID',
--   `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
--   `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
--   `deleted` tinyint NOT NULL DEFAULT '0' COMMENT '逻辑删除',
--   PRIMARY KEY (`id`),
--   KEY `idx_family_status` (`family_id`,`status`,`deleted`),
--   KEY `idx_family_created` (`family_id`,`deleted`,`created_at`),
--   KEY `idx_category` (`family_id`,`category`,`deleted`)
-- ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='电子图书';

-- CREATE TABLE IF NOT EXISTS `content_book_bookmark` (
--   `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
--   `book_id` bigint NOT NULL COMMENT '图书ID',
--   `user_id` bigint NOT NULL COMMENT '用户ID',
--   `family_id` bigint NOT NULL COMMENT '家庭ID',
--   `cfi` varchar(500) NOT NULL COMMENT 'EPUB CFI或页面号',
--   `label` varchar(200) DEFAULT NULL COMMENT '书签标签',
--   `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
--   `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
--   `deleted` tinyint NOT NULL DEFAULT '0' COMMENT '逻辑删除',
--   PRIMARY KEY (`id`),
--   KEY `idx_book_user` (`book_id`,`user_id`,`deleted`)
-- ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='图书书签表';

-- CREATE TABLE IF NOT EXISTS `content_book_borrow` (
--   `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
--   `book_id` bigint NOT NULL COMMENT '图书ID',
--   `user_id` bigint NOT NULL COMMENT '读者ID',
--   `family_id` bigint NOT NULL COMMENT '家庭ID',
--   `status` varchar(20) NOT NULL DEFAULT 'WANT_READ' COMMENT 'WANT_READ/READING/FINISHED',
--   `progress` int DEFAULT '0' COMMENT '阅读进度(0-100)',
--   `cfi` varchar(500) DEFAULT NULL COMMENT '阅读位置(EPUB CFI)',
--   `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
--   `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
--   `deleted` tinyint NOT NULL DEFAULT '0' COMMENT '逻辑删除',
--   PRIMARY KEY (`id`),
--   UNIQUE KEY `uk_book_user` (`book_id`,`user_id`,`deleted`),
--   KEY `idx_family_status` (`family_id`,`status`,`deleted`)
-- ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='图书阅读状态表';

-- CREATE TABLE IF NOT EXISTS `content_book_category` (
--   `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
--   `family_id` bigint NOT NULL COMMENT '家庭ID',
--   `name` varchar(50) NOT NULL COMMENT '分类名称',
--   `parent_id` bigint DEFAULT '0' COMMENT '父分类ID(0=顶级)',
--   `sort_order` int NOT NULL DEFAULT '0' COMMENT '排序',
--   `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
--   `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
--   `deleted` tinyint NOT NULL DEFAULT '0' COMMENT '逻辑删除',
--   PRIMARY KEY (`id`),
--   KEY `idx_family_parent` (`family_id`,`parent_id`,`deleted`)
-- ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='图书分类树表';

-- CREATE TABLE IF NOT EXISTS `content_book_category_rel` (
--   `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
--   `book_id` bigint NOT NULL COMMENT '图书ID',
--   `category_id` bigint NOT NULL COMMENT '分类ID',
--   `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
--   PRIMARY KEY (`id`),
--   UNIQUE KEY `uk_book_cat` (`book_id`,`category_id`),
--   KEY `idx_category` (`category_id`)
-- ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='图书-分类关联表';

-- -- 补充书架相关权限和字典(若不存在)
-- INSERT IGNORE INTO `sys_auth` (`id`, `auth_code`, `auth_name`, `module`, `description`) VALUES
-- (30, 'library:manage', '书架管理', 'LIBRARY', '管理电子图书');

-- INSERT IGNORE INTO `sys_role_auth` (`role_id`, `auth_id`) VALUES
-- (2, 30),  -- MEMBER
-- (3, 30);  -- CHILD

-- INSERT IGNORE INTO `sys_dict_item` (`id`, `dict_group`, `dict_value`, `meaning`, `status`) VALUES
-- (73, 'book_format', 'EPUB', 'EPUB电子书', 'ACTIVE'),
-- (74, 'book_format', 'PDF', 'PDF文档', 'ACTIVE'),
-- (75, 'book_format', 'TXT', '纯文本', 'ACTIVE'),
-- (76, 'book_format', 'MOBI', 'MOBI电子书', 'ACTIVE'),
-- (77, 'borrow_status', 'WANT_READ', '想读', 'ACTIVE'),
-- (78, 'borrow_status', 'READING', '在读', 'ACTIVE'),
-- (79, 'borrow_status', 'FINISHED', '已读', 'ACTIVE');

-- -- 补充书架首页模块(若不存在)
-- INSERT IGNORE INTO `sys_home_module` (`id`, `code`, `title`, `icon`, `path`, `category`, `position`, `sort_order`, `enabled`, `family_id`)
-- VALUES (20, 'library', '书架', 'icon-library', '/library', 'content', 'left', 20, 1, NULL);

-- -- 确保 library sort_order=20(与 kitchen sort_order=19 不冲突)
-- UPDATE `sys_home_module` SET `sort_order`=20 WHERE `code`='library';

-- 2026-08-30: 相册表改名 content_album → content_photo_album + 新增分享令牌列(photo 分支)
-- MySQL 不支持 RENAME TABLE IF EXISTS,用 information_schema 条件判断保证幂等(已改名/全新库自动跳过)
SET @rename_album := (
  SELECT IF(COUNT(*) = 1,
    'RENAME TABLE `content_album` TO `content_photo_album`',
    'SELECT ''skip: content_album already renamed'' AS msg')
  FROM information_schema.TABLES
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_album'
);
PREPARE rename_album_stmt FROM @rename_album;
EXECUTE rename_album_stmt;
DEALLOCATE PREPARE rename_album_stmt;

-- MySQL 8 不支持 ADD COLUMN IF NOT EXISTS,同样用 information_schema 条件判断
SET @add_album_token := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `content_photo_album` ADD COLUMN `share_token` VARCHAR(16) DEFAULT NULL COMMENT ''分享令牌(混淆ID,游客凭链接查看公开相册)'' AFTER `cover_photo_url`, ADD UNIQUE KEY `uk_share_token` (`share_token`)',
    'SELECT ''skip: share_token already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_photo_album' AND COLUMN_NAME = 'share_token'
);
PREPARE add_album_token_stmt FROM @add_album_token;
EXECUTE add_album_token_stmt;
DEALLOCATE PREPARE add_album_token_stmt;

-- 存量相册回填 16 位随机令牌(UUID 风格,MD5 截断)
UPDATE `content_photo_album` SET `share_token` = LEFT(MD5(CONCAT(`id`, ':', RAND())), 16) WHERE `share_token` IS NULL;

-- 2026-08-30: 百度网盘接入凭证表(photo 分支,CREATE IF NOT EXISTS 天然幂等)
CREATE TABLE IF NOT EXISTS `sys_baidu_credential` (
  `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`   BIGINT       NOT NULL COMMENT '所属家庭ID',
  `app_id`      VARCHAR(64)  NOT NULL COMMENT '百度网盘开放平台 AppID',
  `app_key`     VARCHAR(128) NOT NULL COMMENT 'AppKey(公开标识)',
  `secret_key`  VARCHAR(255) DEFAULT NULL COMMENT 'SecretKey(ENC 加密存储)',
  `sign_key`    VARCHAR(255) DEFAULT NULL COMMENT 'SignKey(ENC 加密存储,回调签名校验用)',
  `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_family` (`family_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='百度网盘接入凭证表(家庭级)';

-- 2026-08-30: 百度网盘 OAuth 授权 token 列(授权码模式,access_token 30 天/refresh_token 10 年)
SET @add_baidu_token := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `sys_baidu_credential` ADD COLUMN `access_token` VARCHAR(512) DEFAULT NULL COMMENT ''OAuth access_token(ENC 加密,30 天有效)'' AFTER `sign_key`, ADD COLUMN `refresh_token` VARCHAR(512) DEFAULT NULL COMMENT ''OAuth refresh_token(ENC 加密,10 年有效)'' AFTER `access_token`, ADD COLUMN `token_expires_at` DATETIME DEFAULT NULL COMMENT ''access_token 过期时间'' AFTER `refresh_token`',
    'SELECT ''skip: baidu token columns already exist'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_baidu_credential' AND COLUMN_NAME = 'access_token'
);
PREPARE add_baidu_token_stmt FROM @add_baidu_token;
EXECUTE add_baidu_token_stmt;
DEALLOCATE PREPARE add_baidu_token_stmt;

-- 2026-08-30: 设备目录映射相册(层级相册 + 影子照片记录,不拷贝文件)
SET @add_album_parent := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `content_photo_album` ADD COLUMN `parent_id` BIGINT DEFAULT NULL COMMENT ''父相册ID(层级相册,设备目录映射)'' AFTER `family_id`, ADD COLUMN `source_device_id` BIGINT DEFAULT NULL COMMENT ''映射来源设备ID(非空=映射相册)'' AFTER `parent_id`, ADD COLUMN `source_path` VARCHAR(500) DEFAULT NULL COMMENT ''设备上的远程目录路径'' AFTER `source_device_id`, ADD COLUMN `sync_status` VARCHAR(20) DEFAULT NULL COMMENT ''映射状态:VALID可访问/OFFLINE设备离线/MISSING目录丢失'' AFTER `source_path`, ADD COLUMN `last_synced_at` DATETIME DEFAULT NULL COMMENT ''最后同步刷新时间'' AFTER `sync_status`, ADD KEY `idx_family_parent` (`family_id`, `parent_id`, `deleted`)',
    'SELECT ''skip: album mapping columns already exist'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_photo_album' AND COLUMN_NAME = 'parent_id'
);
PREPARE add_album_parent_stmt FROM @add_album_parent;
EXECUTE add_album_parent_stmt;
DEALLOCATE PREPARE add_album_parent_stmt;

SET @add_photo_fsid := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `content_photo` ADD COLUMN `source_fs_id` BIGINT DEFAULT NULL COMMENT ''远程文件fs_id(百度网盘,免列目录直达dlink)'' AFTER `source_path`',
    'SELECT ''skip: photo fs_id column already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_photo' AND COLUMN_NAME = 'source_fs_id'
);
PREPARE add_photo_fsid_stmt FROM @add_photo_fsid;
EXECUTE add_photo_fsid_stmt;
DEALLOCATE PREPARE add_photo_fsid_stmt;

-- 2026-08-30: 日记信纸涂鸦字段(V9.1 独立迁移文件漏并入流水线,补录;生产库曾因此写日记 500)
SET @add_diary_doodle := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `content_diary` ADD COLUMN `doodle` JSON DEFAULT NULL COMMENT ''信纸涂鸦笔画({v,strokes:[{t,c,w,s,pts}]}矢量JSON,编辑信纸随日记保存)'' AFTER `images`',
    'SELECT ''skip: diary doodle column already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_diary' AND COLUMN_NAME = 'doodle'
);
PREPARE add_diary_doodle_stmt FROM @add_diary_doodle;
EXECUTE add_diary_doodle_stmt;
DEALLOCATE PREPARE add_diary_doodle_stmt;

-- 2026-08-30: 相册自定义封面列(优先于照片封面;目录型相册无照片时亦可设封面)
SET @add_album_coverurl := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `content_photo_album` ADD COLUMN `cover_url` VARCHAR(255) DEFAULT NULL COMMENT ''自定义封面URL(用户上传,优先于照片封面)'' AFTER `cover_photo_url`',
    'SELECT ''skip: album cover_url column already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_photo_album' AND COLUMN_NAME = 'cover_url'
);
PREPARE add_album_coverurl_stmt FROM @add_album_coverurl;
EXECUTE add_album_coverurl_stmt;
DEALLOCATE PREPARE add_album_coverurl_stmt;

-- 2026-08-31: 博客分类树表(博客列表迭代独立建表,漏并入流水线,生产博客页曾因此 500)
CREATE TABLE IF NOT EXISTS `content_blog_category` (
  `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `name`        VARCHAR(50)  NOT NULL COMMENT '分类名(只存本级名称,不含祖先路径)',
  `parent_id`   BIGINT       DEFAULT NULL COMMENT '父分类ID(NULL=顶级分类)',
  `family_id`   BIGINT       NOT NULL COMMENT '所属家庭ID',
  `sort_order`  INT          NOT NULL DEFAULT 0 COMMENT '排序',
  `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `deleted`     TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_family_parent_name` (`family_id`, `parent_id`, `name`, `deleted`),
  KEY `idx_family` (`family_id`, `deleted`),
  KEY `idx_parent` (`parent_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='博客分类树(层级分类)';

-- 2026-08-31(video分支): 放映厅设备目录映射——content_video 加来源字段(video_url 顺带扩到 500 容纳 storage:// 长路径)
SET @add_video_sourcedevice := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `content_video` ADD COLUMN `source_device_id` BIGINT DEFAULT NULL COMMENT ''来源设备ID(设备目录映射)'' AFTER `visibility`',
    'SELECT ''skip: video source_device_id column already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_video' AND COLUMN_NAME = 'source_device_id'
);
PREPARE add_video_sourcedevice_stmt FROM @add_video_sourcedevice;
EXECUTE add_video_sourcedevice_stmt;
DEALLOCATE PREPARE add_video_sourcedevice_stmt;

SET @add_video_sourcepath := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `content_video` ADD COLUMN `source_path` VARCHAR(500) DEFAULT NULL COMMENT ''设备文件去重键 dev:{deviceId}:{path}'' AFTER `source_device_id`',
    'SELECT ''skip: video source_path column already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_video' AND COLUMN_NAME = 'source_path'
);
PREPARE add_video_sourcepath_stmt FROM @add_video_sourcepath;
EXECUTE add_video_sourcepath_stmt;
DEALLOCATE PREPARE add_video_sourcepath_stmt;

SET @add_video_sourcefsid := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `content_video` ADD COLUMN `source_fs_id` BIGINT DEFAULT NULL COMMENT ''百度网盘 fs_id'' AFTER `source_path`',
    'SELECT ''skip: video source_fs_id column already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_video' AND COLUMN_NAME = 'source_fs_id'
);
PREPARE add_video_sourcefsid_stmt FROM @add_video_sourcefsid;
EXECUTE add_video_sourcefsid_stmt;
DEALLOCATE PREPARE add_video_sourcefsid_stmt;

SET @add_video_sourcedir := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `content_video` ADD COLUMN `source_dir` VARCHAR(500) DEFAULT NULL COMMENT ''映射的根目录(相对设备,展示用)'' AFTER `source_fs_id`',
    'SELECT ''skip: video source_dir column already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_video' AND COLUMN_NAME = 'source_dir'
);
PREPARE add_video_sourcedir_stmt FROM @add_video_sourcedir;
EXECUTE add_video_sourcedir_stmt;
DEALLOCATE PREPARE add_video_sourcedir_stmt;

SET @add_video_syncstatus := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `content_video` ADD COLUMN `sync_status` VARCHAR(20) DEFAULT NULL COMMENT ''VALID正常/OFFLINE设备离线/MISSING目录不存在'' AFTER `source_dir`',
    'SELECT ''skip: video sync_status column already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_video' AND COLUMN_NAME = 'sync_status'
);
PREPARE add_video_syncstatus_stmt FROM @add_video_syncstatus;
EXECUTE add_video_syncstatus_stmt;
DEALLOCATE PREPARE add_video_syncstatus_stmt;

SET @widen_video_url := (
  SELECT IF(COUNT(*) = 0 OR MAX(CHARACTER_MAXIMUM_LENGTH) >= 500,
    'SELECT ''skip: video_url already wide enough'' AS msg',
    'ALTER TABLE `content_video` MODIFY COLUMN `video_url` VARCHAR(500) NOT NULL COMMENT ''视频文件URL(本地上传/files/ 或设备映射 storage:// 逻辑地址)''')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_video' AND COLUMN_NAME = 'video_url'
);
PREPARE widen_video_url_stmt FROM @widen_video_url;
EXECUTE widen_video_url_stmt;
DEALLOCATE PREPARE widen_video_url_stmt;

SET @add_video_idx_created := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `content_video` ADD INDEX `idx_family_created` (`family_id`, `deleted`, `created_at`)',
    'SELECT ''skip: video idx_family_created already exists'' AS msg')
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_video' AND INDEX_NAME = 'idx_family_created'
);
PREPARE add_video_idx_created_stmt FROM @add_video_idx_created;
EXECUTE add_video_idx_created_stmt;
DEALLOCATE PREPARE add_video_idx_created_stmt;

SET @add_video_idx_source := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `content_video` ADD INDEX `idx_family_source` (`family_id`, `deleted`, `source_device_id`)',
    'SELECT ''skip: video idx_family_source already exists'' AS msg')
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_video' AND INDEX_NAME = 'idx_family_source'
);
PREPARE add_video_idx_source_stmt FROM @add_video_idx_source;
EXECUTE add_video_idx_source_stmt;
DEALLOCATE PREPARE add_video_idx_source_stmt;

-- ============================================================
-- 2026-08-31: 音乐设备目录映射(music 分支):content_music 加映射来源列
--   source_path 复用现有列(dev:{deviceId}:{path} 去重键)
-- ============================================================

SET @add_music_sourcedevice := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `content_music` ADD COLUMN `source_device_id` BIGINT DEFAULT NULL COMMENT ''映射来源设备ID'' AFTER `source_path`',
    'SELECT ''skip: music source_device_id column already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_music' AND COLUMN_NAME = 'source_device_id'
);
PREPARE add_music_sourcedevice_stmt FROM @add_music_sourcedevice;
EXECUTE add_music_sourcedevice_stmt;
DEALLOCATE PREPARE add_music_sourcedevice_stmt;

SET @add_music_sourcefsid := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `content_music` ADD COLUMN `source_fs_id` BIGINT DEFAULT NULL COMMENT ''百度网盘 fs_id'' AFTER `source_device_id`',
    'SELECT ''skip: music source_fs_id column already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_music' AND COLUMN_NAME = 'source_fs_id'
);
PREPARE add_music_sourcefsid_stmt FROM @add_music_sourcefsid;
EXECUTE add_music_sourcefsid_stmt;
DEALLOCATE PREPARE add_music_sourcefsid_stmt;

SET @add_music_sourcedir := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `content_music` ADD COLUMN `source_dir` VARCHAR(500) DEFAULT NULL COMMENT ''映射的根目录(相对设备,展示用)'' AFTER `source_fs_id`',
    'SELECT ''skip: music source_dir column already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_music' AND COLUMN_NAME = 'source_dir'
);
PREPARE add_music_sourcedir_stmt FROM @add_music_sourcedir;
EXECUTE add_music_sourcedir_stmt;
DEALLOCATE PREPARE add_music_sourcedir_stmt;

SET @add_music_syncstatus := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `content_music` ADD COLUMN `sync_status` VARCHAR(20) DEFAULT NULL COMMENT ''VALID正常/OFFLINE设备离线/MISSING目录不存在'' AFTER `source_dir`',
    'SELECT ''skip: music sync_status column already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_music' AND COLUMN_NAME = 'sync_status'
);
PREPARE add_music_syncstatus_stmt FROM @add_music_syncstatus;
EXECUTE add_music_syncstatus_stmt;
DEALLOCATE PREPARE add_music_syncstatus_stmt;

SET @add_music_idx_source := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `content_music` ADD INDEX `idx_family_source` (`family_id`, `deleted`, `source_device_id`)',
    'SELECT ''skip: music idx_family_source already exists'' AS msg')
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_music' AND INDEX_NAME = 'idx_family_source'
);
PREPARE add_music_idx_source_stmt FROM @add_music_idx_source;
EXECUTE add_music_idx_source_stmt;
DEALLOCATE PREPARE add_music_idx_source_stmt;


-- ------------------------------------------------------------
-- 初始博客分类(2026-09-01):为尚无分类的家庭注入默认分类 + 空分类博客归入"未分类" + 旧分类字符串收编入表
-- 新建家庭由 BlogService.seedDefaultCategories 注入同一套;已有自建分类树的家庭跳过种子
-- 旧字符串分类(如"代码导览/开发笔记")收编为正式顶级分类,获得 id 后即可在分类管理里改名/移父级/删除
-- 幂等:NOT EXISTS 守卫,重复执行无副作用
-- ------------------------------------------------------------
INSERT INTO `content_blog_category` (`name`, `family_id`, `sort_order`)
SELECT d.name, f.id, d.sort
FROM `sys_family_info` f
JOIN (
  SELECT '生活随笔' AS name, 1 AS sort UNION ALL
  SELECT '家庭时光', 2 UNION ALL
  SELECT '旅行游记', 3 UNION ALL
  SELECT '美食记录', 4 UNION ALL
  SELECT '育儿亲子', 5 UNION ALL
  SELECT '健康运动', 6 UNION ALL
  SELECT '读书笔记', 7 UNION ALL
  SELECT '兴趣爱好', 8 UNION ALL
  SELECT '未分类', 9
) d
WHERE NOT EXISTS (
  SELECT 1 FROM `content_blog_category` c
  WHERE c.family_id = f.id AND c.deleted = 0
);

-- 未分类固定排最后(早期种子把它排在 1,统一挪到 9)
UPDATE `content_blog_category` SET `sort_order` = 9
WHERE `deleted` = 0 AND `parent_id` IS NULL AND `name` = '未分类';

-- 空分类博客归入"未分类"
UPDATE `content_blog` SET `category` = '未分类'
WHERE `deleted` = 0 AND (`category` IS NULL OR `category` = '');

-- 旧分类字符串收编为顶级分类(sort 90 块,排在默认分类之后;斜杠路径按整名收编)
INSERT INTO `content_blog_category` (`name`, `family_id`, `sort_order`)
SELECT b.category, b.family_id, 90
FROM (
  SELECT DISTINCT `category`, `family_id` FROM `content_blog`
  WHERE `deleted` = 0 AND `category` IS NOT NULL AND `category` != '' AND `category` != '未分类'
) b
WHERE NOT EXISTS (
  SELECT 1 FROM `content_blog_category` c
  WHERE c.family_id = b.family_id AND c.deleted = 0 AND c.parent_id IS NULL AND c.name = b.category
);

-- ------------------------------------------------------------
-- content_book 补 uploader_id + like_count 列(2026-09-02)
-- 代码实体 ContentBook 用 uploader_id/like_count,但早期库(created_by 建表)缺这两列,
-- 导致 /api/public/feed 查询图书报 "Unknown column 'uploader_id'"(500 内部错误)。
-- 幂等:information_schema.COLUMNS 判断,重复执行无副作用
-- ------------------------------------------------------------
SET @add_book_uploader := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `content_book` ADD COLUMN `uploader_id` BIGINT DEFAULT NULL COMMENT ''上传者ID'' AFTER `visibility`',
    'SELECT ''skip: uploader_id already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_book' AND COLUMN_NAME = 'uploader_id'
);
PREPARE add_book_uploader_stmt FROM @add_book_uploader;
EXECUTE add_book_uploader_stmt;
DEALLOCATE PREPARE add_book_uploader_stmt;

SET @add_book_like := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `content_book` ADD COLUMN `like_count` INT NOT NULL DEFAULT 0 COMMENT ''点赞数'' AFTER `view_count`',
    'SELECT ''skip: like_count already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_book' AND COLUMN_NAME = 'like_count'
);
PREPARE add_book_like_stmt FROM @add_book_like;
EXECUTE add_book_like_stmt;
DEALLOCATE PREPARE add_book_like_stmt;

-- 存量图书回填 uploader_id(已执行;content_book 现已无 created_by 列,此 UPDATE 会报错并中止 source,故注释)
-- UPDATE `content_book` SET `uploader_id` = `created_by` WHERE `uploader_id` IS NULL;


-- ------------------------------------------------------------
-- 物品定位户型图 S1(2026-09-03):数据模型重构
--   family_house.floor_plans  楼层户型图 JSON(key=楼层:{imageUrl,scale})
--   family_room.geometry      房间正交多边形 JSON 顶点数组
--   family_furniture          room_id 改可空(空=家具库)+ type + x/y/w/h
--   family_item               rel_x/rel_y 相对锚点包围盒 0~1
-- 幂等:information_schema.COLUMNS 判断,重复执行无副作用
-- ------------------------------------------------------------

SET @add_house_floorplans := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `family_house` ADD COLUMN `floor_plans` TEXT DEFAULT NULL COMMENT ''楼层户型图配置(JSON,key=楼层号:{imageUrl,scale})'' AFTER `address`',
    'SELECT ''skip: house floor_plans already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_house' AND COLUMN_NAME = 'floor_plans'
);
PREPARE add_house_floorplans_stmt FROM @add_house_floorplans;
EXECUTE add_house_floorplans_stmt;
DEALLOCATE PREPARE add_house_floorplans_stmt;

SET @add_room_geometry := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `family_room` ADD COLUMN `geometry` TEXT DEFAULT NULL COMMENT ''房间正交多边形几何(JSON顶点数组:[{x,y}...])'' AFTER `note`',
    'SELECT ''skip: room geometry already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_room' AND COLUMN_NAME = 'geometry'
);
PREPARE add_room_geometry_stmt FROM @add_room_geometry;
EXECUTE add_room_geometry_stmt;
DEALLOCATE PREPARE add_room_geometry_stmt;

SET @mod_furniture_room_nullable := (
  SELECT IF(IS_NULLABLE = 'NO',
    'ALTER TABLE `family_furniture` MODIFY COLUMN `room_id` BIGINT DEFAULT NULL COMMENT ''所在房间ID(可空,空=家具库)''',
    'SELECT ''skip: furniture room_id already nullable'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_furniture' AND COLUMN_NAME = 'room_id'
);
PREPARE mod_furniture_room_nullable_stmt FROM @mod_furniture_room_nullable;
EXECUTE mod_furniture_room_nullable_stmt;
DEALLOCATE PREPARE mod_furniture_room_nullable_stmt;

SET @add_furniture_type := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `family_furniture` ADD COLUMN `type` VARCHAR(20) DEFAULT NULL COMMENT ''家具类型(衣柜/床/冰箱/书桌/沙发/茶几/柜子/餐桌/书架/其他)'' AFTER `name`',
    'SELECT ''skip: furniture type already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_furniture' AND COLUMN_NAME = 'type'
);
PREPARE add_furniture_type_stmt FROM @add_furniture_type;
EXECUTE add_furniture_type_stmt;
DEALLOCATE PREPARE add_furniture_type_stmt;

SET @add_furniture_x := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `family_furniture` ADD COLUMN `x` DECIMAL(12,2) DEFAULT NULL COMMENT ''画布X坐标(px)'' AFTER `type`',
    'SELECT ''skip: furniture x already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_furniture' AND COLUMN_NAME = 'x'
);
PREPARE add_furniture_x_stmt FROM @add_furniture_x;
EXECUTE add_furniture_x_stmt;
DEALLOCATE PREPARE add_furniture_x_stmt;

SET @add_furniture_y := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `family_furniture` ADD COLUMN `y` DECIMAL(12,2) DEFAULT NULL COMMENT ''画布Y坐标(px)'' AFTER `x`',
    'SELECT ''skip: furniture y already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_furniture' AND COLUMN_NAME = 'y'
);
PREPARE add_furniture_y_stmt FROM @add_furniture_y;
EXECUTE add_furniture_y_stmt;
DEALLOCATE PREPARE add_furniture_y_stmt;

SET @add_furniture_w := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `family_furniture` ADD COLUMN `w` DECIMAL(12,2) DEFAULT NULL COMMENT ''画布宽(px)'' AFTER `y`',
    'SELECT ''skip: furniture w already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_furniture' AND COLUMN_NAME = 'w'
);
PREPARE add_furniture_w_stmt FROM @add_furniture_w;
EXECUTE add_furniture_w_stmt;
DEALLOCATE PREPARE add_furniture_w_stmt;

SET @add_furniture_h := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `family_furniture` ADD COLUMN `h` DECIMAL(12,2) DEFAULT NULL COMMENT ''画布高(px)'' AFTER `w`',
    'SELECT ''skip: furniture h already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_furniture' AND COLUMN_NAME = 'h'
);
PREPARE add_furniture_h_stmt FROM @add_furniture_h;
EXECUTE add_furniture_h_stmt;
DEALLOCATE PREPARE add_furniture_h_stmt;

SET @add_item_relx := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `family_item` ADD COLUMN `rel_x` DECIMAL(5,4) DEFAULT NULL COMMENT ''相对锚点包围盒X(0~1)'' AFTER `note`',
    'SELECT ''skip: item rel_x already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_item' AND COLUMN_NAME = 'rel_x'
);
PREPARE add_item_relx_stmt FROM @add_item_relx;
EXECUTE add_item_relx_stmt;
DEALLOCATE PREPARE add_item_relx_stmt;

SET @add_item_rely := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `family_item` ADD COLUMN `rel_y` DECIMAL(5,4) DEFAULT NULL COMMENT ''相对锚点包围盒Y(0~1)'' AFTER `rel_x`',
    'SELECT ''skip: item rel_y already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_item' AND COLUMN_NAME = 'rel_y'
);
PREPARE add_item_rely_stmt FROM @add_item_rely;
EXECUTE add_item_rely_stmt;
DEALLOCATE PREPARE add_item_rely_stmt;

SET @add_item_roomid := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `family_item` ADD COLUMN `room_id` BIGINT DEFAULT NULL COMMENT ''所在房间ID(可空,散放物品锚房间)'' AFTER `furniture_id`',
    'SELECT ''skip: item room_id already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_item' AND COLUMN_NAME = 'room_id'
);
PREPARE add_item_roomid_stmt FROM @add_item_roomid;
EXECUTE add_item_roomid_stmt;
DEALLOCATE PREPARE add_item_roomid_stmt;

-- 2026-09-05: 补生产缺失的 library:manage 权限(早期书架迁移被注释为"已执行"但生产 sys_auth 实际未落地)
-- sys_auth 有 uk_auth_code、sys_role_auth 有 uk_role_auth,INSERT IGNORE 幂等;授权对齐 schema.sql(MEMBER 显式授权)
INSERT IGNORE INTO `sys_auth` (`auth_code`, `auth_name`, `module`, `description`) VALUES
('library:manage', '图书管理', 'LIBRARY', '上传/修改/删除电子书');
INSERT IGNORE INTO `sys_role_auth` (`role_id`, `auth_id`)
SELECT r.id, a.id FROM `sys_role` r, `sys_auth` a
WHERE r.role_code = 'MEMBER' AND a.auth_code = 'library:manage';

-- 2026-09-06: 工具箱-脑图设计(内容表 + 首页模块种子,均幂等)
CREATE TABLE IF NOT EXISTS `content_mindmap` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`  BIGINT       NOT NULL COMMENT '所属家庭ID',
  `user_id`    BIGINT       NOT NULL COMMENT '创建人ID',
  `title`      VARCHAR(100) NOT NULL COMMENT '脑图标题',
  `data`       LONGTEXT     DEFAULT NULL COMMENT '脑图数据JSON(layout/root/theme/view/config)',
  `deleted`    TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_family_updated` (`family_id`, `deleted`, `updated_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='脑图表';

-- sys_home_module 无 (code,family_id=NULL) 唯一约束兜底(NULL 可重复),用 NOT EXISTS 防重
INSERT INTO `sys_home_module` (`code`, `title`, `icon`, `path`, `category`, `position`, `sort_order`, `enabled`)
SELECT 'tools', '工具箱', 'icon-tools', '/tools', 'life', 'left', 19, 1
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `sys_home_module` WHERE `code` = 'tools' AND `family_id` IS NULL);

-- ------------------------------------------------------------
-- 2026-09-06 V9.27 导航生活组排序:物品定位/厨房置顶,其余依次后移
-- 幂等(UPDATE 重复执行结果一致);后端重启或经 PUT /home/modules 触发 reloadGlobal 后生效
-- ------------------------------------------------------------
UPDATE `sys_home_module` SET `sort_order` = 4  WHERE `code` = 'item'        AND `family_id` IS NULL;
UPDATE `sys_home_module` SET `sort_order` = 5  WHERE `code` = 'kitchen'     AND `family_id` IS NULL;
UPDATE `sys_home_module` SET `sort_order` = 6  WHERE `code` = 'anniversary' AND `family_id` IS NULL;
UPDATE `sys_home_module` SET `sort_order` = 7  WHERE `code` = 'points'      AND `family_id` IS NULL;
UPDATE `sys_home_module` SET `sort_order` = 8  WHERE `code` = 'task'        AND `family_id` IS NULL;
UPDATE `sys_home_module` SET `sort_order` = 9  WHERE `code` = 'reminder'    AND `family_id` IS NULL;
UPDATE `sys_home_module` SET `sort_order` = 10 WHERE `code` = 'plan'        AND `family_id` IS NULL;
UPDATE `sys_home_module` SET `sort_order` = 11 WHERE `code` = 'wish'        AND `family_id` IS NULL;
UPDATE `sys_home_module` SET `sort_order` = 12 WHERE `code` = 'book'        AND `family_id` IS NULL;
UPDATE `sys_home_module` SET `sort_order` = 13 WHERE `code` = 'cascade'     AND `family_id` IS NULL;
UPDATE `sys_home_module` SET `sort_order` = 14 WHERE `code` = 'tree'        AND `family_id` IS NULL;
UPDATE `sys_home_module` SET `sort_order` = 15 WHERE `code` = 'tools'       AND `family_id` IS NULL;



-- ------------------------------------------------------------
-- 2026-09-06 V9.28 脑图第二批:列表缩略图列(MySQL 8 无 ADD COLUMN IF NOT EXISTS,条件判断幂等)
-- ------------------------------------------------------------
SET @add_mm_thumb := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `content_mindmap` ADD COLUMN `thumb_url` MEDIUMTEXT DEFAULT NULL COMMENT ''列表缩略图(data URL,编辑器保存时生成)'' AFTER `data`',
    'SELECT ''skip: thumb_url already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_mindmap' AND COLUMN_NAME = 'thumb_url'
);
PREPARE add_mm_thumb_stmt FROM @add_mm_thumb;
EXECUTE add_mm_thumb_stmt;
DEALLOCATE PREPARE add_mm_thumb_stmt;

-- ------------------------------------------------------------
-- 2026-09-06 V9.29 脑图第三批:历史版本快照表(CREATE IF NOT EXISTS 天然幂等)
-- 每图保留最近 20 份,超出由 deleteKeepRecent XML 清理
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `content_mindmap_snapshot` (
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
-- 2026-09-08 V9.39 存储管理/文件浏览拆分:storage 首页模块记录改指独立文件浏览页
-- 标题/路径变更(无 DDL);后端重启后 HomeModuleService 内存缓存自动加载新记录
-- ------------------------------------------------------------
UPDATE `sys_home_module` SET `title`='文件浏览', `path`='/storage/files' WHERE `code`='storage' AND `family_id` IS NULL;

-- ------------------------------------------------------------
-- 2026-09-08 V9.42 书架 PDF 查看器发生产发现:content_book 残留早期 created_by NOT NULL 无默认列
-- (schema.sql/实体均无此列,代码不写该列,生产书架新建图书全部 500 "Field 'created_by' doesn't
--  have a default value";生产库该表为空,直接 DROP 对齐 schema.sql)
-- 幂等:information_schema.COLUMNS 判断,重复执行无副作用
-- ------------------------------------------------------------
SET @drop_book_created_by := (
  SELECT IF(COUNT(*) > 0,
    'ALTER TABLE `content_book` DROP COLUMN `created_by`',
    'SELECT ''skip: created_by already dropped'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_book' AND COLUMN_NAME = 'created_by'
);
PREPARE drop_book_created_by_stmt FROM @drop_book_created_by;
EXECUTE drop_book_created_by_stmt;
DEALLOCATE PREPARE drop_book_created_by_stmt;

-- ------------------------------------------------------------
-- 2026-09-08 V9.43 家庭级 AI API 配置:新增 sys_family_ai_config 表(每家庭一行)
-- AI 调用按当前家庭取本表配置,行内字段为空/无行时落回全局 app.ai.* 兜底;
-- 真实 API Key 不入 git:经设置-家庭 AI 配置界面保存(ENC 加密)或各环境手动 INSERT
-- 幂等:CREATE TABLE IF NOT EXISTS,重复执行无副作用
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_family_ai_config` (
  `id`             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`      BIGINT       NOT NULL COMMENT '所属家庭ID',
  `base_url`       VARCHAR(200) DEFAULT NULL COMMENT 'OpenAI 兼容服务地址(不含路径,如 https://api.deepseek.com)',
  `api_key`        VARCHAR(500) DEFAULT NULL COMMENT 'API Key(ENC 加密存储)',
  `model`          VARCHAR(100) DEFAULT NULL COMMENT '对话模型名(如 deepseek-chat)',
  `timeout_ms`     INT          DEFAULT NULL COMMENT '单次调用超时(毫秒),留空=跟随全局兜底',
  `image_model`    VARCHAR(100) DEFAULT NULL COMMENT '图片生成模型名(留空复用 model 能力判定口径)',
  `image_base_url` VARCHAR(200) DEFAULT NULL COMMENT '图片生成服务地址(留空复用 base_url)',
  `image_api_key`  VARCHAR(500) DEFAULT NULL COMMENT '图片生成 API Key(ENC 加密存储,留空复用 api_key)',
  `asr_model`      VARCHAR(100) DEFAULT NULL COMMENT '语音识别模型名',
  `asr_base_url`   VARCHAR(200) DEFAULT NULL COMMENT '语音识别服务地址(留空复用 base_url)',
  `asr_api_key`    VARCHAR(500) DEFAULT NULL COMMENT '语音识别 API Key(ENC 加密存储,留空复用 api_key)',
  `remark`         VARCHAR(200) DEFAULT NULL COMMENT '备注',
  `created_at`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_family` (`family_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭级 AI API 配置表(每家庭一行)';

-- ------------------------------------------------------------
-- 2026-09-08 V9.48 家庭 AI 模型池+功能绑定:拆 sys_family_ai_config 为两张表
-- 一次性数据迁移(执行一次;旧表删除后本块无需再跑,重复执行会因旧表缺失报错,跳过即可):
--   1) 建 sys_family_ai_model(模型池) + sys_family_ai_feature(功能绑定)
--   2) 旧表每家庭一行 → 1 条 LLM + 1 条 IMAGE(若配) + 1 条 ASR(若配)
--   3) 功能绑定:找物/放物/对话→LLM,图片→IMAGE,语音→ASR
--   4) 删除旧表 sys_family_ai_config
-- 真实密钥 ENC 密文原样搬入,不做加解密;image/asr 地址与 Key 留空时复用旧表主配置
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_family_ai_model` (
  `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`   BIGINT       NOT NULL COMMENT '所属家庭ID',
  `name`        VARCHAR(50)  NOT NULL COMMENT '显示名',
  `type`        VARCHAR(20)  NOT NULL COMMENT '模型类型:LLM/IMAGE/ASR',
  `base_url`    VARCHAR(200) DEFAULT NULL COMMENT '服务地址',
  `api_key`     VARCHAR(500) DEFAULT NULL COMMENT 'API Key(ENC 加密存储)',
  `model`       VARCHAR(100) NOT NULL COMMENT '真实模型标识',
  `timeout_ms`  INT          DEFAULT NULL COMMENT '超时(毫秒),留空默认 30000',
  `sort_order`  INT          NOT NULL DEFAULT 0 COMMENT '排序',
  `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_family` (`family_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭级 AI 模型池表';

CREATE TABLE IF NOT EXISTS `sys_family_ai_feature` (
  `id`           BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`    BIGINT      NOT NULL COMMENT '所属家庭ID',
  `feature_code` VARCHAR(30) NOT NULL COMMENT '功能:ITEM_FIND/ITEM_PUT/CHAT/IMAGE/ASR',
  `model_id`     BIGINT      DEFAULT NULL COMMENT '绑定的模型 id(可空=未配置)',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_family_feature` (`family_id`, `feature_code`),
  KEY `idx_model` (`model_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭级 AI 功能绑定表';

-- 数据迁移:旧表存在才搬(一次性)
INSERT INTO `sys_family_ai_model` (`family_id`, `name`, `type`, `base_url`, `api_key`, `model`, `timeout_ms`, `sort_order`)
SELECT `family_id`, '对话模型', 'LLM', `base_url`, `api_key`, `model`, `timeout_ms`, 1
FROM `sys_family_ai_config` WHERE `base_url` IS NOT NULL AND `model` IS NOT NULL;

INSERT INTO `sys_family_ai_model` (`family_id`, `name`, `type`, `base_url`, `api_key`, `model`, `timeout_ms`, `sort_order`)
SELECT `family_id`, '图片生成', 'IMAGE',
       COALESCE(NULLIF(`image_base_url`, ''), `base_url`),
       COALESCE(NULLIF(`image_api_key`, ''), `api_key`),
       `image_model`, `timeout_ms`, 2
FROM `sys_family_ai_config` WHERE `image_model` IS NOT NULL;

INSERT INTO `sys_family_ai_model` (`family_id`, `name`, `type`, `base_url`, `api_key`, `model`, `timeout_ms`, `sort_order`)
SELECT `family_id`, '语音识别', 'ASR',
       COALESCE(NULLIF(`asr_base_url`, ''), `base_url`),
       COALESCE(NULLIF(`asr_api_key`, ''), `api_key`),
       `asr_model`, `timeout_ms`, 3
FROM `sys_family_ai_config` WHERE `asr_model` IS NOT NULL;

INSERT INTO `sys_family_ai_feature` (`family_id`, `feature_code`, `model_id`)
SELECT c.`family_id`, 'ITEM_FIND', (SELECT m.`id` FROM `sys_family_ai_model` m WHERE m.`family_id` = c.`family_id` AND m.`type` = 'LLM' LIMIT 1)
FROM `sys_family_ai_config` c;

INSERT INTO `sys_family_ai_feature` (`family_id`, `feature_code`, `model_id`)
SELECT c.`family_id`, 'ITEM_PUT', (SELECT m.`id` FROM `sys_family_ai_model` m WHERE m.`family_id` = c.`family_id` AND m.`type` = 'LLM' LIMIT 1)
FROM `sys_family_ai_config` c;

INSERT INTO `sys_family_ai_feature` (`family_id`, `feature_code`, `model_id`)
SELECT c.`family_id`, 'CHAT', (SELECT m.`id` FROM `sys_family_ai_model` m WHERE m.`family_id` = c.`family_id` AND m.`type` = 'LLM' LIMIT 1)
FROM `sys_family_ai_config` c;

INSERT INTO `sys_family_ai_feature` (`family_id`, `feature_code`, `model_id`)
SELECT c.`family_id`, 'IMAGE', (SELECT m.`id` FROM `sys_family_ai_model` m WHERE m.`family_id` = c.`family_id` AND m.`type` = 'IMAGE' LIMIT 1)
FROM `sys_family_ai_config` c;

INSERT INTO `sys_family_ai_feature` (`family_id`, `feature_code`, `model_id`)
SELECT c.`family_id`, 'ASR', (SELECT m.`id` FROM `sys_family_ai_model` m WHERE m.`family_id` = c.`family_id` AND m.`type` = 'ASR' LIMIT 1)
FROM `sys_family_ai_config` c;

DROP TABLE IF EXISTS `sys_family_ai_config`;

-- ------------------------------------------------------------
-- 2026-09-08 V9.49 物品定位改「本地规则 + LLM 兜底」:为现有家庭插入内置 LOCAL 模型行
-- sys_family_ai_model.type 新增 LOCAL(本地规则,零 token 离线,不可删改);
-- 新家庭由 FamilyAiConfigService.ensureLocalModel 懒创建,此处只为已存在家庭补齐(幂等)。
-- ------------------------------------------------------------
INSERT INTO `sys_family_ai_model` (`family_id`, `name`, `type`, `base_url`, `api_key`, `model`, `timeout_ms`, `sort_order`)
SELECT f.`id`, '本地规则解析(离线)', 'LOCAL', NULL, NULL, 'local-rule', 30000, 0
FROM `sys_family_info` f
WHERE f.`deleted` = 0
  AND NOT EXISTS (
      SELECT 1 FROM `sys_family_ai_model` m WHERE m.`family_id` = f.`id` AND m.`type` = 'LOCAL'
  );

-- ------------------------------------------------------------
-- 2026-09-08 V9.50 百度短语音识别(ASR)接入:模型池加「服务商 provider」+「第二密钥 secret_key」
-- sys_family_ai_model 新增两列(幂等,MySQL 8 无 ADD COLUMN IF NOT EXISTS,用 information_schema 条件判断):
--   provider    OPENAI(OpenAI 兼容,默认) / BAIDU(百度短语音,仅 ASR)
--   secret_key  BAIDU 的 Secret Key(client_secret),ENC 加密;其余服务商为 NULL
-- 百度短语音识别协议:OAuth(API Key + Secret Key 换 access_token,30 天)→ POST vop.baidu.com/server_api
--   (JSON: format/rate/channel/cuid/token/dev_pid/speech(base64)/len)。
-- 说明:真实 API Key/Secret Key 不入 git(敏感数据规定),由各环境用
--   GET /api/ops/crypto/encrypt?plaintext=xxx 生成 ENC 密文后回填,再执行下方配置 SQL。
-- ------------------------------------------------------------
SET @add_ai_provider := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `sys_family_ai_model` ADD COLUMN `provider` VARCHAR(20) NOT NULL DEFAULT ''OPENAI'' COMMENT ''服务商:OPENAI/BAIDU'' AFTER `type`',
    'SELECT ''skip: ai provider already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_family_ai_model' AND COLUMN_NAME = 'provider'
);
PREPARE add_ai_provider_stmt FROM @add_ai_provider;
EXECUTE add_ai_provider_stmt;
DEALLOCATE PREPARE add_ai_provider_stmt;

SET @add_ai_secret_key := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `sys_family_ai_model` ADD COLUMN `secret_key` VARCHAR(500) DEFAULT NULL COMMENT ''第二密钥(百度 Secret Key,ENC)'' AFTER `api_key`',
    'SELECT ''skip: ai secret_key already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_family_ai_model' AND COLUMN_NAME = 'secret_key'
);
PREPARE add_ai_secret_key_stmt FROM @add_ai_secret_key;
EXECUTE add_ai_secret_key_stmt;
DEALLOCATE PREPARE add_ai_secret_key_stmt;

-- 配置百度短语音识别模型 + 绑定 ASR 功能(按环境执行,演示家庭/小窝名称以实际库为准):
-- 【测试环境】给「ihomy 演示家庭」和「小窝」两个家庭配置:
--   SET @enc_api_key = 'ENC(用测试环境盐值生成)';
--   SET @enc_secret  = 'ENC(用测试环境盐值生成)';
--   INSERT INTO `sys_family_ai_model`
--     (`family_id`, `name`, `type`, `provider`, `base_url`, `api_key`, `secret_key`, `model`, `timeout_ms`, `sort_order`)
--   SELECT `id`, '百度短语音识别', 'ASR', 'BAIDU', 'https://vop.baidu.com/server_api',
--          @enc_api_key, @enc_secret, '1537', 30000, 3
--   FROM `sys_family_info` WHERE `deleted` = 0 AND `name` IN ('ihomy 演示家庭', '小窝');
--   INSERT INTO `sys_family_ai_feature` (`family_id`, `feature_code`, `model_id`)
--   SELECT m.`family_id`, 'ASR', m.`id` FROM `sys_family_ai_model` m
--   WHERE m.`type` = 'ASR' AND m.`provider` = 'BAIDU'
--     AND m.`family_id` IN (SELECT `id` FROM `sys_family_info` WHERE `deleted` = 0 AND `name` IN ('ihomy 演示家庭', '小窝'))
--   ON DUPLICATE KEY UPDATE `model_id` = VALUES(`model_id`);
--
-- 【生产环境】只给「小窝」配置(演示家庭不配):
--   同上,把 WHERE 的 `name` 条件改为仅 `IN ('小窝')`,并换用生产环境盐值生成的 ENC 密文。

-- ------------------------------------------------------------
-- 2026-09-09 V9.52 物品定位 AI 增强:同义词表 + 功能二级兜底模型
-- 一、sys_family_ai_feature 加 fallback_model_id 列(幂等,MySQL 8 无 ADD COLUMN IF NOT EXISTS):
--    主模型(model_id)不足时启用兜底/辅助模型(fallback_model_id,可空)
-- ------------------------------------------------------------
SET @add_ai_fallback := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `sys_family_ai_feature` ADD COLUMN `fallback_model_id` BIGINT DEFAULT NULL COMMENT ''兜底/辅助模型 id(可空;主模型不足时启用)'' AFTER `model_id`',
    'SELECT ''skip: ai fallback_model_id already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_family_ai_feature' AND COLUMN_NAME = 'fallback_model_id'
);
PREPARE add_ai_fallback_stmt FROM @add_ai_fallback;
EXECUTE add_ai_fallback_stmt;
DEALLOCATE PREPARE add_ai_fallback_stmt;

-- 二、迁移既有找物/放物绑定(保持「本地优先→LLM 兜底」现行为无损):
--   model_id 指向 LLM 的行 → fallback_model_id = model_id,model_id = 该家庭 LOCAL 模型 id;
--   model_id 指向 LOCAL 的行 → 保持不动(兜底 null)。幂等:跑过后 model_id 已指向 LOCAL,不再命中 LLM 条件。
-- ------------------------------------------------------------
UPDATE `sys_family_ai_feature` f
SET f.`fallback_model_id` = f.`model_id`,
    f.`model_id` = (
        SELECT l.`id` FROM `sys_family_ai_model` l
        WHERE l.`family_id` = f.`family_id` AND l.`type` = 'LOCAL'
        ORDER BY l.`id` LIMIT 1
    )
WHERE f.`feature_code` IN ('ITEM_FIND', 'ITEM_PUT')
  AND f.`model_id` IS NOT NULL
  AND EXISTS (SELECT 1 FROM `sys_family_ai_model` m WHERE m.`id` = f.`model_id` AND m.`type` = 'LLM');

-- ------------------------------------------------------------
-- 三、sys_synonym 同义词表(全局可生长) + BUILTIN 种子(幂等)
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_synonym` (
  `id`         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `canonical`  VARCHAR(50) NOT NULL COMMENT '规范词(如 纸巾)',
  `alias`      VARCHAR(50) NOT NULL COMMENT '同义别名(如 手纸)',
  `source`     VARCHAR(20) NOT NULL DEFAULT 'BUILTIN' COMMENT '来源:BUILTIN/LLM/USER',
  `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_syn` (`canonical`, `alias`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='同义词表(全局可生长;录入联想+找物扩展共用)';

INSERT IGNORE INTO `sys_synonym` (`canonical`, `alias`, `source`) VALUES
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
-- 2026-09-09 V9.53 天气多源 provider:sys_weather_credential 加 provider + config_json
-- 一、加 provider 列(幂等):天气源标识 QWEATHER/OPENWEATHER/AMAP,既有行 DEFAULT 落 QWEATHER
-- ------------------------------------------------------------
SET @add_wc_provider := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `sys_weather_credential` ADD COLUMN `provider` VARCHAR(20) NOT NULL DEFAULT ''QWEATHER'' COMMENT ''天气源:QWEATHER/OPENWEATHER/AMAP'' AFTER `name`',
    'SELECT ''skip: weather provider already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_weather_credential' AND COLUMN_NAME = 'provider'
);
PREPARE add_wc_provider_stmt FROM @add_wc_provider;
EXECUTE add_wc_provider_stmt;
DEALLOCATE PREPARE add_wc_provider_stmt;

-- 二、加 config_json 列(幂等):非和风天气源凭证(ENC 加密 JSON,如 {"apiKey":"..."})
-- ------------------------------------------------------------
SET @add_wc_cfg := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `sys_weather_credential` ADD COLUMN `config_json` TEXT DEFAULT NULL COMMENT ''非和风天气源凭证(ENC 加密 JSON)'' AFTER `private_key`',
    'SELECT ''skip: weather config_json already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_weather_credential' AND COLUMN_NAME = 'config_json'
);
PREPARE add_wc_cfg_stmt FROM @add_wc_cfg;
EXECUTE add_wc_cfg_stmt;
DEALLOCATE PREPARE add_wc_cfg_stmt;

-- ------------------------------------------------------------
-- 2026-09-16 V9.67 小游戏模块:家庭共养植物(family_plant)+ 首页模块种子(植物养殖)
-- 一、家庭共养植物表(全家一棵,实时养成;幂等)
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `family_plant` (
  `id`               BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`        BIGINT      NOT NULL COMMENT '所属家庭ID',
  `species`          VARCHAR(20) NOT NULL DEFAULT 'SUNFLOWER' COMMENT '品种:SUNFLOWER向日葵/ROSE玫瑰/SUCCULENT多肉',
  `planted_at`       DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '种植时间',
  `last_watered_at`  DATETIME    DEFAULT NULL COMMENT '上次浇水时间',
  `last_sun_at`      DATETIME    DEFAULT NULL COMMENT '上次晒太阳时间',
  `water_count`      INT         NOT NULL DEFAULT 0 COMMENT '累计浇水次数',
  `sun_count`        INT         NOT NULL DEFAULT 0 COMMENT '累计晒太阳次数',
  `harvest_count`    INT         NOT NULL DEFAULT 0 COMMENT '累计收获次数',
  `created_by`       BIGINT      NOT NULL COMMENT '创建人ID',
  `created_at`       DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`       DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_family` (`family_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭共养植物表';

-- 二、首页模块种子(植物养殖);sys_home_module 无 (code,family_id=NULL) 唯一约束兜底,NULL 可重复,用 NOT EXISTS 防重
-- ------------------------------------------------------------
INSERT INTO `sys_home_module` (`code`, `title`, `icon`, `path`, `category`, `position`, `sort_order`, `enabled`)
SELECT 'plant', '植物养殖', 'icon-plant', '/tools/plant', 'life', 'left', 16, 1
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `sys_home_module` WHERE `code` = 'plant' AND `family_id` IS NULL);

-- ------------------------------------------------------------
-- 2026-09-16 V9.68 植物养殖细化:营养/天气/积分/家庭交互/成长日志 + 迁移到小游戏模块(/tools/plant)
-- 一、family_plant 新增营养与天气修正相关列(幂等,含新增库跳过逻辑)
-- ------------------------------------------------------------
SET @add_plant_fert := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `family_plant` ADD COLUMN `last_fertilized_at` DATETIME DEFAULT NULL COMMENT ''上次施肥时间'' AFTER `last_sun_at`',
    'SELECT ''skip: last_fertilized_at exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_plant' AND COLUMN_NAME = 'last_fertilized_at'
);
PREPARE add_plant_fert_stmt FROM @add_plant_fert;
EXECUTE add_plant_fert_stmt;
DEALLOCATE PREPARE add_plant_fert_stmt;

SET @add_plant_fertcnt := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `family_plant` ADD COLUMN `fertilize_count` INT NOT NULL DEFAULT 0 COMMENT ''累计施肥次数'' AFTER `sun_count`',
    'SELECT ''skip: fertilize_count exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_plant' AND COLUMN_NAME = 'fertilize_count'
);
PREPARE add_plant_fertcnt_stmt FROM @add_plant_fertcnt;
EXECUTE add_plant_fertcnt_stmt;
DEALLOCATE PREPARE add_plant_fertcnt_stmt;

SET @add_plant_boost := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `family_plant` ADD COLUMN `care_boost_minutes` INT NOT NULL DEFAULT 0 COMMENT ''累计照料加成(分钟,已按天气修正,收获清零)'' AFTER `harvest_count`',
    'SELECT ''skip: care_boost_minutes exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_plant' AND COLUMN_NAME = 'care_boost_minutes'
);
PREPARE add_plant_boost_stmt FROM @add_plant_boost;
EXECUTE add_plant_boost_stmt;
DEALLOCATE PREPARE add_plant_boost_stmt;

-- 二、植物成长日志表(家庭内容 + 交互时间线;幂等)
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `family_plant_log` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`  BIGINT       NOT NULL COMMENT '所属家庭ID',
  `user_id`    BIGINT       NOT NULL COMMENT '操作人ID',
  `action`     VARCHAR(20)  NOT NULL COMMENT '动作:PLANT/WATER/SUN/FERTILIZE/HARVEST',
  `message`    VARCHAR(200) DEFAULT NULL COMMENT '成员寄语(可选)',
  `detail`     VARCHAR(200) DEFAULT NULL COMMENT '系统描述文案',
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_family_created` (`family_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='植物成长日志表';

-- 三、首页模块路径迁移 /plant → /tools/plant(迁入小游戏模块)
-- ------------------------------------------------------------
UPDATE `sys_home_module` SET `path` = '/tools/plant' WHERE `code` = 'plant' AND `path` = '/plant';

-- ------------------------------------------------------------
-- 2026-09-16 V9.69 小游戏模块:家庭游戏库(game_info)+ 小游戏入口种子 + 植物养殖改名「花园」并迁入小游戏页
-- 一、家庭小游戏表(导入 .swf,家庭隔离,幂等)
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `game_info` (
  `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`   BIGINT       NOT NULL COMMENT '所属家庭ID',
  `user_id`     BIGINT       NOT NULL COMMENT '导入人ID',
  `name`        VARCHAR(100) NOT NULL COMMENT '游戏名',
  `description` VARCHAR(500) DEFAULT NULL COMMENT '描述',
  `type`        VARCHAR(20)  NOT NULL DEFAULT 'SWF' COMMENT '类型:SWF/GBA(预留)',
  `file_url`    VARCHAR(500) NOT NULL COMMENT '文件URL(/files/games/...)',
  `status`      VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' COMMENT '状态:ACTIVE启用/DISABLED禁用',
  `deleted`     TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除',
  `created_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_family_created` (`family_id`, `deleted`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭小游戏表';

-- 二、首页模块种子(小游戏,content 组末尾 sort_order=21);NOT EXISTS 防重
-- ------------------------------------------------------------
INSERT INTO `sys_home_module` (`code`, `title`, `icon`, `path`, `category`, `position`, `sort_order`, `enabled`)
SELECT 'games', '小游戏', 'icon-games', '/games', 'content', 'left', 21, 1
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `sys_home_module` WHERE `code` = 'games' AND `family_id` IS NULL);

-- 三、植物养殖改名「花园」并从侧栏隐藏(迁入小游戏页,作为花园卡片)
-- ------------------------------------------------------------
UPDATE `sys_home_module` SET `title` = '花园', `enabled` = 0 WHERE `code` = 'plant' AND `family_id` IS NULL;

-- ------------------------------------------------------------
-- 2026-09-17 V9.70 积分获取规则:家长配置各功能能否得积分、得多少(幂等)
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `family_points_rule` (
  `id`           BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`    BIGINT      NOT NULL COMMENT '所属家庭ID',
  `feature_code` VARCHAR(40) NOT NULL COMMENT '功能code(checkin/blog/diary/photo/video/task/game_petlink/plant_water/plant_sun/plant_harvest)',
  `enabled`      TINYINT     NOT NULL DEFAULT 1 COMMENT '是否允许该功能获取积分:0关闭 1开启',
  `points`       INT         NOT NULL DEFAULT 0 COMMENT '每次/每单位获取积分(任务此项不生效)',
  `created_at`   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_family_feature` (`family_id`, `feature_code`),
  KEY `idx_family` (`family_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='积分获取规则表';

-- ------------------------------------------------------------
-- 2026-09-17 V9.71 开源组件台账:登记 + 版本检测 + 升级提示(幂等)
-- 一、台账表(NPM/MAVEN/SERVICE 三类;uk_type_ref 供种子幂等)
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_oss_component` (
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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='开源组件台账(登记+版本检测+升级提示)';

-- 二、字典种子(uk_group_value 幂等)
-- ------------------------------------------------------------
INSERT IGNORE INTO `sys_dict_item` (`dict_group`, `dict_value`, `meaning`) VALUES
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
('oss_integration', 'PLANNED',  '规划中');

-- 三、组件种子(uk_type_ref 幂等):前端 NPM 直接依赖 15 + 后端 Maven 显式依赖 6 + 独立服务 3
-- ------------------------------------------------------------
INSERT IGNORE INTO `sys_oss_component` (`name`, `component_type`, `package_ref`, `current_version`, `license`, `repo_url`, `purpose`, `integration_status`) VALUES
('Vue', 'NPM', 'vue', '3.4.27', 'MIT', 'https://github.com/vuejs/core', '前端框架', 'FULL'),
('Vue Router', 'NPM', 'vue-router', '4.3.2', 'MIT', 'https://github.com/vuejs/router', '前端路由', 'FULL'),
('Pinia', 'NPM', 'pinia', '2.1.7', 'MIT', 'https://github.com/vuejs/pinia', '状态管理', 'FULL'),
('Vue I18n', 'NPM', 'vue-i18n', '9.14.4', 'MIT', 'https://github.com/intlify/vue-i18n', '中英双语', 'FULL'),
('Element Plus', 'NPM', 'element-plus', '2.7.3', 'MIT', 'https://github.com/element-plus/element-plus', 'UI 组件库', 'FULL'),
('Element Plus Icons', 'NPM', '@element-plus/icons-vue', '2.3.1', 'MIT', 'https://github.com/element-plus/element-plus-icons', '图标', 'FULL'),
('Axios', 'NPM', 'axios', '1.7.2', 'MIT', 'https://github.com/axios/axios', 'HTTP 客户端', 'FULL'),
('GSAP', 'NPM', 'gsap', '3.15.0', 'Standard', 'https://github.com/greensock/GSAP', '动画引擎', 'FULL'),
('Three.js', 'NPM', 'three', '0.186.0', 'MIT', 'https://github.com/mrdoob/three.js', '3D 光影实验台', 'FULL'),
('epub.js', 'NPM', 'epubjs', '0.3.93', 'BSD-2-Clause', 'https://github.com/futurepress/epub.js', '书架 EPUB 阅读器', 'FULL'),
('PDF.js', 'NPM', 'pdfjs-dist', '6.3.289', 'Apache-2.0', 'https://github.com/mozilla/pdf.js', 'PDF 查看器/户型图底图', 'FULL'),
('simple-mind-map', 'NPM', 'simple-mind-map', '0.14.0', 'MIT', 'https://github.com/wanglin2/mind-map', '工具箱脑图设计', 'FULL'),
('Marked', 'NPM', 'marked', '18.0.9', 'MIT', 'https://github.com/markedjs/marked', 'Markdown 渲染', 'FULL'),
('DOMPurify', 'NPM', 'dompurify', '3.4.17', 'Apache-2.0', 'https://github.com/cure53/DOMPurify', '博客正文 Markdown 渲染消毒(防存储型 XSS)', 'FULL'),
('QWeather Icons', 'NPM', 'qweather-icons', '1.8.0', 'MIT', 'https://github.com/qwd/Icons', '天气图标字体', 'FULL'),
('Ruffle (Flash 播放器)', 'NPM', '@ruffle-rs/ruffle', '0.6.0', 'MIT/Apache-2.0', 'https://github.com/ruffle-rs/ruffle', '放映厅/小游戏 Flash 播放', 'FULL'),
('EmulatorJS (GBA 模拟器)', 'NPM', '@emulatorjs/emulatorjs', '4.2.3', 'GPL-3.0', 'https://github.com/EmulatorJS/EmulatorJS', '小游戏 GBA/FC 等复古游戏模拟', 'FULL'),
('Spring Boot', 'MAVEN', 'org.springframework.boot:spring-boot-starter-parent', '3.5.16', 'Apache-2.0', 'https://github.com/spring-projects/spring-boot', '后端框架', 'FULL'),
('MyBatis-Plus', 'MAVEN', 'com.baomidou:mybatis-plus-spring-boot3-starter', '3.5.5', 'Apache-2.0', 'https://github.com/baomidou/mybatis-plus', 'ORM', 'FULL'),
('Hutool', 'MAVEN', 'cn.hutool:hutool-all', '5.8.27', 'MulanPSL-2.0', 'https://github.com/dromara/hutool', '工具库(农历/文本等)', 'FULL'),
('JJWT', 'MAVEN', 'io.jsonwebtoken:jjwt-api', '0.12.5', 'Apache-2.0', 'https://github.com/jwtk/jjwt', 'JWT 双 token', 'FULL'),
('Knife4j', 'MAVEN', 'com.github.xiaoymin:knife4j-openapi3-jakarta-spring-boot-starter', '4.5.0', 'Apache-2.0', 'https://github.com/xiaoymin/knife4j', '接口文档', 'FULL'),
('mp3agic', 'MAVEN', 'com.mpatric:mp3agic', '0.9.1', 'MIT', 'https://github.com/mpatric/mp3agic', '音乐元数据解析', 'FULL'),
('Nextcloud', 'SERVICE', 'nextcloud/server', NULL, 'AGPL-3.0', 'https://github.com/nextcloud/server', 'WebDAV/Nextcloud 存储后端', 'PARTIAL'),
('Jellyfin', 'SERVICE', 'jellyfin/jellyfin', NULL, 'GPL-2.0', 'https://github.com/jellyfin/jellyfin', '放映厅媒体引擎(规划)', 'PLANNED'),
('Home Assistant', 'SERVICE', 'home-assistant/core', NULL, 'Apache-2.0', 'https://github.com/home-assistant/core', '智能家居中控(规划)', 'PLANNED');

-- 2026-09-17 V9.72 报表表前缀规范化(report_) + AI 调用统计:
--   新增 report_ai(家庭 AI 调用日志);重命名 sys_weather_log→report_weather、sys_operation_log→report_system
--   (RENAME 用 information_schema 守卫,旧表不存在则跳过,幂等且保留数据)
-- 一、新增 report_ai
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `report_ai` (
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

-- 二、重命名天气日志表 → report_weather(旧表存在才执行)
-- ------------------------------------------------------------
SET @tbl := (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'sys_weather_log');
SET @sql := IF(@tbl > 0, 'RENAME TABLE `sys_weather_log` TO `report_weather`', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 三、重命名系统操作日志表 → report_system(旧表存在才执行)
-- ------------------------------------------------------------
SET @tbl := (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'sys_operation_log');
SET @sql := IF(@tbl > 0, 'RENAME TABLE `sys_operation_log` TO `report_system`', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ------------------------------------------------------------
-- V9.76 开源组件台账升级闸门化:sys_oss_component 新增 7 列
--   managed_by/deploy_type/assess_json/assessed_at/vuln_count/vuln_severity/last_vuln_scan_at
--   用 information_schema 守卫(managed_by 不存在才整体加,幂等);NPM/MAVEN 置 RENOVATE
-- ------------------------------------------------------------
SET @has := (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'sys_oss_component' AND column_name = 'managed_by');
SET @sql := IF(@has = 0,
  'ALTER TABLE `sys_oss_component` ADD COLUMN `managed_by` VARCHAR(20) NOT NULL DEFAULT ''INTERNAL'' AFTER `status`, ADD COLUMN `deploy_type` VARCHAR(20) DEFAULT NULL AFTER `managed_by`, ADD COLUMN `assess_json` TEXT DEFAULT NULL AFTER `deploy_type`, ADD COLUMN `assessed_at` DATETIME DEFAULT NULL AFTER `assess_json`, ADD COLUMN `vuln_count` INT DEFAULT NULL AFTER `assessed_at`, ADD COLUMN `vuln_severity` VARCHAR(20) DEFAULT NULL AFTER `vuln_count`, ADD COLUMN `last_vuln_scan_at` DATETIME DEFAULT NULL AFTER `vuln_severity`',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

UPDATE `sys_oss_component` SET `managed_by` = 'RENOVATE' WHERE `component_type` IN ('NPM','MAVEN');

-- ------------------------------------------------------------
-- V9.79 食材录入增加存入时间与保质期:family_item 新增 3 列
--   stored_at(存入时间)/shelf_life(保质期数值)/shelf_life_unit(HOUR/DAY/MONTH)
--   用 information_schema 守卫(stored_at 不存在才整体加,幂等)
-- ------------------------------------------------------------
SET @has := (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'family_item' AND column_name = 'stored_at');
SET @sql := IF(@has = 0,
  'ALTER TABLE `family_item` ADD COLUMN `stored_at` DATETIME DEFAULT NULL COMMENT ''存入时间(食材,默认录入时)'' AFTER `note`, ADD COLUMN `shelf_life` INT DEFAULT NULL COMMENT ''保质期数值(食材)'' AFTER `stored_at`, ADD COLUMN `shelf_life_unit` VARCHAR(10) DEFAULT NULL COMMENT ''保质期单位:HOUR小时/DAY天/MONTH月(食材,录入默认天)'' AFTER `shelf_life`',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ------------------------------------------------------------
-- V9.91 ops:view 归还系统级:从 OWNER 家庭角色授权中摘除(2026-09-24)
--   历史种子「OWNER 拥有全部权限」把系统级 ops:view 也发给了家长,而 OpsAccessFilter 只认
--   系统级 OPS 角色绑定(family_id=NULL)→ 家长权限数组含 ops:view 却访问 /api/ops/** 被 403,
--   现象是侧栏拉开源组件可升级数、每个页面弹一次「无权限访问」。
--   幂等:无匹配行时 DELETE 影响 0 行;后端鉴权不受影响(hasPermission 对 OWNER 恒真)。
-- ------------------------------------------------------------
DELETE ra FROM `sys_role_auth` ra
JOIN `sys_role` r ON r.id = ra.role_id
JOIN `sys_auth` a ON a.id = ra.auth_id
WHERE r.role_code = 'OWNER' AND a.auth_code = 'ops:view';

-- ------------------------------------------------------------
-- V9.91(二) 运维账号补「系统级」OPS 角色绑定(2026-09-24)
--   countOpsRole / AuthService.isOps / OpsAccessFilter 均要求 family_id IS NULL,
--   而历史种子只建了带家庭占位的绑定 → 运维账号自己 isOps 也是 false(运维页按「家长」渲染、
--   不显示系统级标签)。补一条 family_id=NULL 的绑定,登录仍走占位绑定解析 role=OPS。
--   NOT EXISTS 守卫保证幂等:NULL 在 uk_user_role_family 里不去重,无守卫会重复插入。
-- ------------------------------------------------------------
INSERT INTO `sys_user_role` (`user_id`, `role_id`, `family_id`)
SELECT DISTINCT ur.user_id, ur.role_id, NULL
FROM `sys_user_role` ur
JOIN `sys_role` r ON r.id = ur.role_id
WHERE r.role_code = 'OPS'
  AND ur.family_id IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM `sys_user_role` x
                  WHERE x.user_id = ur.user_id AND x.role_id = ur.role_id AND x.family_id IS NULL);

-- ------------------------------------------------------------
-- V9.98 家庭保险箱(密码管理器 / 账号密码保管箱,2026-09-28)
--   S1 落地:family_vault_item 表 + AES-GCM 密文存储(盐值 sys_parameter.aes-salt)+ 操作审计。
--   密文列 password_enc 只出库内,列表接口仅回掩码;明文只在「揭示密码」接口解密返回并写操作日志。
--   全部语句幂等(表 CREATE IF NOT EXISTS / 授权与模块 NOT EXISTS / 字典 INSERT IGNORE),
--   可重复执行;schema.sql 为全量版,本段供已部署库增量升级。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `family_vault_item` (
  `id`           BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`    BIGINT        NOT NULL COMMENT '所属家庭ID',
  `name`         VARCHAR(100)  NOT NULL COMMENT '条目名称(如:家庭网盘)',
  `category`     VARCHAR(30)   NOT NULL DEFAULT 'OTHER' COMMENT '分类: SITE网站/APP应用/BANK银行卡/DEVICE设备/WIFI无线网络/SOCIAL社交/OTHER其他',
  `username`     VARCHAR(200)  DEFAULT NULL COMMENT '账号/用户名',
  `password_enc` VARCHAR(1024) DEFAULT NULL COMMENT '密码密文 ENC(...)(AES-GCM,盐值 sys_parameter.aes-salt)',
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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭保险箱条目(账号密码保管箱)';

-- 权限码:uk_auth_code 唯一,INSERT IGNORE 幂等
INSERT IGNORE INTO `sys_auth` (`auth_code`, `auth_name`, `module`, `description`) VALUES
('vault:view',   '查看保险箱', 'VAULT', '查看账号密码条目(受可见范围限制)'),
('vault:manage', '管理保险箱', 'VAULT', '新增/修改/删除账号密码条目');

-- 角色授权:OWNER 由「全量减去 ops:view」的既有规则覆盖(此处补 OWNER 以防历史库已跑过那条 INSERT);
-- MEMBER/CHILD 纳入保险箱读写,GUEST 不给(仅浏览公开内容)。NOT EXISTS 守卫保证幂等。
INSERT INTO `sys_role_auth` (`role_id`, `auth_id`)
SELECT r.id, a.id FROM `sys_role` r JOIN `sys_auth` a
WHERE r.role_code IN ('OWNER', 'MEMBER', 'CHILD')
  AND a.auth_code IN ('vault:view', 'vault:manage')
  AND NOT EXISTS (SELECT 1 FROM `sys_role_auth` x WHERE x.role_id = r.id AND x.auth_id = a.id);

-- 字典:分类下拉(uk_group_value 唯一,INSERT IGNORE 幂等)
INSERT IGNORE INTO `sys_dict_item` (`dict_group`, `dict_value`, `meaning`) VALUES
('vault_category', 'SITE',   '网站'),
('vault_category', 'APP',    '应用'),
('vault_category', 'BANK',   '银行卡'),
('vault_category', 'SOCIAL', '社交'),
('vault_category', 'DEVICE', '设备'),
('vault_category', 'WIFI',   '无线网络'),
('vault_category', 'OTHER',  '其他');

-- 首页模块:保险箱入口(生活组,sort 17);sys_home_module 无唯一约束兜底,用 NOT EXISTS 防重
INSERT INTO `sys_home_module` (`code`, `title`, `icon`, `path`, `category`, `position`, `sort_order`, `enabled`)
SELECT 'vault', '保险箱', 'icon-vault', '/vault', 'life', 'left', 17, 1
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `sys_home_module` WHERE `code` = 'vault' AND `family_id` IS NULL);

-- ------------------------------------------------------------
-- V9.101 家庭贷款记录(2026-09-28)
--   family_loan(真实贷款登记) + family_loan_event(事件时间轴:利率调整/提前还款),
--   还款流水由前端按事件重算(utils/loan.js loanLedger);工具箱子页,不新增首页模块。
--   全部语句幂等(表 CREATE IF NOT EXISTS / 授权 NOT EXISTS / 字典 INSERT IGNORE),可重复执行。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `family_loan` (
  `id`             BIGINT         NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`      BIGINT         NOT NULL COMMENT '所属家庭ID',
  `name`           VARCHAR(100)   NOT NULL COMMENT '贷款名称(如:建行房贷)',
  `channel`        VARCHAR(20)    NOT NULL DEFAULT 'OTHER' COMMENT '资金渠道: COMMERCIAL商业贷款/FUND公积金贷款/OTHER其他',
  `method`         VARCHAR(30)    NOT NULL DEFAULT 'EQUAL_INSTALLMENT' COMMENT '还款方式: EQUAL_INSTALLMENT等额本息/EQUAL_PRINCIPAL等额本金',
  `amount`         DECIMAL(14, 2) NOT NULL COMMENT '贷款本金(元)',
  `months`         INT            NOT NULL COMMENT '还款期数(月)',
  `loan_date`      DATE           DEFAULT NULL COMMENT '放款日(可空;与首期还款日一起推出首期计息天数)',
  `first_pay_date` DATE           DEFAULT NULL COMMENT '首期还款日(可空;期次换算真实年月与推算已还期数)',
  `first_payment`  DECIMAL(14, 2) DEFAULT NULL COMMENT '首期还款额(元,可空;空=按整月口径推算)',
  `rate`           DECIMAL(6, 4)  NOT NULL COMMENT '初始年利率(%)',
  `group_name`     VARCHAR(100)   DEFAULT NULL COMMENT '贷款组名称(选填;同组贷款合并展示合计,如商贷+公积金同填「组合贷」)',
  `note`           VARCHAR(500)   DEFAULT NULL COMMENT '备注',
  `created_by`     BIGINT         NOT NULL COMMENT '创建人ID',
  `deleted`        TINYINT        NOT NULL DEFAULT 0 COMMENT '逻辑删除: 0正常/1已删除',
  `created_at`     DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`     DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  KEY `idx_family_created` (`family_id`, `deleted`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭贷款记录(真实贷款登记)';

CREATE TABLE IF NOT EXISTS `family_loan_event` (
  `id`               BIGINT         NOT NULL AUTO_INCREMENT COMMENT '主键',
  `loan_id`          BIGINT         NOT NULL COMMENT '所属贷款ID(family_loan.id)',
  `effective_period` INT            NOT NULL COMMENT '生效期次:在第N期还款之后生效',
  `type`             VARCHAR(20)    NOT NULL COMMENT '事件类型: RATE_CHANGE利率调整/PREPAY提前还款',
  `rate`             DECIMAL(6, 4)  DEFAULT NULL COMMENT '调整后的年利率(%)(RATE_CHANGE时有效)',
  `amount`           DECIMAL(14, 2) DEFAULT NULL COMMENT '提前还款金额(元)(PREPAY时有效)',
  `strategy`         VARCHAR(20)    DEFAULT NULL COMMENT '提前还款处理: SHORTEN缩短年限/REDUCE减少月供',
  `note`             VARCHAR(500)   DEFAULT NULL COMMENT '备注',
  `created_at`       DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  KEY `idx_loan` (`loan_id`, `effective_period`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭贷款事件时间轴(利率调整/提前还款)';

-- 权限码:uk_auth_code 唯一,INSERT IGNORE 幂等
INSERT IGNORE INTO `sys_auth` (`auth_code`, `auth_name`, `module`, `description`) VALUES
('loan:view',   '查看贷款记录', 'LOAN', '查看家庭贷款与还款流水'),
('loan:manage', '管理贷款记录', 'LOAN', '新增/修改/删除贷款、利率调整与提前还款事件');

-- 角色授权:OWNER 由「全量减去 ops:view」的既有规则覆盖(此处补 OWNER 以防历史库已跑过那条 INSERT);
-- MEMBER/CHILD 读写家庭贷款,GUEST 不给。NOT EXISTS 守卫保证幂等。
INSERT INTO `sys_role_auth` (`role_id`, `auth_id`)
SELECT r.id, a.id FROM `sys_role` r JOIN `sys_auth` a
WHERE r.role_code IN ('OWNER', 'MEMBER', 'CHILD')
  AND a.auth_code IN ('loan:view', 'loan:manage')
  AND NOT EXISTS (SELECT 1 FROM `sys_role_auth` x WHERE x.role_id = r.id AND x.auth_id = a.id);

-- 字典:渠道/还款方式/事件类型/提前还款处理(uk_group_value 唯一,INSERT IGNORE 幂等)
INSERT IGNORE INTO `sys_dict_item` (`dict_group`, `dict_value`, `meaning`) VALUES
('loan_channel', 'COMMERCIAL', '商业贷款'),
('loan_channel', 'FUND',       '公积金贷款'),
('loan_channel', 'OTHER',      '其他贷款'),
('loan_method', 'EQUAL_INSTALLMENT', '等额本息'),
('loan_method', 'EQUAL_PRINCIPAL',   '等额本金'),
('loan_event_type', 'RATE_CHANGE', '利率调整'),
('loan_event_type', 'PREPAY',      '提前还款'),
('loan_prepay_strategy', 'SHORTEN', '缩短年限（月供不变）'),
('loan_prepay_strategy', 'REDUCE',  '减少月供（期限不变）');
-- ------------------------------------------------------------
-- V9.102 贷款组 + 事件触发时间(2026-09-28)
--   family_loan 加 group_name(同组贷款前端合并展示合计,如商贷+公积金同填「组合贷」)。
--   MySQL 8 无 ADD COLUMN IF NOT EXISTS,用 information_schema 条件 + prepared statement 幂等。
-- ------------------------------------------------------------
SET @has_group_name := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_loan' AND COLUMN_NAME = 'group_name');
SET @ddl := IF(@has_group_name = 0,
  "ALTER TABLE `family_loan` ADD COLUMN `group_name` VARCHAR(100) DEFAULT NULL COMMENT '贷款组名称(选填;同组贷款合并展示合计,如商贷+公积金同填「组合贷」)' AFTER `rate`",
  'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ------------------------------------------------------------
-- V9.103 事件触发日落库(2026-09-28)
--   family_loan_event 加 trigger_date:填了事件时间的记录,流水线上重新拖拽时弹编辑重新确认日期;
--   没填的只挪生效期次(前端据此判断,故必须落库)。此列只作录入日期的留存,还款流水不读它。
--   MySQL 8 无 ADD COLUMN IF NOT EXISTS,用 information_schema 条件 + prepared statement 幂等。
-- ------------------------------------------------------------
SET @has_trigger_date := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_loan_event' AND COLUMN_NAME = 'trigger_date');
SET @ddl := IF(@has_trigger_date = 0,
  "ALTER TABLE `family_loan_event` ADD COLUMN `trigger_date` DATE DEFAULT NULL COMMENT '事件触发日(选填;与生效期次互为表述,重新拖拽时据它确认日期)' AFTER `effective_period`",
  'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- ------------------------------------------------------------
-- V9.104 保险箱入口移到工具箱上方(2026-09-28)
--   生活组排序调整为 …家谱 14 → 保险箱 15 → 工具箱 16 → 花园 17(V9.98 时保险箱落在组尾 17)。
--   按 code 定位全局行(family_id IS NULL,与模块种子的守卫口径一致);带 sort_order 守卫,重复执行无害。
--   ⚠ 直改 DB 后 HomeModuleService 的全局内存缓存不失效,须重启后端(或走模块管理接口触发 evict)才生效。
-- ------------------------------------------------------------
UPDATE `sys_home_module` SET `sort_order` = 15 WHERE `code` = 'vault' AND `family_id` IS NULL AND `sort_order` <> 15;
UPDATE `sys_home_module` SET `sort_order` = 16 WHERE `code` = 'tools' AND `family_id` IS NULL AND `sort_order` <> 16;
UPDATE `sys_home_module` SET `sort_order` = 17 WHERE `code` = 'plant' AND `family_id` IS NULL AND `sort_order` <> 17;

-- ------------------------------------------------------------
-- V9.106 放映厅媒体引擎接入(2026-09-29)
--   sys_media_server:每家庭一条配置(媒体服务器地址/账号/密码 ENC),ihomy 只调其 REST API,
--   视频流量由客户端直连,不经 ihomy 后端。password 走 ParameterService.encrypt 落库。
--   配置表按家庭唯一且不做逻辑删除,故不带 deleted 列(避免 uk_family 与软删互斥)。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_media_server` (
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

-- 引擎类型字典
INSERT IGNORE INTO `sys_dict_item` (`dict_group`, `dict_value`, `meaning`) VALUES
('media_server_type', 'JELLYFIN', 'Jellyfin'),
('media_server_type', 'EMBY',     'Emby');

-- 开源组件台账:Jellyfin 由「规划」转「部分集成」(API 集成 + 界面自建,转码/字幕轨未接),补版本号
UPDATE `sys_oss_component` SET `current_version` = '10.9.11',
       `purpose` = '放映厅媒体引擎(刮削/转码/TV 客户端;API 集成,界面自建)',
       `integration_status` = 'PARTIAL'
 WHERE `component_type` = 'SERVICE' AND `package_ref` = 'jellyfin/jellyfin'
   AND (`integration_status` <> 'PARTIAL' OR `current_version` IS NULL);

-- ------------------------------------------------------------
-- V9.107 放映厅 S4 打磨(2026-09-29)
--   sys_media_user_config:成员在媒体服务器上的个人账号,用于「各自续看」
--   (网页/详情/续看/进度按当前登录成员取账号;没配的成员沿用家庭账号,即全家共用一份进度)。
--   password 存 ENC 密文,按「家庭 + 成员」唯一且不做逻辑删除。
--   hls.js:浏览器放不了的片源(如 HEVC/10bit)回退到媒体服务器 HLS 转码流的播放库,入开源台账。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_media_user_config` (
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

INSERT IGNORE INTO `sys_oss_component`
  (`name`, `component_type`, `package_ref`, `current_version`, `license`, `repo_url`, `purpose`, `integration_status`, `managed_by`) VALUES
('hls.js', 'NPM', 'hls.js', '1.7.3', 'Apache-2.0', 'https://github.com/video-dev/hls.js', '放映厅 HLS 播放(浏览器放不了的片源回退转码流)', 'FULL', 'RENOVATE');

-- Jellyfin 台账:转码(HLS 回退)与字幕轨已接通,说明同步(Emby 实测与 NAS 上线仍未做,状态维持 PARTIAL)
UPDATE `sys_oss_component` SET `purpose` = '放映厅媒体引擎(刮削/转码/字幕轨/TV 客户端;API 集成,界面自建)'
 WHERE `component_type` = 'SERVICE' AND `package_ref` = 'jellyfin/jellyfin'
   AND `purpose` <> '放映厅媒体引擎(刮削/转码/字幕轨/TV 客户端;API 集成,界面自建)';

-- ------------------------------------------------------------
-- V9.109 开源组件 SERVICE 当前版本自动探测(2026-09-29)
--   sys_oss_component 新增 5 列:probe_type/probe_url/probe_token/probed_at/probe_message
--   探测方式 NEXTCLOUD_STATUS(站点 /status.php)/ JELLYFIN_INFO(/System/Info/Public)/
--   HA_CONFIG(/api/config,需令牌);probe_url 留空=自动取已接入配置里的服务地址
--   (Nextcloud 取 sys_storage_device 的 NEXTCLOUD 设备并剥掉 /remote.php/dav 回站点根,
--    Jellyfin 取 sys_media_server.server_url)。探测结果只回写 current_version,
--   失败保留管理员手工值。information_schema 守卫(probe_type 不存在才整体加,幂等)
-- ------------------------------------------------------------
SET @has := (SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'sys_oss_component' AND column_name = 'probe_type');
SET @sql := IF(@has = 0,
  'ALTER TABLE `sys_oss_component` ADD COLUMN `probe_type` VARCHAR(20) DEFAULT NULL AFTER `deploy_type`, ADD COLUMN `probe_url` VARCHAR(255) DEFAULT NULL AFTER `probe_type`, ADD COLUMN `probe_token` VARCHAR(255) DEFAULT NULL AFTER `probe_url`, ADD COLUMN `probed_at` DATETIME DEFAULT NULL AFTER `probe_token`, ADD COLUMN `probe_message` VARCHAR(255) DEFAULT NULL AFTER `probed_at`',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- SERVICE 当前版本探测方式种子(Nextcloud/Jellyfin 免令牌,HA 需令牌)
UPDATE `sys_oss_component` SET `probe_type` = 'NEXTCLOUD_STATUS' WHERE `component_type` = 'SERVICE' AND `package_ref` = 'nextcloud/server';
UPDATE `sys_oss_component` SET `probe_type` = 'JELLYFIN_INFO'    WHERE `component_type` = 'SERVICE' AND `package_ref` = 'jellyfin/jellyfin';
UPDATE `sys_oss_component` SET `probe_type` = 'HA_CONFIG'        WHERE `component_type` = 'SERVICE' AND `package_ref` = 'home-assistant/core';

-- ------------------------------------------------------------
-- V9.110 补登测试依赖(2026-09-29):前后端自动化测试骨架引入的两个直接依赖
--   Vitest(NPM,前端 utils 纯逻辑单测)/ spring-boot-starter-test(MAVEN,后端 JUnit5+AssertJ)
--   uk_type_ref 幂等
-- ------------------------------------------------------------
INSERT IGNORE INTO `sys_oss_component` (`name`, `component_type`, `package_ref`, `current_version`, `license`, `repo_url`, `purpose`, `integration_status`) VALUES
('Vitest', 'NPM', 'vitest', '2.1.9', 'MIT', 'https://github.com/vitest-dev/vitest', '前端单元测试(utils 纯逻辑)', 'FULL'),
('Spring Boot Test', 'MAVEN', 'org.springframework.boot:spring-boot-starter-test', '3.5.16', 'Apache-2.0', 'https://github.com/spring-projects/spring-boot', '后端单元测试(JUnit5/AssertJ)', 'FULL');

-- ------------------------------------------------------------
-- V10.1 首登强制改密(2026-09-29)
--   sys_user 加 must_change_password:公开仓库 schema.sql 里的种子账号(admin/ops)哈希可离线爆破,
--   标记为 1 后首次登录必须改密,改密前访问令牌被 JwtAuthenticationFilter 限制为只能改密/登出。
--   MySQL 8 无 ADD COLUMN IF NOT EXISTS,用 information_schema 条件 + prepared statement 幂等。
--   回填:仅现状仍等于 schema.sql 种子哈希的 admin/ops 才置 1(已被改过密码的账户不动)。
-- ------------------------------------------------------------
SET @has_mcp := (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_user' AND COLUMN_NAME = 'must_change_password');
SET @ddl := IF(@has_mcp = 0,
  "ALTER TABLE `sys_user` ADD COLUMN `must_change_password` TINYINT NOT NULL DEFAULT 0 COMMENT '首登强制改密：1=需改密（种子账号，防默认密码滥用）' AFTER `is_fake`",
  'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

UPDATE `sys_user` SET `must_change_password` = 1
 WHERE `must_change_password` = 0
   AND `password` IN (
     '$2a$10$hZckSawNUXiKhncldpY78.W00HZjp8WC/XCBlL6Z8SXc9Y3wrIuIK',
     '$2a$10$EBR.GIYUae6QGVabdcEHKuXgVwuTT6Kz/KtnMTCzn0ND0gcepNvhK');

-- ------------------------------------------------------------
-- V10.2 列表查询复合索引补齐(2026-09-29)
--   消除以下列表接口的全表扫 + filesort(等值字段在前、排序字段在后):
--   family_notification 按 receiver_id 过滤 + created_at 排序(铃铛每次拉取)
--   content_comment      按 (content_type,content_id,deleted) 等值 + created_at 排序
--   family_points_order  按 user_id/family_id 过滤 + created_at 排序
--   family_task          按 family_id 过滤 + created_at 排序
--   family_reminder      按 family_id 过滤 + done/remind_time 排序
--   family_plan          按 family_id 过滤 + status/created_at 排序
--   content_wish         按 family_id 过滤 + status/created_at 排序
--   既有单列索引若被复合索引覆盖则同名重建;information_schema 守卫幂等
-- ------------------------------------------------------------
-- family_notification:新增复合索引(保留 idx_receiver_read 服务未读数查询)
SET @has := (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'family_notification' AND index_name = 'idx_receiver_created');
SET @sql := IF(@has = 0, 'ALTER TABLE `family_notification` ADD INDEX `idx_receiver_created` (`receiver_id`, `created_at`)', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- content_comment.idx_content → (content_type, content_id, deleted, created_at)
SET @has := (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'content_comment' AND index_name = 'idx_content' AND column_name = 'created_at');
SET @sql := IF(@has = 0, 'ALTER TABLE `content_comment` DROP INDEX `idx_content`, ADD INDEX `idx_content` (`content_type`, `content_id`, `deleted`, `created_at`)', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- family_points_order.idx_user → (user_id, created_at);idx_family → (family_id, created_at)
SET @has := (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'family_points_order' AND index_name = 'idx_user' AND column_name = 'created_at');
SET @sql := IF(@has = 0, 'ALTER TABLE `family_points_order` DROP INDEX `idx_user`, ADD INDEX `idx_user` (`user_id`, `created_at`)', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @has := (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'family_points_order' AND index_name = 'idx_family' AND column_name = 'created_at');
SET @sql := IF(@has = 0, 'ALTER TABLE `family_points_order` DROP INDEX `idx_family`, ADD INDEX `idx_family` (`family_id`, `created_at`)', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- family_task.idx_family → (family_id, created_at)
SET @has := (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'family_task' AND index_name = 'idx_family' AND column_name = 'created_at');
SET @sql := IF(@has = 0, 'ALTER TABLE `family_task` DROP INDEX `idx_family`, ADD INDEX `idx_family` (`family_id`, `created_at`)', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- family_reminder.idx_family → (family_id, done, remind_time)
SET @has := (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'family_reminder' AND index_name = 'idx_family' AND column_name = 'done');
SET @sql := IF(@has = 0, 'ALTER TABLE `family_reminder` DROP INDEX `idx_family`, ADD INDEX `idx_family` (`family_id`, `done`, `remind_time`)', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- family_plan.idx_family → (family_id, status, created_at DESC)(status 升序 + created_at 降序,混向须降序索引才免 filesort)
SET @has := (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'family_plan' AND index_name = 'idx_family' AND column_name = 'status');
SET @sql := IF(@has = 0, 'ALTER TABLE `family_plan` DROP INDEX `idx_family`, ADD INDEX `idx_family` (`family_id`, `status`, `created_at` DESC)', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- content_wish.idx_family → (family_id, status, created_at DESC)(同上,混向排序)
SET @has := (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'content_wish' AND index_name = 'idx_family' AND column_name = 'status');
SET @sql := IF(@has = 0, 'ALTER TABLE `content_wish` DROP INDEX `idx_family`, ADD INDEX `idx_family` (`family_id`, `status`, `created_at` DESC)', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ------------------------------------------------------------
-- V10.4 开源组件台账补登直接依赖 + 回填实际锁定版本(2026-09-30)
--   规则「每条直接依赖必须登记」此前有遗漏:NPM 漏 5 条 devDependencies、
--   MAVEN 漏 10 条(6 starter + mysql-connector-j + jjwt-impl/jackson + lombok)。
--   另有 6 条 NPM 的 current_version 填的是 package.json caret 区间下限而非实际锁定版本,按 package-lock.json 回填。
--   uk_type_ref 幂等;UPDATE 恒定值重跑无害。
-- ------------------------------------------------------------
INSERT IGNORE INTO `sys_oss_component` (`name`, `component_type`, `package_ref`, `current_version`, `license`, `repo_url`, `purpose`, `integration_status`) VALUES
('Vite', 'NPM', 'vite', '5.4.21', 'MIT', 'https://github.com/vitejs/vite', '前端构建工具', 'FULL'),
('@vitejs/plugin-vue', 'NPM', '@vitejs/plugin-vue', '5.2.4', 'MIT', 'https://github.com/vitejs/vite-plugin-vue', 'Vite 的 Vue 单文件组件支持', 'FULL'),
('unplugin-auto-import', 'NPM', 'unplugin-auto-import', '0.17.8', 'MIT', 'https://github.com/unplugin/unplugin-auto-import', '自动导入(Vue/Element Plus API)', 'FULL'),
('unplugin-vue-components', 'NPM', 'unplugin-vue-components', '0.27.5', 'MIT', 'https://github.com/unplugin/unplugin-vue-components', '组件自动注册(Element Plus 按需引入)', 'FULL'),
('vite-plugin-pwa', 'NPM', 'vite-plugin-pwa', '1.3.0', 'MIT', 'https://github.com/vite-pwa/vite-plugin-pwa', 'PWA(Service Worker/应用清单)', 'FULL'),
('Spring Boot Web', 'MAVEN', 'org.springframework.boot:spring-boot-starter-web', '3.5.16', 'Apache-2.0', 'https://github.com/spring-projects/spring-boot', 'Web/REST(MVC)', 'FULL'),
('Spring Boot Security', 'MAVEN', 'org.springframework.boot:spring-boot-starter-security', '3.5.16', 'Apache-2.0', 'https://github.com/spring-projects/spring-boot', '认证授权(过滤链)', 'FULL'),
('Spring Boot Validation', 'MAVEN', 'org.springframework.boot:spring-boot-starter-validation', '3.5.16', 'Apache-2.0', 'https://github.com/spring-projects/spring-boot', '参数校验', 'FULL'),
('Spring Boot Data Redis', 'MAVEN', 'org.springframework.boot:spring-boot-starter-data-redis', '3.5.16', 'Apache-2.0', 'https://github.com/spring-projects/spring-boot', 'Redis(缓存/令牌/验证码)', 'FULL'),
('Spring Boot AOP', 'MAVEN', 'org.springframework.boot:spring-boot-starter-aop', '3.5.16', 'Apache-2.0', 'https://github.com/spring-projects/spring-boot', '切面(权限/操作日志)', 'FULL'),
('Spring Boot WebSocket', 'MAVEN', 'org.springframework.boot:spring-boot-starter-websocket', '3.5.16', 'Apache-2.0', 'https://github.com/spring-projects/spring-boot', '聊天室 WebSocket', 'FULL'),
('MySQL Connector/J', 'MAVEN', 'com.mysql:mysql-connector-j', '8.3.0', 'GPL-2.0', 'https://github.com/mysql/mysql-connector-j', 'MySQL 驱动', 'FULL'),
('JJWT Impl', 'MAVEN', 'io.jsonwebtoken:jjwt-impl', '0.12.5', 'Apache-2.0', 'https://github.com/jwtk/jjwt', 'JWT 实现(runtime)', 'FULL'),
('JJWT Jackson', 'MAVEN', 'io.jsonwebtoken:jjwt-jackson', '0.12.5', 'Apache-2.0', 'https://github.com/jwtk/jjwt', 'JWT JSON 序列化(runtime)', 'FULL'),
('Lombok', 'MAVEN', 'org.projectlombok:lombok', '1.18.32', 'MIT', 'https://github.com/projectlombok/lombok', '编译期样板代码生成', 'FULL');

UPDATE `sys_oss_component` SET `current_version` = '3.5.40'  WHERE `component_type` = 'NPM' AND `package_ref` = 'vue';
UPDATE `sys_oss_component` SET `current_version` = '4.6.4'   WHERE `component_type` = 'NPM' AND `package_ref` = 'vue-router';
UPDATE `sys_oss_component` SET `current_version` = '2.3.1'   WHERE `component_type` = 'NPM' AND `package_ref` = 'pinia';
UPDATE `sys_oss_component` SET `current_version` = '2.14.3'  WHERE `component_type` = 'NPM' AND `package_ref` = 'element-plus';
UPDATE `sys_oss_component` SET `current_version` = '2.3.2'   WHERE `component_type` = 'NPM' AND `package_ref` = '@element-plus/icons-vue';
UPDATE `sys_oss_component` SET `current_version` = '1.18.1'  WHERE `component_type` = 'NPM' AND `package_ref` = 'axios';

-- ------------------------------------------------------------
-- V10.5 智能家居中控(Home Assistant 接入)(2026-09-30)
--   sys_iot_config:每家庭一条 HA 站点地址 + 长期访问令牌(ENC),ihomy 只调其 REST API;
--   sys_iot_device:从 HA 实体状态同步的家庭设备(family_id 隔离,room 自由文本分组);
--   sys_iot_data:传感值历史(变更/最短 10 分钟采样一条,每晚清理 90 天前)。
--   采集走后端 60s 轮询 /api/states(不引 MQTT broker 与新依赖),控制走 /api/services/**。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_iot_config` (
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

CREATE TABLE IF NOT EXISTS `sys_iot_device` (
  `id`              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`       BIGINT       NOT NULL COMMENT '所属家庭ID',
  `entity_id`       VARCHAR(100) NOT NULL COMMENT 'HA 实体ID(如 sensor.living_room_temp)',
  `name`            VARCHAR(100) NOT NULL COMMENT '显示名称(取 HA friendly_name)',
  `domain`          VARCHAR(30)  NOT NULL COMMENT '实体域: sensor/binary_sensor/switch/light/climate/...',
  `device_class`    VARCHAR(40)  DEFAULT NULL COMMENT '设备类别(HA device_class,如 temperature/humidity)',
  `unit`            VARCHAR(20)  DEFAULT NULL COMMENT '计量单位(如 °C / %)',
  `room`            VARCHAR(50)  DEFAULT NULL COMMENT '所属房间(自由文本,中控页手工分组)',
  `state`           VARCHAR(255) DEFAULT NULL COMMENT '最近状态值',
  `enabled`         TINYINT      NOT NULL DEFAULT 1 COMMENT '是否展示: 1展示/0隐藏',
  `last_seen_at`    DATETIME     DEFAULT NULL COMMENT 'HA 最近一次上报时间',
  `last_sample_at`  DATETIME     DEFAULT NULL COMMENT '最近一次写入历史的时间(采样节流用)',
  `created_at`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_family_entity` (`family_id`, `entity_id`),
  KEY `idx_family_enabled_room` (`family_id`, `enabled`, `room`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭智能设备(从 Home Assistant 同步)';

CREATE TABLE IF NOT EXISTS `sys_iot_data` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `device_id`  BIGINT       NOT NULL COMMENT '设备ID(sys_iot_device.id)',
  `value`      VARCHAR(255) NOT NULL COMMENT '状态值',
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '采样时间',
  PRIMARY KEY (`id`),
  KEY `idx_device_created` (`device_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='智能设备历史数据(按天清理,只留近期)';

-- 权限点:开关/调节设备(CONTROL 归 OWNER/MEMBER/CHILD,GUEST 无;配置页沿用 storage:manage)
INSERT IGNORE INTO `sys_auth` (`auth_code`, `auth_name`, `module`, `description`) VALUES
('iot:control', '控制智能设备', 'IOT', '开关/调节家里的灯光、开关与传感器设备');

INSERT IGNORE INTO `sys_role_auth` (`role_id`, `auth_id`)
SELECT r.id, a.id FROM `sys_role` r JOIN `sys_auth` a
  ON a.auth_code = 'iot:control'
WHERE r.role_code IN ('MEMBER', 'CHILD')
  AND NOT EXISTS (SELECT 1 FROM `sys_role_auth` x WHERE x.role_id = r.id AND x.auth_id = a.id);

-- 首页模块:智能家居中控入口(生活组);sys_home_module 无唯一约束兜底,用 NOT EXISTS 防重
INSERT INTO `sys_home_module` (`code`, `title`, `icon`, `path`, `category`, `position`, `sort_order`, `enabled`)
SELECT 'iot', '智能家居', 'icon-iot', '/iot', 'life', 'left', 18, 1
WHERE NOT EXISTS (SELECT 1 FROM `sys_home_module` WHERE `code` = 'iot' AND `family_id` IS NULL);

-- 开源组件台账:Home Assistant 由「规划」转「部分集成」(REST 读状态 + 服务控制,界面自建)
UPDATE `sys_oss_component`
   SET `purpose` = '智能家居中控(实体状态采集/设备控制;API 集成,界面自建)',
       `integration_status` = 'PARTIAL'
WHERE `component_type` = 'SERVICE' AND `package_ref` = 'home-assistant/core'
  AND `integration_status` <> 'PARTIAL';

-- ------------------------------------------------------------
-- V10.8 放映厅播放权限点(2026-09-30)
--   /media/works/{id}/play 返回的地址带媒体服务器直连令牌,收口为 media:play:
--   OWNER 走「全量减去 ops:view」规则(历史库在此补),MEMBER/CHILD 给,GUEST 不给。
-- ------------------------------------------------------------
INSERT IGNORE INTO `sys_auth` (`auth_code`, `auth_name`, `module`, `description`) VALUES
('media:play', '播放媒体库作品', 'MEDIA', '获取放映厅作品播放地址');

INSERT INTO `sys_role_auth` (`role_id`, `auth_id`)
SELECT r.id, a.id FROM `sys_role` r JOIN `sys_auth` a
  ON a.auth_code = 'media:play'
WHERE r.role_code IN ('OWNER', 'MEMBER', 'CHILD')
  AND NOT EXISTS (SELECT 1 FROM `sys_role_auth` x WHERE x.role_id = r.id AND x.auth_id = a.id);

-- ------------------------------------------------------------
-- V10.9 家庭公告/广告位(2026-10-04)
--   family_announcement:家长维护图片横幅+链接,按 sort_order 升序;生效日期可空=长期。
--   成员与公开家庭访客可读(/announcement/list 复用 /public 家庭定位);
--   游客可见图片需 FileAccessMapper.xml 反查(已代码侧处理)。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `family_announcement` (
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
  KEY `idx_family_deleted` (`family_id`, `deleted`, `enabled`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭公告/广告位表(自建,图片+链接)';

-- 首页模块:家庭公告入口(生活组);sys_home_module 无唯一约束兜底,用 NOT EXISTS 防重
INSERT INTO `sys_home_module` (`code`, `title`, `icon`, `path`, `category`, `position`, `sort_order`, `enabled`)
SELECT 'announcement', '家庭公告', 'icon-announcement', '/announcement', 'life', 'left', 19, 1
WHERE NOT EXISTS (SELECT 1 FROM `sys_home_module` WHERE `code` = 'announcement' AND `family_id` IS NULL);

-- ------------------------------------------------------------
-- V10.10 回收站/版本历史(2026-10-04)
--   照片/相册/视频/图书原为物理硬删(删 DB + 磁盘文件,无法恢复);改为逻辑删入回收站:
--   四表加 deleted_at(逻辑删时间),删除仅置 deleted=1 且保留磁盘文件；
--   /recycle 页可恢复或彻底删除,每日 03:00 定时物理清理 deleted_at 超 7 天的项(含磁盘文件)。
--   MySQL 8 无 ADD COLUMN IF NOT EXISTS,information_schema 守卫幂等。
-- ------------------------------------------------------------
SET @has := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_photo' AND COLUMN_NAME = 'deleted_at');
SET @sql := IF(@has = 0, 'ALTER TABLE `content_photo` ADD COLUMN `deleted_at` DATETIME DEFAULT NULL COMMENT ''逻辑删除时间(回收站,7天后物理清理)'' AFTER `deleted`', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_photo_album' AND COLUMN_NAME = 'deleted_at');
SET @sql := IF(@has = 0, 'ALTER TABLE `content_photo_album` ADD COLUMN `deleted_at` DATETIME DEFAULT NULL COMMENT ''逻辑删除时间(回收站,7天后物理清理)'' AFTER `deleted`', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_video' AND COLUMN_NAME = 'deleted_at');
SET @sql := IF(@has = 0, 'ALTER TABLE `content_video` ADD COLUMN `deleted_at` DATETIME DEFAULT NULL COMMENT ''逻辑删除时间(回收站,7天后物理清理)'' AFTER `deleted`', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_book' AND COLUMN_NAME = 'deleted_at');
SET @sql := IF(@has = 0, 'ALTER TABLE `content_book` ADD COLUMN `deleted_at` DATETIME DEFAULT NULL COMMENT ''逻辑删除时间(回收站,7天后物理清理)'' AFTER `deleted`', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 历史逻辑删行补删时间(此前硬删无此类行,兜底幂等)
UPDATE `content_photo`       SET `deleted_at` = NOW() WHERE `deleted` = 1 AND `deleted_at` IS NULL;
UPDATE `content_photo_album` SET `deleted_at` = NOW() WHERE `deleted` = 1 AND `deleted_at` IS NULL;
UPDATE `content_video`       SET `deleted_at` = NOW() WHERE `deleted` = 1 AND `deleted_at` IS NULL;
UPDATE `content_book`        SET `deleted_at` = NOW() WHERE `deleted` = 1 AND `deleted_at` IS NULL;

-- 首页模块:回收站入口(系统组)
INSERT INTO `sys_home_module` (`code`, `title`, `icon`, `path`, `category`, `position`, `sort_order`, `enabled`)
SELECT 'recycle', '回收站', 'icon-recycle', '/recycle', 'system', 'left', 88, 1
WHERE NOT EXISTS (SELECT 1 FROM `sys_home_module` WHERE `code` = 'recycle' AND `family_id` IS NULL);

-- ------------------------------------------------------------
-- V10.11 生活组导航重排 + 照片瀑布并入相册(2026-10-04)
--   ① 照片瀑布不再是独立功能模块:入口移入相册页内的「照片瀑布」视图
--      (前端路由 /cascade 已重定向到 /album?cascade=1);删除全局模块行即可,
--      侧栏(光尘/暖居/移动端)随 NAV_PATHS 一并隐去。
--   ② 生活组重排:物品定位、厨房恒为第 1、2 位,工具箱殿后;排布按
--      每日高频(提醒/计划) → 周期记录(纪念日/记账/愿望) → 家庭协作(任务/积分)
--      → 资料归档(家谱/保险箱) → 信息与设备(公告/智能家居) → 工具集合(工具箱)。
--   幂等:DELETE 命中 0 行无副作用;UPDATE 带 <> 守卫,重复执行结果不变。
-- ------------------------------------------------------------
DELETE FROM `sys_home_module` WHERE `code` = 'cascade' AND `family_id` IS NULL;

UPDATE `sys_home_module` SET `sort_order` = 4  WHERE `code` = 'item'         AND `family_id` IS NULL AND `sort_order` <> 4;
UPDATE `sys_home_module` SET `sort_order` = 5  WHERE `code` = 'kitchen'      AND `family_id` IS NULL AND `sort_order` <> 5;
UPDATE `sys_home_module` SET `sort_order` = 6  WHERE `code` = 'reminder'     AND `family_id` IS NULL AND `sort_order` <> 6;
UPDATE `sys_home_module` SET `sort_order` = 7  WHERE `code` = 'plan'         AND `family_id` IS NULL AND `sort_order` <> 7;
UPDATE `sys_home_module` SET `sort_order` = 8  WHERE `code` = 'anniversary'  AND `family_id` IS NULL AND `sort_order` <> 8;
UPDATE `sys_home_module` SET `sort_order` = 9  WHERE `code` = 'book'         AND `family_id` IS NULL AND `sort_order` <> 9;
UPDATE `sys_home_module` SET `sort_order` = 10 WHERE `code` = 'wish'         AND `family_id` IS NULL AND `sort_order` <> 10;
UPDATE `sys_home_module` SET `sort_order` = 11 WHERE `code` = 'task'         AND `family_id` IS NULL AND `sort_order` <> 11;
UPDATE `sys_home_module` SET `sort_order` = 12 WHERE `code` = 'points'       AND `family_id` IS NULL AND `sort_order` <> 12;
UPDATE `sys_home_module` SET `sort_order` = 13 WHERE `code` = 'tree'         AND `family_id` IS NULL AND `sort_order` <> 13;
UPDATE `sys_home_module` SET `sort_order` = 14 WHERE `code` = 'vault'        AND `family_id` IS NULL AND `sort_order` <> 14;
UPDATE `sys_home_module` SET `sort_order` = 15 WHERE `code` = 'announcement' AND `family_id` IS NULL AND `sort_order` <> 15;
UPDATE `sys_home_module` SET `sort_order` = 16 WHERE `code` = 'iot'          AND `family_id` IS NULL AND `sort_order` <> 16;
UPDATE `sys_home_module` SET `sort_order` = 17 WHERE `code` = 'tools'        AND `family_id` IS NULL AND `sort_order` <> 17;
UPDATE `sys_home_module` SET `sort_order` = 40 WHERE `code` = 'plant'        AND `family_id` IS NULL AND `sort_order` <> 40;

-- ------------------------------------------------------------
-- V10.11 家谱成员关联家庭成员账号(2026-10-04)
--   family_tree 增 user_id:把家谱里的人物对上 ihomy 账号,列表附带展示名。
--   可空——家谱允许存在未开户的祖先/亲属。
--   幂等:information_schema 守卫 + 索引同法,重复执行无副作用。
-- ------------------------------------------------------------
SET @has := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_tree' AND COLUMN_NAME = 'user_id');
SET @sql := IF(@has = 0, 'ALTER TABLE `family_tree` ADD COLUMN `user_id` BIGINT DEFAULT NULL COMMENT ''关联的家庭成员账号ID(sys_user.id,空=未关联账号)'' AFTER `photo`', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_tree' AND INDEX_NAME = 'idx_user');
SET @sql := IF(@has = 0, 'ALTER TABLE `family_tree` ADD KEY `idx_user` (`user_id`)', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ------------------------------------------------------------
-- V10.11 纪念日支持关联多成员(2026-10-04)
--   原 family_anniversary.user_id 单成员列改为多对多表 family_anniversary_member:
--   ① 先建关联表并把存量单成员数据迁入(仅迁未删除的纪念日);
--   ② 再删除单成员列(数据已转移,删除不可逆,故置于迁移之后)。
--   幂等:CREATE TABLE IF NOT EXISTS;迁移 INSERT 用 NOT EXISTS 防重;
--   DROP COLUMN 用 information_schema 守卫(已删则跳过)。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `family_anniversary_member` (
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

-- 存量单成员关联迁移进关联表(列可能已删,故先用 information_schema 判断再拼 SQL)
SET @has_col := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_anniversary' AND COLUMN_NAME = 'user_id');
SET @sql := IF(@has_col > 0,
  'INSERT INTO `family_anniversary_member` (`anniversary_id`, `user_id`, `family_id`)
     SELECT a.`id`, a.`user_id`, a.`family_id` FROM `family_anniversary` a
     WHERE a.`user_id` IS NOT NULL AND a.`deleted` = 0
       AND NOT EXISTS (SELECT 1 FROM `family_anniversary_member` m
                       WHERE m.`anniversary_id` = a.`id` AND m.`user_id` = a.`user_id`)',
  'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_anniversary' AND INDEX_NAME = 'idx_user');
SET @sql := IF(@has > 0, 'ALTER TABLE `family_anniversary` DROP INDEX `idx_user`', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_anniversary' AND COLUMN_NAME = 'user_id');
SET @sql := IF(@has > 0, 'ALTER TABLE `family_anniversary` DROP COLUMN `user_id`', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ------------------------------------------------------------
-- V10.12 首页模块补「聊天室」入口(2026-10-04)
--   schema.sql 种子历来缺 chat 行,容器化全新部署首页/侧栏缺聊天室入口
--   (部署文档一直要求在 schema 执行后手工补一行)。此处补齐,存量库幂等补种。
--   NOT EXISTS 防重:重复执行结果不变。
-- ------------------------------------------------------------
INSERT INTO `sys_home_module` (`code`, `title`, `icon`, `path`, `category`, `position`, `sort_order`, `enabled`)
SELECT 'chat', '聊天室', 'icon-chat', '/chat', 'life', 'left', 16, 1
WHERE NOT EXISTS (SELECT 1 FROM `sys_home_module` WHERE `code` = 'chat' AND `family_id` IS NULL);

-- ------------------------------------------------------------
-- V10.14 密码找回(邮箱自助重置):预留表 + 开源组件台账(2026-10-05)
--   sys_password_reset_token 此前仅存在于 schema.sql;存量库若缺表则补建(幂等)
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_password_reset_token` (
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

INSERT IGNORE INTO `sys_oss_component` (`name`, `component_type`, `package_ref`, `current_version`, `license`, `repo_url`, `purpose`, `integration_status`) VALUES
('Spring Boot Mail', 'MAVEN', 'org.springframework.boot:spring-boot-starter-mail', '3.5.16', 'Apache-2.0', 'https://github.com/spring-projects/spring-boot', '密码找回邮件(SMTP)', 'FULL');
UPDATE `sys_oss_component` SET `managed_by` = 'RENOVATE' WHERE `component_type` = 'MAVEN' AND `package_ref` = 'org.springframework.boot:spring-boot-starter-mail';

-- ------------------------------------------------------------
-- V10.15 同类异常聚合预警 report_alert(2026-10-05)
--   日志里同类问题在窗口内达到阈值时落一条,供运维页「异常预警」查看/标记已处理。
--   纯新增表,存量库幂等补建;无种子数据。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `report_alert` (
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
  `notified`         TINYINT       NOT NULL DEFAULT 0 COMMENT '0未推送 1已推送邮件',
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
-- V10.17 工程化:ESLint/Prettier 落地,5 个前端直接依赖补登开源组件台账
--   eslint/@eslint/js/eslint-plugin-vue/globals/prettier(devDependencies 也登;版本为 package-lock 锁定值)
--   uk_type_ref 幂等;NPM 行统一置 RENOVATE(与既有台账口径一致)
-- ------------------------------------------------------------
INSERT IGNORE INTO `sys_oss_component` (`name`, `component_type`, `package_ref`, `current_version`, `license`, `repo_url`, `purpose`, `integration_status`) VALUES
('ESLint', 'NPM', 'eslint', '9.39.4', 'MIT', 'https://github.com/eslint/eslint', '代码检查(前端 lint 闸门)', 'FULL'),
('@eslint/js', 'NPM', '@eslint/js', '9.39.5', 'MIT', 'https://github.com/eslint/eslint', 'ESLint 内置推荐规则集', 'FULL'),
('eslint-plugin-vue', 'NPM', 'eslint-plugin-vue', '10.11.1', 'MIT', 'https://github.com/vuejs/eslint-plugin-vue', 'Vue 单文件组件 lint 规则', 'FULL'),
('globals', 'NPM', 'globals', '15.15.0', 'MIT', 'https://github.com/sindresorhus/globals', 'ESLint 环境全局变量定义(浏览器/Node)', 'FULL'),
('Prettier', 'NPM', 'prettier', '3.9.9', 'MIT', 'https://github.com/prettier/prettier', '代码格式化(配置落地,未做全仓重排)', 'FULL');
UPDATE `sys_oss_component` SET `managed_by` = 'RENOVATE'
 WHERE `component_type` = 'NPM' AND `package_ref` IN ('eslint', '@eslint/js', 'eslint-plugin-vue', 'globals', 'prettier');

-- ------------------------------------------------------------
-- 2026-10-05 治理轮:删除死种子行 sys_home_module.cover
--   「家庭封面 /cover」是早期设计的遗留模块行:前端无 `/cover` 路由,navModules.js 的
--   NAV_PATHS 也没有 cover 映射,故 enabled 置 1 也进不了导航,任何状态下都到不了页面。
--   同轮 schema.sql 已一并删除。DELETE 幂等,存量库命中 0 行无副作用。
-- ------------------------------------------------------------
DELETE FROM `sys_home_module` WHERE `code` = 'cover' AND `family_id` IS NULL;

-- ------------------------------------------------------------
-- 2026-10-06 §9.5 D1:Spring Boot 3.2.5 → 3.5.16(3.2.x 支持期已于 2024-11 终止)
--   上方 9 条种子 INSERT 的版本值已同步改 3.5.16(新库走 schema.sql 直接带新值);
--   存量库命中 INSERT IGNORE 不会改版本,故补一条幂等 UPDATE 刷台账 current_version。
-- ------------------------------------------------------------
UPDATE `sys_oss_component` SET `current_version` = '3.5.16'
 WHERE `component_type` = 'MAVEN' AND `package_ref` LIKE 'org.springframework.boot:%';

-- ------------------------------------------------------------
-- 2026-10-06 §9.5 B6:补两处混向排序的复合索引,消除 filesort
--   family_announcement 列表 family_id + deleted 过滤后 ORDER BY sort_order ASC, id DESC
--   content_music_playlist 列表 family_id + deleted 过滤后 ORDER BY created_at DESC
--   同名索引不存在才建;information_schema 守卫幂等。schema.sql 全量建表已同步带此二索引。
-- ------------------------------------------------------------
SET @has := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE()
             AND TABLE_NAME = 'family_announcement' AND INDEX_NAME = 'idx_family_sort');
SET @sql := IF(@has = 0, 'ALTER TABLE `family_announcement` ADD INDEX `idx_family_sort` (`family_id`, `deleted`, `sort_order`, `id` DESC)', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has := (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE()
             AND TABLE_NAME = 'content_music_playlist' AND INDEX_NAME = 'idx_family_created');
SET @sql := IF(@has = 0, 'ALTER TABLE `content_music_playlist` ADD INDEX `idx_family_created` (`family_id`, `deleted`, `created_at` DESC)', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ------------------------------------------------------------
-- 2026-10-06 §9.5 D3:MySQL/Redis 基础设施服务登记台账 + Redis 镜像固定大版本
--   二者此前未登记(AGENTS 强制:独立开源服务必须进 sys_oss_component);docker-compose 的 redis
--   同时由 :latest 固定为 :8,避免隐式跨大版本升级。INSERT IGNORE 幂等;schema.sql 全量种子已同步。
-- ------------------------------------------------------------
INSERT IGNORE INTO `sys_oss_component` (`name`, `component_type`, `package_ref`, `current_version`, `license`, `repo_url`, `purpose`, `integration_status`) VALUES
('MySQL', 'SERVICE', 'mysql/mysql-server', '8.4.10', 'GPL-2.0', 'https://github.com/mysql/mysql-server', '关系型数据库(业务数据持久化,端口 6306)', 'FULL'),
('Redis', 'SERVICE', 'redis/redis', '8.8.1', 'AGPL-3.0', 'https://github.com/redis/redis', '缓存/令牌/验证码/限流(内存数据存储,只绑回环)', 'FULL');

UPDATE `sys_oss_component` SET `deploy_type` = 'SYSTEMD'   WHERE `component_type` = 'SERVICE' AND `package_ref` = 'mysql/mysql-server';
UPDATE `sys_oss_component` SET `deploy_type` = 'CONTAINER' WHERE `component_type` = 'SERVICE' AND `package_ref` = 'redis/redis';

-- ------------------------------------------------------------
-- Apple Live Photos 支持:content_photo 加 live_video_url(2026-10-09)
--   实况照片=静态图(HEIC/JPEG)+ 短视频(MOV),同一次上传内按同名基底配对;
--   短视频 URL 记在此列,普通照片为 NULL。schema.sql 全量建表已同步。
--   幂等:information_schema 守卫,重复执行无副作用。
-- ------------------------------------------------------------
SET @has := (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_photo' AND COLUMN_NAME = 'live_video_url');
SET @sql := IF(@has = 0, 'ALTER TABLE `content_photo` ADD COLUMN `live_video_url` VARCHAR(255) DEFAULT NULL COMMENT ''实况照片关联短视频URL(苹果 Live Photo,MOV;普通照片为空)'' AFTER `source_fs_id`', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ------------------------------------------------------------
-- 2026-10-13 未登录访问演示家庭效果补满(游客首页 / 相册 / 动态流)
--   背景:未登录访客默认落到 1 号家庭(FamilyMapper.selectDefault 取 is_default=1,且它 is_public=1),
--   游客首页只显示「家人动态 / 天气 / 纪念日 / 相册」;相册取 PhotoMapper.selectLatestPublicByFamily
--   (需相册 type='public' 且照片 visibility='PUBLIC'),动态流取 ActivityFeedService 的 publicOnly 分支。
--   原先演示家庭一张照片都没有、公开博客仅 2 篇、纪念日卡片因 stats 空而整块隐藏,游客页近乎空白。
--   ① 修种子缺陷:演示账号角色绑定因 schema.sql 里 `WHERE u.is_fake = 1` 与插入值 `is_fake = 0` 不一致
--      而从未建立 —— demo_owner/member/child 登录会被 AuthService 兜底成 GUEST。
--   ② 补内容:公开相册 2 个 + 照片 8 张、公开博客 4 篇、公开日记 3 条、公开愿望 4 条。
--   ③ 演示照片是前端静态目录 /demo/ 下的矢量风景(scripts/gen-demo-photos.py 生成),随 frontend/dist
--      一起部署;URL 不走 /files/ 故无需在 FileAccessMapper 登记反查。
--   幂等:逐条 NOT EXISTS 守卫(相册按 name、照片按 url、博客按 title、日记按 content、愿望按 title),重复执行无副作用。
-- ------------------------------------------------------------
SET @demo_fid := (SELECT `id` FROM `sys_family_info` WHERE `is_demo` = 1 AND `deleted` = 0 ORDER BY `id` LIMIT 1);

-- ① 补演示账号角色绑定(OWNER/MEMBER/CHILD)
INSERT INTO `sys_user_role` (`user_id`, `role_id`, `family_id`)
SELECT u.`id`, r.`id`, u.`family_id`
FROM `sys_user` u
JOIN `sys_role` r ON r.`role_code` = CASE u.`username`
  WHEN 'demo_owner' THEN 'OWNER' WHEN 'demo_member' THEN 'MEMBER' ELSE 'CHILD' END
WHERE u.`email` IN ('demo@ihomy.local', 'demo2@ihomy.local', 'demo3@ihomy.local')
  AND NOT EXISTS (
    SELECT 1 FROM `sys_user_role` ur
    WHERE ur.`user_id` = u.`id` AND ur.`family_id` = u.`family_id`
  );

-- ② 公开相册
INSERT INTO `content_photo_album` (`name`, `type`, `family_id`, `created_by`)
SELECT '四季风景', 'public', @demo_fid, u.`id`
FROM `sys_user` u
WHERE u.`username` = 'demo_owner' AND @demo_fid IS NOT NULL
  AND NOT EXISTS (
    SELECT 1 FROM `content_photo_album` a
    WHERE a.`family_id` = @demo_fid AND a.`name` = '四季风景' AND a.`deleted` = 0
  );

INSERT INTO `content_photo_album` (`name`, `type`, `family_id`, `created_by`)
SELECT '周末出游', 'public', @demo_fid, u.`id`
FROM `sys_user` u
WHERE u.`username` = 'demo_member' AND @demo_fid IS NOT NULL
  AND NOT EXISTS (
    SELECT 1 FROM `content_photo_album` a
    WHERE a.`family_id` = @demo_fid AND a.`name` = '周末出游' AND a.`deleted` = 0
  );

-- 演示相册给固定 share_token（与 schema.sql 同值）：空库安装的相册才有分享链接，
-- 这里刷成同值让「全新安装」与「迁移」两条路径的库状态一致（幂等：同值 UPDATE 无副作用）
UPDATE `content_photo_album` SET `share_token` = 'd3m0seasons2026v'
 WHERE `family_id` = @demo_fid AND `name` = '四季风景' AND `type` = 'public' AND `deleted` = 0;
UPDATE `content_photo_album` SET `share_token` = 'd3m0weekend2026v'
 WHERE `family_id` = @demo_fid AND `name` = '周末出游' AND `type` = 'public' AND `deleted` = 0;

-- ③ 公开照片(URL 为去重键;created_at 取执行时刻,首页拍立得按 created_at 取「近 7 天」那批)
INSERT INTO `content_photo` (`album_id`, `url`, `description`, `taken_at`, `location`, `author_id`, `family_id`, `visibility`)
SELECT a.`id`, d.`url`, d.`descr`, DATE_SUB(NOW(), INTERVAL d.`days` DAY), d.`loc`, u.`id`, @demo_fid, 'PUBLIC'
FROM (
            SELECT '四季风景' AS album, '/demo/sunrise-mountain.svg' AS url, '清晨的山顶，云海翻涌' AS descr, 2 AS days, '泰山' AS loc, 'demo_owner' AS uploader
  UNION ALL SELECT '四季风景', '/demo/autumn-park.svg',  '公园里的银杏黄了',        3, '城市公园', 'demo_member'
  UNION ALL SELECT '四季风景', '/demo/sakura.svg',       '春天的樱花开了',          4, '武大',     'demo_member'
  UNION ALL SELECT '四季风景', '/demo/snow-village.svg', '下雪后的村子，安静得像画',  5, '姥姥家',   'demo_owner'
  UNION ALL SELECT '周末出游', '/demo/seaside-dusk.svg', '海边的黄昏，风很温柔',      1, '青岛',     'demo_member'
  UNION ALL SELECT '周末出游', '/demo/forest-path.svg',  '林间小径，适合慢慢走',      1, '森林公园', 'demo_owner'
  UNION ALL SELECT '周末出游', '/demo/starry-lake.svg',  '湖边看星星，银河很亮',      6, '郊外营地', 'demo_child'
  UNION ALL SELECT '周末出游', '/demo/city-night.svg',   '城市夜景，万家灯火',        6, '市中心',   'demo_owner'
) d
JOIN `content_photo_album` a ON a.`family_id` = @demo_fid AND a.`name` = d.`album` AND a.`deleted` = 0
JOIN `sys_user` u ON u.`username` = d.`uploader`
WHERE @demo_fid IS NOT NULL
  AND NOT EXISTS (
    SELECT 1 FROM `content_photo` p
    WHERE p.`family_id` = @demo_fid AND p.`url` = d.`url` AND p.`deleted` = 0
  );

-- ④ 公开博客
INSERT INTO `content_blog` (`title`, `content`, `author_id`, `family_id`, `status`, `visibility`, `view_count`, `category`)
SELECT d.`title`, d.`content`, u.`id`, @demo_fid, 'PUBLISHED', 'PUBLIC', d.`views`, d.`category`
FROM (
            SELECT '秋日登山记' AS title,
                   '秋高气爽，约上山友一起去爬泰山。\n\n从红门出发，一路石阶，走到中天门已经中午。山里的树叶黄了一半，风一吹哗啦啦地落。\n\n- 出发：早上 6 点\n- 登顶：中午 12 点半\n- 教训：带的水不够喝，下次至少背 3 升\n\n山顶的云海真的值得爬这一趟。' AS content,
                   26 AS views, '旅行游记' AS category, 'demo_owner' AS author
  UNION ALL SELECT '番茄牛腩：一锅炖出的周末味道',
                   '周末在家炖了一锅番茄牛腩，记录下来下次照着做。\n\n**材料**：牛腩 800g、番茄 4 个、洋葱 1 个、姜片、番茄膏一小勺。\n\n**步骤**：\n1. 牛腩冷水下锅焯水，撇沫捞出；\n2. 少油炒香洋葱姜片，下番茄炒出沙，加番茄膏；\n3. 下牛腩翻匀，加热水没过，小火炖 90 分钟；\n4. 出锅前收汁，撒葱花。\n\n小宝说比饭店的好吃。',
                   19, '美食记录', 'demo_member'
  UNION ALL SELECT '阳台改造：给孩子一块小花园',
                   '一直想在阳台上给小宝弄块能自己种点东西的地方，这个周末终于动手了。\n\n- 买了两组长条花箱 + 营养土\n- 种了薄荷、小番茄、向日葵\n- 做了一个浇水排班表，贴在冰箱上\n\n每天放学第一件事就是去看看有没有发芽。',
                   14, '生活随笔', 'demo_member'
  UNION ALL SELECT '读《小王子》：每个大人都曾是孩子',
                   '重读《小王子》，和第一次看的感觉完全不一样。\n\n> 重要的东西用眼睛是看不见的。\n\n小时候觉得是童话，现在觉得是写给大人的提醒：别把好奇心弄丢了。读完了，也念给小宝听了一章。',
                   9, '读书笔记', 'demo_owner'
) d
JOIN `sys_user` u ON u.`username` = d.`author`
WHERE @demo_fid IS NOT NULL
  AND NOT EXISTS (
    SELECT 1 FROM `content_blog` b
    WHERE b.`family_id` = @demo_fid AND b.`title` = d.`title` AND b.`deleted` = 0
  );

-- ⑤ 公开日记
INSERT INTO `content_diary` (`content`, `mood`, `weather`, `author_id`, `family_id`, `visibility`)
SELECT d.`content`, d.`mood`, d.`weather`, u.`id`, @demo_fid, 'PUBLIC'
FROM (
            SELECT '秋天真的来了，早晚开始凉，出门要加件外套。下班路上闻到了桂花香。' AS content, '平静' AS mood, '晴' AS weather, 'demo_owner' AS author
  UNION ALL SELECT '把今年出去玩的照片整理进了相册，一张张翻过去，好像又重新走了一遍。', '开心', '多云', 'demo_member'
  UNION ALL SELECT '今天美术课画了大海，老师说我画的海是金色的，因为灯塔的光照上去啦。', '自豪', '晴', 'demo_child'
) d
JOIN `sys_user` u ON u.`username` = d.`author`
WHERE @demo_fid IS NOT NULL
  AND NOT EXISTS (
    SELECT 1 FROM `content_diary` y
    WHERE y.`family_id` = @demo_fid AND y.`content` = d.`content` AND y.`deleted` = 0
  );

-- ⑥ 公开愿望
INSERT INTO `content_wish` (`title`, `reason`, `category`, `status`, `requester_id`, `family_id`, `visibility`)
SELECT d.`title`, d.`reason`, d.`category`, d.`status`, u.`id`, @demo_fid, 'PUBLIC'
FROM (
            SELECT '全家一起去看一次海' AS title, '想带小宝在沙滩上堆一次城堡' AS reason, '旅行' AS category, 'PENDING' AS status, 'demo_child' AS requester
  UNION ALL SELECT '学会做提拉米苏', '生日的时候可以自己做蛋糕', '美食', 'PENDING', 'demo_owner'
  UNION ALL SELECT '换一台更大的烤箱', '现在的烤箱放不下整只鸡', '生活', 'PENDING', 'demo_member'
  UNION ALL SELECT '去北方看一次雪', '长这么大还没见过真的下雪', '旅行', 'ACHIEVED', 'demo_child'
) d
JOIN `sys_user` u ON u.`username` = d.`requester`
WHERE @demo_fid IS NOT NULL
  AND NOT EXISTS (
    SELECT 1 FROM `content_wish` w
    WHERE w.`family_id` = @demo_fid AND w.`title` = d.`title`
  );




-- 2026-10-14 演示家庭内容补满(续):家庭公告 + 厨房菜谱
--   游客可读的两处此前是空的 —— /announcement/list 已是公开接口但演示家庭 0 条公告;
--   /kitchen/menu 是公开接口、但未登录时 familyId=null,RecipeService.menu 直接返回空分组。
--   本段补内容,厨房侧另由 RecipeController 游客解析演示家庭(见后端同批改动)。
--   幂等:公告按 (family_id,title) 守卫,菜谱按 (family_id,name) 守卫,重复执行无副作用。
SET @demo_fid := (SELECT `id` FROM `sys_family_info` WHERE `is_demo` = 1 AND `deleted` = 0 ORDER BY `id` LIMIT 1);
SET @demo_owner  := (SELECT `id` FROM `sys_user` WHERE `username` = 'demo_owner');
SET @demo_member := (SELECT `id` FROM `sys_user` WHERE `username` = 'demo_member');
SET @demo_child  := (SELECT `id` FROM `sys_user` WHERE `username` = 'demo_child');

INSERT INTO `family_announcement` (`title`, `image_url`, `sort_order`, `enabled`, `created_by`, `family_id`)
SELECT d.`title`, d.`img`, d.`sort`, 1, u.`id`, @demo_fid
FROM (
            SELECT '周末全家去秋游' AS title, '/demo/autumn-park.svg' AS img, 1 AS sort, 'demo_owner' AS owner
  UNION ALL SELECT '欢迎来到 ihomy 演示家庭', '/demo/sunrise-mountain.svg', 2, 'demo_owner'
  UNION ALL SELECT '本月读书会：《小王子》', '/demo/starry-lake.svg', 3, 'demo_member'
) d
JOIN `sys_user` u ON u.`username` = d.`owner`
WHERE @demo_fid IS NOT NULL
  AND NOT EXISTS (
    SELECT 1 FROM `family_announcement` a
    WHERE a.`family_id` = @demo_fid AND a.`title` = d.`title` AND a.`deleted` = 0
  );

INSERT INTO `family_recipe` (`name`, `cover_image`, `cuisine`, `category`, `flavor`, `description`, `ingredients`, `equipment`, `steps`, `author_id`, `family_id`)
SELECT d.`name`, d.`cover`, d.`cuisine`, d.`category`, d.`flavor`, d.`descr`, d.`ing`, d.`equip`, d.`steps`, u.`id`, @demo_fid
FROM (
            SELECT '番茄炒蛋' AS name, '/demo/dish-tomato-egg.svg' AS cover, 'OTHER' AS cuisine, 'HOT' AS category, 'SAVORY' AS flavor,
                   '酸甜开胃的家常快手菜，十分钟上桌。' AS descr,
                   '[{"name":"鸡蛋","quantity":"3","unit":"个"},{"name":"番茄","quantity":"2","unit":"个"},{"name":"食盐","quantity":"适量","unit":""},{"name":"白糖","quantity":"1","unit":"小勺"}]' AS ing,
                   '[{"name":"炒锅"}]' AS equip,
                   '[{"content":"鸡蛋打散加一小撮盐；番茄去蒂切滚刀块。"},{"content":"热锅倒油，倒入蛋液，边缘凝固后翻散盛出。"},{"content":"锅内留底油，下番茄炒出汁，加白糖和盐。"},{"content":"倒回鸡蛋翻炒均匀，撒葱花出锅。"}]' AS steps,
                   'demo_member' AS author
  UNION ALL SELECT '红烧肉', '/demo/dish-braised-pork.svg', 'OTHER', 'HARD', 'SAVORY', '小火慢炖，肥而不腻，配米饭一绝。',
                   '[{"name":"五花肉","quantity":"800","unit":"克"},{"name":"冰糖","quantity":"30","unit":"克"},{"name":"生抽","quantity":"2","unit":"勺"},{"name":"老抽","quantity":"1","unit":"勺"},{"name":"姜片","quantity":"4","unit":"片"},{"name":"八角","quantity":"2","unit":"个"}]',
                   '[{"name":"砂锅"}]',
                   '[{"content":"五花肉切麻将块，冷水下锅焯水，撇去浮沫捞出。"},{"content":"锅中少油下冰糖，小火炒出糖色，下肉块翻匀上色。"},{"content":"加姜片、八角、生抽老抽，加热水没过肉。"},{"content":"小火炖 60 分钟，最后大火收汁。"}]',
                   'demo_owner'
  UNION ALL SELECT '凉拌黄瓜', '/demo/dish-cucumber.svg', 'OTHER', 'COLD', 'LIGHT', '清脆爽口，夏天餐桌的常客。',
                   '[{"name":"黄瓜","quantity":"2","unit":"根"},{"name":"大蒜","quantity":"3","unit":"瓣"},{"name":"香醋","quantity":"2","unit":"勺"},{"name":"生抽","quantity":"1","unit":"勺"},{"name":"香油","quantity":"半","unit":"勺"}]',
                   '[{"name":"拌菜盆"}]',
                   '[{"content":"黄瓜洗净，用刀背拍裂后切段；大蒜切末。"},{"content":"加盐抓匀，静置 5 分钟杀出水分，倒掉多余的水。"},{"content":"加入醋、生抽、香油和蒜末拌匀，冷藏 10 分钟更爽脆。"}]',
                   'demo_member'
  UNION ALL SELECT '葱油拌面', '/demo/dish-noodles.svg', 'OTHER', 'STAPLE', 'SAVORY', '一勺葱油，一碗好面。',
                   '[{"name":"面条","quantity":"200","unit":"克"},{"name":"小葱","quantity":"6","unit":"根"},{"name":"生抽","quantity":"2","unit":"勺"},{"name":"老抽","quantity":"半","unit":"勺"},{"name":"白糖","quantity":"1","unit":"小勺"}]',
                   '[{"name":"煮锅"}]',
                   '[{"content":"小葱切段，葱白葱绿分开。"},{"content":"冷油下葱白，小火慢炸至微黄，再下葱绿炸香，捞出葱段留油。"},{"content":"葱油中加生抽、老抽、白糖，小火煮开关火。"},{"content":"面条煮熟过一遍凉水，淋上葱油酱汁拌匀。"}]',
                   'demo_owner'
  UNION ALL SELECT '皮蛋瘦肉粥', '/demo/dish-congee.svg', 'YUE', 'PORRIDGE', 'SAVORY', '广式早餐的经典，米粒开花才够绵。',
                   '[{"name":"大米","quantity":"1","unit":"杯"},{"name":"皮蛋","quantity":"1","unit":"个"},{"name":"猪里脊","quantity":"100","unit":"克"},{"name":"姜丝","quantity":"少许","unit":""},{"name":"食盐","quantity":"适量","unit":""}]',
                   '[{"name":"砂锅"}]',
                   '[{"content":"大米洗净，加少许油和盐拌匀，浸泡 30 分钟。"},{"content":"里脊切丝用少许盐抓匀；皮蛋切小块。"},{"content":"锅中加足量水烧开，下米转小火熬 40 分钟至米粒开花。"},{"content":"下肉丝、皮蛋和姜丝再煮 5 分钟，加盐调味，滴几滴香油。"}]',
                   'demo_member'
  UNION ALL SELECT '芒果班戟', '/demo/dish-mango-crepe.svg', 'OTHER', 'DESSERT', 'SWEET_SOUR', '薄皮裹着奶油和芒果，一勺挖下去很满足。',
                   '[{"name":"低筋面粉","quantity":"60","unit":"克"},{"name":"牛奶","quantity":"150","unit":"毫升"},{"name":"鸡蛋","quantity":"1","unit":"个"},{"name":"芒果","quantity":"1","unit":"个"},{"name":"淡奶油","quantity":"100","unit":"克"},{"name":"白糖","quantity":"20","unit":"克"}]',
                   '[{"name":"平底锅"}]',
                   '[{"content":"面粉、牛奶、鸡蛋混合过筛，静置 20 分钟。"},{"content":"平底锅小火摊成薄饼皮，晾凉备用。"},{"content":"淡奶油加糖打发至硬挺；芒果切条。"},{"content":"饼皮上放奶油和芒果条，四边折起包成方块，冷藏后食用。"}]',
                   'demo_child'
) d
JOIN `sys_user` u ON u.`username` = d.`author`
WHERE @demo_fid IS NOT NULL
  AND NOT EXISTS (
    SELECT 1 FROM `family_recipe` r
    WHERE r.`family_id` = @demo_fid AND r.`name` = d.`name` AND r.`deleted` = 0
  );

-- ------------------------------------------------------------
-- 2026-10-14 演示家庭内容补满(续二):书架
--   书架在 GET 白名单里(/library/list),服务层对游客只回 visibility='PUBLIC' 的书,
--   但演示家庭一本书都没有 → 游客点「书架」只见「暂无公开图书」。
--   本段补 2 个分类 + 4 本公开电子书;书与封面为 scripts/gen-demo-books.py 的产物,
--   file_url / cover_url 指向前端静态目录 /demo/books/(随 dist 部署,不走 /files/ 无需登记反查)。
--   幂等:分类按 (family_id,name) 守卫,图书按 (family_id,file_url) 守卫,
--         关联按 (book_id,category_id) 守卫,重复执行无副作用。
-- ------------------------------------------------------------
SET @demo_fid := (SELECT `id` FROM `sys_family_info` WHERE `is_demo` = 1 AND `deleted` = 0 ORDER BY `id` LIMIT 1);
SET @demo_owner  := (SELECT `id` FROM `sys_user` WHERE `username` = 'demo_owner');
SET @demo_member := (SELECT `id` FROM `sys_user` WHERE `username` = 'demo_member');
SET @demo_child  := (SELECT `id` FROM `sys_user` WHERE `username` = 'demo_child');

INSERT INTO `content_book_category` (`name`, `parent_id`, `family_id`, `sort_order`)
SELECT d.`name`, 0, @demo_fid, d.`sort` FROM (
            SELECT '家庭藏书' AS name, 1 AS sort
  UNION ALL SELECT '给孩子的书', 2
) d
WHERE @demo_fid IS NOT NULL
  AND NOT EXISTS (
    SELECT 1 FROM `content_book_category` c
    WHERE c.`family_id` = @demo_fid AND c.`name` = d.`name` AND c.`deleted` = 0
  );

INSERT INTO `content_book` (`title`, `author`, `description`, `cover_url`, `file_url`, `file_format`, `file_size`, `category`, `tags`, `status`, `visibility`, `uploader_id`, `family_id`, `view_count`)
SELECT d.`title`, d.`author`, d.`descr`, d.`cover`, d.`url`, d.`fmt`, d.`bytes`, d.`cat`, d.`tags`, 'PUBLISHED', 'PUBLIC', u.`id`, @demo_fid, d.`views`
FROM (
            SELECT '家常食记' AS title, '演示家庭 · 厨房' AS author, '三顿家常饭的随手记录：番茄炒蛋、红烧肉、皮蛋瘦肉粥。' AS descr,
                   '/demo/books/cover-home-kitchen.svg' AS cover, '/demo/books/home-kitchen.epub' AS url, 'EPUB' AS fmt, 4184 AS bytes,
                   '家庭藏书' AS cat, '美食,家常,记录' AS tags, 12 AS views, 'demo_member' AS uploader
  UNION ALL SELECT '周末去哪儿', '演示家庭 · 生活', '三次短途出游的随笔：海边的黄昏、林间的小路、湖边看星星。',
                   '/demo/books/cover-weekend-escape.svg', '/demo/books/weekend-escape.epub', 'EPUB', 3951,
                   '家庭藏书', '出游,随笔', 9, 'demo_owner'
  UNION ALL SELECT '给小宝的睡前故事', '演示家庭 · 儿童', '两个讲给孩子的短故事：小熊与月亮、会发光的小石头。',
                   '/demo/books/cover-bedtime-stories.svg', '/demo/books/bedtime-stories.txt', 'TXT', 830,
                   '给孩子的书', '睡前,故事', 7, 'demo_child'
  UNION ALL SELECT '四季风景 · 摄影手记', '演示家庭 · 相册', '跟着相册里的四季走一遍：春樱、夏湖、秋叶、冬雪。',
                   '/demo/books/cover-seasons-notes.svg', '/demo/books/seasons-notes.txt', 'TXT', 882,
                   '家庭藏书', '摄影,四季', 5, 'demo_owner'
) d
JOIN `sys_user` u ON u.`username` = d.`uploader`
WHERE @demo_fid IS NOT NULL
  AND NOT EXISTS (
    SELECT 1 FROM `content_book` b
    WHERE b.`family_id` = @demo_fid AND b.`file_url` = d.`url` AND b.`deleted` = 0
  );

SET @cat_family := (SELECT `id` FROM `content_book_category` WHERE `family_id` = @demo_fid AND `name` = '家庭藏书' AND `deleted` = 0 LIMIT 1);
SET @cat_kids   := (SELECT `id` FROM `content_book_category` WHERE `family_id` = @demo_fid AND `name` = '给孩子的书' AND `deleted` = 0 LIMIT 1);

INSERT INTO `content_book_category_rel` (`book_id`, `category_id`)
SELECT b.`id`, d.`cat_id` FROM (
            SELECT '/demo/books/home-kitchen.epub' AS url, @cat_family AS cat_id
  UNION ALL SELECT '/demo/books/weekend-escape.epub', @cat_family
  UNION ALL SELECT '/demo/books/seasons-notes.txt',   @cat_family
  UNION ALL SELECT '/demo/books/bedtime-stories.txt', @cat_kids
) d
JOIN `content_book` b ON b.`file_url` = d.`url` AND b.`family_id` = @demo_fid AND b.`deleted` = 0
WHERE d.`cat_id` IS NOT NULL
  AND NOT EXISTS (
    SELECT 1 FROM `content_book_category_rel` r
    WHERE r.`book_id` = b.`id` AND r.`category_id` = d.`cat_id`
  );

-- ------------------------------------------------------------
-- V10.32 Spring Boot 4.x 升级(2026-10-15)
--   parent 3.5.16 → 4.1.1;starter 改名:web→webmvc、aop→aspectj;
--   MyBatis-Plus 3.5.5(spring-boot3-starter)→ 3.5.17(spring-boot4-starter),
--     并新增 mybatis-plus-jsqlparser(分页插件自 3.5.9 起拆为独立模块);
--   Knife4j 4.5.0(上游至今无 Boot4 starter)→ springdoc-openapi 3.1.1;
--   Jackson 2 → 3(非直接依赖,由 starter/springdoc 传递,不单独登记);
--   台账顺带记录 Boot BOM 带来的版本漂移:mysql-connector-j 8.3.0 → 9.7.0、lombok 1.18.32 → 1.18.46。
--
--   ⚠ 坐标变更一律「先删旧坐标 + 再 INSERT IGNORE 新坐标」,不要用 UPDATE 改 package_ref:
--     本文件上方的历史种子(行 1149/1152/1580/1584)仍按旧坐标 INSERT IGNORE,每次执行都会把
--     改名让出的旧坐标重新插回来——改坐标会撞唯一键 uk_type_ref,删旧坐标则对重放天然免疫。
-- ------------------------------------------------------------
DELETE FROM `sys_oss_component` WHERE `component_type` = 'MAVEN' AND `package_ref` IN (
  'org.springframework.boot:spring-boot-starter-web',
  'org.springframework.boot:spring-boot-starter-aop',
  'com.baomidou:mybatis-plus-spring-boot3-starter',
  'com.github.xiaoymin:knife4j-openapi3-jakarta-spring-boot-starter'
);

INSERT IGNORE INTO `sys_oss_component` (`name`, `component_type`, `package_ref`, `current_version`, `license`, `repo_url`, `purpose`, `integration_status`) VALUES
('Spring Boot Web', 'MAVEN', 'org.springframework.boot:spring-boot-starter-webmvc', '4.1.1', 'Apache-2.0', 'https://github.com/spring-projects/spring-boot', 'Web/REST(MVC)', 'FULL'),
('Spring Boot AOP', 'MAVEN', 'org.springframework.boot:spring-boot-starter-aspectj', '4.1.1', 'Apache-2.0', 'https://github.com/spring-projects/spring-boot', '切面(权限/操作日志)', 'FULL'),
('MyBatis-Plus', 'MAVEN', 'com.baomidou:mybatis-plus-spring-boot4-starter', '3.5.17', 'Apache-2.0', 'https://github.com/baomidou/mybatis-plus', 'ORM', 'FULL'),
('MyBatis-Plus JSQLParser', 'MAVEN', 'com.baomidou:mybatis-plus-jsqlparser', '3.5.17', 'Apache-2.0', 'https://github.com/baomidou/mybatis-plus', '分页插件(3.5.9 起拆为独立模块)', 'FULL'),
('SpringDoc OpenAPI', 'MAVEN', 'org.springdoc:springdoc-openapi-starter-webmvc-ui', '3.1.1', 'Apache-2.0', 'https://github.com/springdoc/springdoc-openapi', '接口文档', 'FULL');
UPDATE `sys_oss_component` SET `managed_by` = 'RENOVATE'
 WHERE `component_type` = 'MAVEN' AND `package_ref` IN (
   'org.springframework.boot:spring-boot-starter-webmvc',
   'org.springframework.boot:spring-boot-starter-aspectj',
   'com.baomidou:mybatis-plus-spring-boot4-starter',
   'com.baomidou:mybatis-plus-jsqlparser',
   'org.springdoc:springdoc-openapi-starter-webmvc-ui');

-- Spring Boot 家族版本(含坐标未变的 parent/security/validation/data-redis/websocket/mail/test)3.5.16 → 4.1.1
UPDATE `sys_oss_component` SET `current_version` = '4.1.1'
 WHERE `component_type` = 'MAVEN' AND `package_ref` LIKE 'org.springframework.boot:%';

-- Boot 4 BOM 决定的版本漂移(台账记实际锁定版本)
UPDATE `sys_oss_component` SET `current_version` = '9.7.0'   WHERE `component_type` = 'MAVEN' AND `package_ref` = 'com.mysql:mysql-connector-j';
UPDATE `sys_oss_component` SET `current_version` = '1.18.46' WHERE `component_type` = 'MAVEN' AND `package_ref` = 'org.projectlombok:lombok';

-- ------------------------------------------------------------
-- V10.59 工具箱 JSON ↔ YAML 转换引入 js-yaml(2026-10-20)
--   NPM 直接依赖登记台账(uk_type_ref 幂等),NPM 行统一置 RENOVATE。
-- ------------------------------------------------------------
INSERT IGNORE INTO `sys_oss_component` (`name`, `component_type`, `package_ref`, `current_version`, `license`, `repo_url`, `purpose`, `integration_status`) VALUES
('js-yaml', 'NPM', 'js-yaml', '4.3.2', 'MIT', 'https://github.com/nodeca/js-yaml', '工具箱 JSON ↔ YAML 转换', 'FULL');
UPDATE `sys_oss_component` SET `managed_by` = 'RENOVATE'
 WHERE `component_type` = 'NPM' AND `package_ref` = 'js-yaml';

-- ------------------------------------------------------------
-- V10.60 工具箱文件工具引入 fflate(2026-10-20)
--   NPM 直接依赖登记台账(uk_type_ref 幂等),NPM 行统一置 RENOVATE。
-- ------------------------------------------------------------
INSERT IGNORE INTO `sys_oss_component` (`name`, `component_type`, `package_ref`, `current_version`, `license`, `repo_url`, `purpose`, `integration_status`) VALUES
('fflate', 'NPM', 'fflate', '0.8.2', 'MIT', 'https://github.com/101arrowz/fflate', '工具箱 ZIP 打包与解压', 'FULL');
UPDATE `sys_oss_component` SET `managed_by` = 'RENOVATE'
 WHERE `component_type` = 'NPM' AND `package_ref` = 'fflate';

-- ------------------------------------------------------------
-- V10.69 比特口袋在线工具数据格式转换引入 yaml / smol-toml(2026-10-22)
--   两者都只按需动态加载;NPM 直接依赖登记台账,NPM 行统一置 RENOVATE。
-- ------------------------------------------------------------
INSERT IGNORE INTO `sys_oss_component` (`name`, `component_type`, `package_ref`, `current_version`, `license`, `repo_url`, `purpose`, `integration_status`) VALUES
('yaml', 'NPM', 'yaml', '2.9.1', 'ISC', 'https://github.com/eemeli/yaml', '比特口袋数据格式转换 YAML 解析', 'FULL'),
('smol-toml', 'NPM', 'smol-toml', '1.9.1', 'BSD-3-Clause', 'https://github.com/squirrelchat/smol-toml', '比特口袋数据格式转换 TOML 解析', 'FULL');
UPDATE `sys_oss_component` SET `managed_by` = 'RENOVATE'
 WHERE `component_type` = 'NPM' AND `package_ref` IN ('yaml', 'smol-toml');


-- ------------------------------------------------------------
-- V10.75 产品访问与下载日统计(2026-10-27)
--   运维页「咔哒 / 比特口袋」统计改读本表(原口径扫 access 日志:
--   nginx /files 静态直出,下载请求不进后端日志,下载数恒为 0)。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `report_product_stat` (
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
-- V10.76 咔哒卡带社区发布与人工审核(2026-10-27)
--   提交内容先落库等审核；通过后写 /files/kada/snippets/community/ 并重建索引。
--   只加表，不改既有数据；content_json 是规范化后的子集 Config。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_kada_snippet` (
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

-- ------------------------------------------------------------
-- V10.78 记账多账户（2026-10-29）
--   新增家庭记账账户表 + 记账明细挂账户；DDL 与 schema.sql 第 68 节逐字一致。
--   历史记录 account_id 为空 = 未归属账户，不迁移、不重算，只提示。
--   重复执行安全：建表 IF NOT EXISTS，加列走 information_schema 判定，字典 INSERT IGNORE。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `family_book_account` (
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

-- 记账明细挂账户：三列各自判定，避免「只加了其中一两列」的库被整体跳过
SET @add_book_record_account := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `family_book_record` ADD COLUMN `account_id` BIGINT DEFAULT NULL COMMENT ''账户ID(EXPENSE=付款账户/INCOME=收款账户;V10.78)'' AFTER `created_by`',
    'SELECT ''skip: family_book_record.account_id already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_book_record' AND COLUMN_NAME = 'account_id'
);
PREPARE add_book_record_account_stmt FROM @add_book_record_account;
EXECUTE add_book_record_account_stmt;
DEALLOCATE PREPARE add_book_record_account_stmt;

SET @add_book_record_from_account := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `family_book_record` ADD COLUMN `from_account_id` BIGINT DEFAULT NULL COMMENT ''转出账户(TRANSFER;可空=转到账户外,如买入理财/取现;V10.78)'' AFTER `account_id`',
    'SELECT ''skip: family_book_record.from_account_id already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_book_record' AND COLUMN_NAME = 'from_account_id'
);
PREPARE add_book_record_from_account_stmt FROM @add_book_record_from_account;
EXECUTE add_book_record_from_account_stmt;
DEALLOCATE PREPARE add_book_record_from_account_stmt;

SET @add_book_record_to_account := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `family_book_record` ADD COLUMN `to_account_id` BIGINT DEFAULT NULL COMMENT ''转入账户(TRANSFER;可空=账户外转入,如赎回/存现;V10.78)'' AFTER `from_account_id`',
    'SELECT ''skip: family_book_record.to_account_id already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_book_record' AND COLUMN_NAME = 'to_account_id'
);
PREPARE add_book_record_to_account_stmt FROM @add_book_record_to_account;
EXECUTE add_book_record_to_account_stmt;
DEALLOCATE PREPARE add_book_record_to_account_stmt;

INSERT IGNORE INTO `sys_dict_item` (`dict_group`, `dict_value`, `meaning`) VALUES
('book_account_type', 'CASH',   '现金'),
('book_account_type', 'BANK',   '银行卡'),
('book_account_type', 'ALIPAY', '支付宝'),
('book_account_type', 'WECHAT', '微信'),
('book_account_type', 'CREDIT', '信用卡'),
('book_account_type', 'OTHER',  '其他');

-- ------------------------------------------------------------
-- V10.79 家谱并入家庭成员(2026-10-29)
--   ① 家谱入口并入「家庭成员」页,停用独立 home 模块(旧 /tree 路由仍跳转)
--   ② 历史数据配偶关系可能只写一侧,按反向引用补齐,保证图谱能连上
--   ③ 家谱列表按 family_id 查询,补复合索引(等值 + 主键排序)
--   全部幂等,可重复执行。
-- ------------------------------------------------------------
UPDATE `sys_home_module` SET `enabled` = 0 WHERE `code` = 'tree' AND `family_id` IS NULL;

UPDATE `family_tree` t
JOIN `family_tree` s ON s.`spouse_id` = t.`id` AND s.`family_id` = t.`family_id` AND s.`deleted` = 0
SET t.`spouse_id` = s.`id`
WHERE t.`spouse_id` IS NULL AND t.`deleted` = 0;

SET @has_tree_family_idx := (SELECT COUNT(*) FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_tree' AND INDEX_NAME = 'idx_family_deleted_id');
SET @add_tree_family_idx := IF(@has_tree_family_idx = 0,
  'ALTER TABLE `family_tree` ADD KEY `idx_family_deleted_id` (`family_id`, `deleted`, `id`)',
  'SELECT 1');
PREPARE add_tree_family_idx_stmt FROM @add_tree_family_idx;
EXECUTE add_tree_family_idx_stmt;
DEALLOCATE PREPARE add_tree_family_idx_stmt;

-- ------------------------------------------------------------
-- V10.80 理财储蓄(2026-10-29)
--   新增家庭理财持仓表 + 理财相关字典;DDL 与 schema.sql 第 69 节逐字一致。
--   本金不计支出,收益由用户赎回时勾选入账;*_record_id 指向记账明细防重复入账。
--   重复执行安全:建表 IF NOT EXISTS，字典 INSERT IGNORE。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `family_finance_product` (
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

INSERT IGNORE INTO `sys_dict_item` (`dict_group`, `dict_value`, `meaning`) VALUES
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
-- V10.85 导航新增「家庭」分类(2026-10-29)
--   物品定位/家庭公告/智能家居/工具箱 从生活组拆到 family 组,前端 NAV_GROUP_ORDER
--   固定 content → life → family → social → system;category 是纯展示字段,不动 sort_order。
--   重复执行安全:UPDATE 自带 category <> 'family' 守卫;只改全局模块行。
-- ------------------------------------------------------------
UPDATE `sys_home_module` SET `category` = 'family'
WHERE `family_id` IS NULL
  AND `code` IN ('item', 'announcement', 'iot', 'tools')
  AND `category` <> 'family';

-- ------------------------------------------------------------
-- V10.86 家庭日程整合 阶段A:提醒关联计划(2026-10-29)
--   family_reminder 加 plan_id:非空=由家庭计划托管(单向 计划→提醒),计划侧单事务维护。
--   MySQL 8 无 ADD COLUMN IF NOT EXISTS,information_schema 守卫幂等;索引同守卫。
-- ------------------------------------------------------------
SET @has := (SELECT COUNT(*) FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_reminder'
               AND COLUMN_NAME = 'plan_id');
SET @sql := IF(@has = 0,
  'ALTER TABLE `family_reminder` ADD COLUMN `plan_id` BIGINT DEFAULT NULL COMMENT ''关联计划ID(family_plan.id;NULL=独立提醒)'' AFTER `done`',
  'SELECT 1');
PREPARE add_reminder_plan_stmt FROM @sql;
EXECUTE add_reminder_plan_stmt;
DEALLOCATE PREPARE add_reminder_plan_stmt;

SET @has := (SELECT COUNT(*) FROM information_schema.STATISTICS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_reminder'
               AND INDEX_NAME = 'idx_plan');
SET @sql := IF(@has = 0,
  'ALTER TABLE `family_reminder` ADD KEY `idx_plan` (`plan_id`)',
  'SELECT 1');
PREPARE add_reminder_plan_idx_stmt FROM @sql;
EXECUTE add_reminder_plan_idx_stmt;
DEALLOCATE PREPARE add_reminder_plan_idx_stmt;

-- ------------------------------------------------------------
-- V10.88 家庭日程整合 阶段B:入口收口(2026-10-30)
--   「今日提醒」「纪念日」并入 /plan 三页签,首页模块行置 enabled=0;
--   保留行与 NAV_PATHS 映射,旧路由 /reminder、/anniversary 走前端 redirect。
--   重复执行安全:UPDATE 自带 enabled <> 0 守卫;只改全局模块行。
-- ------------------------------------------------------------
UPDATE `sys_home_module` SET `enabled` = 0
WHERE `family_id` IS NULL
  AND `code` IN ('reminder', 'anniversary')
  AND `enabled` <> 0;

-- ------------------------------------------------------------
-- V10.89 记账预算（2026-10-30）
--   新增家庭记账预算表（按支出分类的月度预算），DDL 与 schema.sql 第 70 节逐字一致。
--   当月已花不落库，由明细实时汇总；同一家庭同一分类只允许一条有效预算，服务层校验。
--   重复执行安全：建表 IF NOT EXISTS。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `family_book_budget` (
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
-- V10.91 家庭日程整合 阶段C:纪念日提前提醒(2026-10-30)
--   family_anniversary 加 remind_days_before(0/NULL=不提醒,1-30)与 remind_time(空=08:00)。
--   到点由 AnniversaryReminderService 定时扫描给全家发站内通知;倒计时口径不变。
--   重复执行安全:information_schema 守卫,列已存在则跳过。
-- ------------------------------------------------------------
SET @has := (SELECT COUNT(*) FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_anniversary'
               AND COLUMN_NAME = 'remind_days_before');
SET @sql := IF(@has = 0,
  'ALTER TABLE `family_anniversary` ADD COLUMN `remind_days_before` SMALLINT DEFAULT NULL COMMENT ''提前几天提醒（0或NULL=不提醒,1-30）'' AFTER `recurring`',
  'SELECT 1');
PREPARE add_anniv_days_stmt FROM @sql;
EXECUTE add_anniv_days_stmt;
DEALLOCATE PREPARE add_anniv_days_stmt;

SET @has := (SELECT COUNT(*) FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_anniversary'
               AND COLUMN_NAME = 'remind_time');
SET @sql := IF(@has = 0,
  'ALTER TABLE `family_anniversary` ADD COLUMN `remind_time` TIME DEFAULT NULL COMMENT ''提醒时刻（空=默认08:00）'' AFTER `remind_days_before`',
  'SELECT 1');
PREPARE add_anniv_time_stmt FROM @sql;
EXECUTE add_anniv_time_stmt;
DEALLOCATE PREPARE add_anniv_time_stmt;

-- ------------------------------------------------------------
-- V10.92 家庭日程整合 阶段D:愿望单来源对接(2026-10-30)
--   content_wish 加 source_type/source_id/source_title 三列(均可空,空=直接添加)。
--   source_id 用 VARCHAR(64):放映厅条目 ID 是媒体引擎的 GUID,不能存 BIGINT。
--   source_title 存来源标题快照,来源被删后愿望卡仍可显示。
--   字典组 wish_source 四个取值;重复执行安全:列走 information_schema 守卫,
--   字典行走 INSERT IGNORE(uk_group_value 唯一)。
-- ------------------------------------------------------------
SET @has := (SELECT COUNT(*) FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_wish'
               AND COLUMN_NAME = 'source_type');
SET @sql := IF(@has = 0,
  'ALTER TABLE `content_wish` ADD COLUMN `source_type` VARCHAR(20) DEFAULT NULL COMMENT ''来源: CINEMA放映厅/ANNIVERSARY纪念日/GAME小游戏/PLAN家庭计划(NUL=直接添加)'' AFTER `category`',
  'SELECT 1');
PREPARE add_wish_source_type_stmt FROM @sql;
EXECUTE add_wish_source_type_stmt;
DEALLOCATE PREPARE add_wish_source_type_stmt;

SET @has := (SELECT COUNT(*) FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_wish'
               AND COLUMN_NAME = 'source_id');
SET @sql := IF(@has = 0,
  'ALTER TABLE `content_wish` ADD COLUMN `source_id` VARCHAR(64) DEFAULT NULL COMMENT ''来源记录ID(字符串,兼容媒体引擎条目ID;可空)'' AFTER `source_type`',
  'SELECT 1');
PREPARE add_wish_source_id_stmt FROM @sql;
EXECUTE add_wish_source_id_stmt;
DEALLOCATE PREPARE add_wish_source_id_stmt;

SET @has := (SELECT COUNT(*) FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_wish'
               AND COLUMN_NAME = 'source_title');
SET @sql := IF(@has = 0,
  'ALTER TABLE `content_wish` ADD COLUMN `source_title` VARCHAR(100) DEFAULT NULL COMMENT ''来源标题快照(来源被删也能显示)'' AFTER `source_id`',
  'SELECT 1');
PREPARE add_wish_source_title_stmt FROM @sql;
EXECUTE add_wish_source_title_stmt;
DEALLOCATE PREPARE add_wish_source_title_stmt;

INSERT IGNORE INTO `sys_dict_item` (`dict_group`, `dict_value`, `meaning`) VALUES
('wish_source', 'CINEMA',      '放映厅'),
('wish_source', 'ANNIVERSARY', '纪念日'),
('wish_source', 'GAME',        '小游戏'),
('wish_source', 'PLAN',        '家庭计划');

-- ------------------------------------------------------------
-- V10.94 成员分组调整(2026-10-30)
--   「家庭成员」从 social 组并入 family 组并排在组内首位(member 3 < item 4),
--   「成员」分组随 NAV_GROUP_ORDER 去掉 social 而消失。
--   幂等:只有仍停在旧分组时才更新,重复执行无副作用。改完须重启后端(模块内存缓存)。
-- ------------------------------------------------------------
UPDATE `sys_home_module` SET `category`='family', `sort_order`=3
 WHERE `code`='member' AND `family_id` IS NULL
   AND (`category` <> 'family' OR `sort_order` <> 3);

-- ------------------------------------------------------------
-- V10.93 日程提醒重构 阶段A:日历基础数据(2026-10-30)
--   新增 sys_holiday(法定节假日与调休,全局按年维护)+ 2026 全年种子;
--   农历/节气/传统节日由 Hutool 现算,不落库,缺年份时日历只少「休/班」角标。
--   重复执行安全:建表 IF NOT EXISTS;种子 INSERT ... ON DUPLICATE KEY UPDATE。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_holiday` (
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
('2026', '2026-10-10', '国庆节', 'WORKDAY')
ON DUPLICATE KEY UPDATE
  `year` = VALUES(`year`),
  `name` = VALUES(`name`),
  `type` = VALUES(`type`);

INSERT IGNORE INTO `sys_dict_item` (`dict_group`, `dict_value`, `meaning`) VALUES
('holiday_type', 'HOLIDAY', '放假'),
('holiday_type', 'WORKDAY', '补班');

-- ------------------------------------------------------------
-- V10.95 日程提醒重构 阶段B:循环提醒扩展 + 按日完成(2026-10-30)
--   ① family_reminder 加 4 列:calendar(阳历/农历)、lunar_month、lunar_day、is_leap;
--      每年重复按阳历月日或农历月日判定(阳历 2/29 只在闰年触发,农历闰月在无该闰月年份跳过);
--   ② 新表 family_reminder_check:循环提醒按 (提醒, 日期) 记完成,一次性提醒仍用 done 列;
--   ③ 字典 reminder_repeat 增 YEARLY。
--   重复执行安全:列走 information_schema 守卫,建表 IF NOT EXISTS,字典 INSERT IGNORE。
-- ------------------------------------------------------------
SET @has := (SELECT COUNT(*) FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_reminder'
               AND COLUMN_NAME = 'calendar');
SET @sql := IF(@has = 0,
  'ALTER TABLE `family_reminder` ADD COLUMN `calendar` VARCHAR(20) NOT NULL DEFAULT ''solar'' COMMENT ''历法: solar阳历/lunar农历（仅每年重复时有意义）'' AFTER `repeat_type`',
  'SELECT 1');
PREPARE add_reminder_calendar_stmt FROM @sql;
EXECUTE add_reminder_calendar_stmt;
DEALLOCATE PREPARE add_reminder_calendar_stmt;

SET @has := (SELECT COUNT(*) FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_reminder'
               AND COLUMN_NAME = 'lunar_month');
SET @sql := IF(@has = 0,
  'ALTER TABLE `family_reminder` ADD COLUMN `lunar_month` TINYINT DEFAULT NULL COMMENT ''农历月(1-12,农历每年时必填)'' AFTER `calendar`',
  'SELECT 1');
PREPARE add_reminder_lunar_month_stmt FROM @sql;
EXECUTE add_reminder_lunar_month_stmt;
DEALLOCATE PREPARE add_reminder_lunar_month_stmt;

SET @has := (SELECT COUNT(*) FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_reminder'
               AND COLUMN_NAME = 'lunar_day');
SET @sql := IF(@has = 0,
  'ALTER TABLE `family_reminder` ADD COLUMN `lunar_day` TINYINT DEFAULT NULL COMMENT ''农历日(1-30,农历每年时必填)'' AFTER `lunar_month`',
  'SELECT 1');
PREPARE add_reminder_lunar_day_stmt FROM @sql;
EXECUTE add_reminder_lunar_day_stmt;
DEALLOCATE PREPARE add_reminder_lunar_day_stmt;

SET @has := (SELECT COUNT(*) FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_reminder'
               AND COLUMN_NAME = 'is_leap');
SET @sql := IF(@has = 0,
  'ALTER TABLE `family_reminder` ADD COLUMN `is_leap` TINYINT NOT NULL DEFAULT 0 COMMENT ''农历是否闰月: 0否/1是（当年无该闰月则不触发）'' AFTER `lunar_day`',
  'SELECT 1');
PREPARE add_reminder_is_leap_stmt FROM @sql;
EXECUTE add_reminder_is_leap_stmt;
DEALLOCATE PREPARE add_reminder_is_leap_stmt;

CREATE TABLE IF NOT EXISTS `family_reminder_check` (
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

INSERT IGNORE INTO `sys_dict_item` (`dict_group`, `dict_value`, `meaning`) VALUES
('reminder_repeat', 'YEARLY', '每年');

-- ------------------------------------------------------------
-- V10.96 日程提醒 阶段C:入口文案(2026-10-30)
--   「家庭计划」改「日程提醒」(月历 + 当日详情 + 清单);path 仍 /plan,code 不变。
--   改完需重启后端(HomeModuleService 是内存缓存,直接改库不生效)。
--   重复执行安全:UPDATE 自带 title 守卫;只改全局模块行。
-- ------------------------------------------------------------
UPDATE `sys_home_module` SET `title` = '日程提醒'
WHERE `family_id` IS NULL
  AND `code` = 'plan'
  AND `title` <> '日程提醒';

-- ------------------------------------------------------------
-- V10.98 记账本进阶:周期账目模板(2026-10-30)
--   family_book_recurring:按周期自动生成普通记账流水(房租/工资/定投等)。
--   生成的记录就是 family_book_record 普通行,不改明细结构;模板只记「生成到哪天」
--   (last_generated_date),每日定时任务按它条件更新抢占,重复跑不会重复插入。
--   重复执行安全:CREATE TABLE IF NOT EXISTS。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `family_book_recurring` (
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
-- V10.99 记账本细粒度可见性:家长按成员配置账本档位(2026-10-30)
--   family_book_permission:一行一个成员,档位 NONE/READ/WRITE/MANAGE。
--   没有配置行 = 默认 WRITE(可记账),维持历史「家庭成员都能读写账本」的口径;
--   家长(OWNER)恒为 MANAGE 且不能被降级。改档立即生效,服务端不缓存。
--   重复执行安全:CREATE TABLE IF NOT EXISTS / INSERT IGNORE。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `family_book_permission` (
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

INSERT IGNORE INTO `sys_dict_item` (`dict_group`, `dict_value`, `meaning`) VALUES
('book_perm_level', 'NONE',   '不可见'),
('book_perm_level', 'READ',   '只读'),
('book_perm_level', 'WRITE',  '可记账'),
('book_perm_level', 'MANAGE', '可管理');

-- ------------------------------------------------------------
-- V11.7 小游戏:外部网页游戏(LINK)+ 站点账号(2026-11-02)
--   game_info 加 link_url(LINK 类型存外部网址),file_url 放开可空(LINK 无文件);
--   game_site_account 一人一游戏一行,密码只存 AES-GCM 密文(ENC(Base64)),删除即物理删。
--   重复执行安全:information_schema 条件加列 / MODIFY 幂等 / CREATE TABLE IF NOT EXISTS。
-- ------------------------------------------------------------
SET @add_game_link := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `game_info` ADD COLUMN `link_url` VARCHAR(500) DEFAULT NULL COMMENT ''外部网页游戏地址(仅 LINK 类型,http/https)'' AFTER `file_url`',
    'SELECT ''skip: game_info.link_url already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_info' AND COLUMN_NAME = 'link_url'
);
PREPARE add_game_link_stmt FROM @add_game_link;
EXECUTE add_game_link_stmt;
DEALLOCATE PREPARE add_game_link_stmt;

ALTER TABLE `game_info` MODIFY COLUMN `file_url` VARCHAR(500) NULL COMMENT '文件URL(/files/games/...,LINK 类型为空)';

CREATE TABLE IF NOT EXISTS `game_site_account` (
  `id`            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `game_id`       BIGINT       NOT NULL COMMENT '游戏ID(game_info.id)',
  `user_id`       BIGINT       NOT NULL COMMENT '所属成员ID(只存自己的账号)',
  `site_username` VARCHAR(100) DEFAULT NULL COMMENT '站点用户名',
  `site_password` VARCHAR(500) DEFAULT NULL COMMENT '站点密码(AES-GCM 密文 ENC(Base64))',
  `remark`        VARCHAR(200) DEFAULT NULL COMMENT '备注',
  `created_at`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `updated_at`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_game_user` (`game_id`, `user_id`),
  KEY `idx_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='游戏站点账号(外部网页游戏登录信息,密码加密存储)';

-- ------------------------------------------------------------
-- V11.8 小游戏分类(2026-11-02)
--   game_info 加 category(ACTION/PUZZLE/CASUAL/SIMULATION/ADVENTURE/RPG/STRATEGY/ARCADE/OTHER),
--   页面按分类筛选;已存在的游戏统一落 OTHER,不猜分类。
--   重复执行安全:information_schema 条件加列 / INSERT IGNORE。
-- ------------------------------------------------------------
SET @add_game_category := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `game_info` ADD COLUMN `category` VARCHAR(20) NOT NULL DEFAULT ''OTHER'' COMMENT ''分类:ACTION动作/PUZZLE益智/CASUAL休闲/SIMULATION模拟养成/ADVENTURE冒险/RPG角色扮演/STRATEGY策略/ARCADE街机/OTHER其他'' AFTER `type`',
    'SELECT ''skip: game_info.category already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_info' AND COLUMN_NAME = 'category'
);
PREPARE add_game_category_stmt FROM @add_game_category;
EXECUTE add_game_category_stmt;
DEALLOCATE PREPARE add_game_category_stmt;

INSERT IGNORE INTO `sys_dict_item` (`dict_group`, `dict_value`, `meaning`) VALUES
('game_category', 'ACTION',     '动作'),
('game_category', 'PUZZLE',     '益智'),
('game_category', 'CASUAL',     '休闲'),
('game_category', 'SIMULATION', '模拟养成'),
('game_category', 'ADVENTURE',  '冒险'),
('game_category', 'RPG',        '角色扮演'),
('game_category', 'STRATEGY',   '策略'),
('game_category', 'ARCADE',     '街机'),
('game_category', 'OTHER',      '其他');

-- ------------------------------------------------------------
-- V11.9 小游戏系列(2026-11-02)
--   game_info 加 series:同一作品的不同版本归入一个系列(如「宝可梦」),可手动填写,
--   也可在导入/新增时按名称自动归类,或对存量未归类的游戏批量自动归类。
--   重复执行安全:information_schema 条件加列。
-- ------------------------------------------------------------
SET @add_game_series := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `game_info` ADD COLUMN `series` VARCHAR(50) DEFAULT NULL COMMENT ''游戏系列(手动填写或按名称自动归类,如「宝可梦」)'' AFTER `category`',
    'SELECT ''skip: game_info.series already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_info' AND COLUMN_NAME = 'series'
);
PREPARE add_game_series_stmt FROM @add_game_series;
EXECUTE add_game_series_stmt;
DEALLOCATE PREPARE add_game_series_stmt;

-- ------------------------------------------------------------
-- 开源组件升级 P0:台账版本轨道降噪 + 后端补丁版本(2026-11-02)
--   MySQL 服务与 Connector/J 只跟踪 8.4 LTS 补丁线,不跟 26.x 创新版/日历版本线,
--   置 IGNORED 免得 GitHub latest 每次都被当成可升级项;后端补丁同步记实际锁定版本。
--   重复执行安全:全部为幂等 UPDATE。
-- ------------------------------------------------------------
UPDATE `sys_oss_component` SET `status` = 'IGNORED',
       `purpose` = '关系型数据库(业务数据持久化,端口 6306);跟踪 8.4 LTS,不跟 26.x 创新版'
 WHERE `component_type` = 'SERVICE' AND `package_ref` = 'mysql/mysql-server';
UPDATE `sys_oss_component` SET `status` = 'IGNORED',
       `purpose` = 'MySQL 驱动(跟踪 8.4 LTS,不跟 26.x 日历版本线)'
 WHERE `component_type` = 'MAVEN' AND `package_ref` = 'com.mysql:mysql-connector-j';

UPDATE `sys_oss_component` SET `current_version` = '4.1.2'
 WHERE `component_type` = 'MAVEN' AND `package_ref` LIKE 'org.springframework.boot:%';
UPDATE `sys_oss_component` SET `current_version` = '3.5.18'
 WHERE `component_type` = 'MAVEN' AND `package_ref` IN (
   'com.baomidou:mybatis-plus-spring-boot4-starter',
   'com.baomidou:mybatis-plus-jsqlparser');
UPDATE `sys_oss_component` SET `current_version` = '0.12.7'
 WHERE `component_type` = 'MAVEN' AND `package_ref` IN (
   'io.jsonwebtoken:jjwt-api',
   'io.jsonwebtoken:jjwt-impl',
   'io.jsonwebtoken:jjwt-jackson');
UPDATE `sys_oss_component` SET `current_version` = '5.8.48'
 WHERE `component_type` = 'MAVEN' AND `package_ref` = 'cn.hutool:hutool-all';
UPDATE `sys_oss_component` SET `current_version` = '3.2.0'
 WHERE `component_type` = 'MAVEN' AND `package_ref` = 'org.springdoc:springdoc-openapi-starter-webmvc-ui';
UPDATE `sys_oss_component` SET `current_version` = '1.18.48',
       `purpose` = '编译期样板代码生成(Boot 4.1.2 BOM 托管)'
 WHERE `component_type` = 'MAVEN' AND `package_ref` = 'org.projectlombok:lombok';

-- ------------------------------------------------------------
-- 开源组件升级 P2:前端运行时补丁/小版本(2026-11-02)
--   记 package-lock.json 实际锁定版本(--save-exact);simple-mind-map 的 latest 是
--   预发布 0.14.0-fix.3,不写回台账,保持 0.14.0。重复执行安全:全部为幂等 UPDATE。
-- ------------------------------------------------------------
UPDATE `sys_oss_component` SET `current_version` = '3.5.44'
 WHERE `component_type` = 'NPM' AND `package_ref` = 'vue';
UPDATE `sys_oss_component` SET `current_version` = '2.14.7'
 WHERE `component_type` = 'NPM' AND `package_ref` = 'element-plus';
UPDATE `sys_oss_component` SET `current_version` = '1.21.0'
 WHERE `component_type` = 'NPM' AND `package_ref` = 'axios';
UPDATE `sys_oss_component` SET `current_version` = '18.1.2'
 WHERE `component_type` = 'NPM' AND `package_ref` = 'marked';
UPDATE `sys_oss_component` SET `current_version` = '1.7.4'
 WHERE `component_type` = 'NPM' AND `package_ref` = 'hls.js';
UPDATE `sys_oss_component` SET `current_version` = '6.5.438'
 WHERE `component_type` = 'NPM' AND `package_ref` = 'pdfjs-dist';
UPDATE `sys_oss_component` SET `current_version` = '0.187.0'
 WHERE `component_type` = 'NPM' AND `package_ref` = 'three';
UPDATE `sys_oss_component` SET `current_version` = '0.8.3'
 WHERE `component_type` = 'NPM' AND `package_ref` = 'fflate';
UPDATE `sys_oss_component` SET `current_version` = '5.5.0'
 WHERE `component_type` = 'NPM' AND `package_ref` = 'js-yaml';
UPDATE `sys_oss_component` SET `current_version` = '0.7.1'
 WHERE `component_type` = 'NPM' AND `package_ref` = '@ruffle-rs/ruffle';
UPDATE `sys_oss_component` SET `current_version` = '3.9.10'
 WHERE `component_type` = 'NPM' AND `package_ref` = 'prettier';
UPDATE `sys_oss_component` SET `current_version` = '10.12.0'
 WHERE `component_type` = 'NPM' AND `package_ref` = 'eslint-plugin-vue';
-- ------------------------------------------------------------
-- 开源组件升级 P3:前端工程链 Vite 8(2026-11-02)
--   9 个包同批安装(Vite 8 换 Rolldown 内核 + plugin-vue 6 + vite-plugin-pwa 2 +
--   Vitest 5 + unplugin 两件 + ESLint 10 三件),记 package-lock.json 实际锁定版本。
--   Vue Router / Pinia / vue-i18n 属 P4,此处不动。重复执行安全:全部为幂等 UPDATE。
-- ------------------------------------------------------------
UPDATE `sys_oss_component` SET `current_version` = '8.3.5'
 WHERE `component_type` = 'NPM' AND `package_ref` = 'vite';
UPDATE `sys_oss_component` SET `current_version` = '6.0.10'
 WHERE `component_type` = 'NPM' AND `package_ref` = '@vitejs/plugin-vue';
UPDATE `sys_oss_component` SET `current_version` = '2.0.0'
 WHERE `component_type` = 'NPM' AND `package_ref` = 'vite-plugin-pwa';
UPDATE `sys_oss_component` SET `current_version` = '5.0.5'
 WHERE `component_type` = 'NPM' AND `package_ref` = 'vitest';
UPDATE `sys_oss_component` SET `current_version` = '21.1.0'
 WHERE `component_type` = 'NPM' AND `package_ref` = 'unplugin-auto-import';
UPDATE `sys_oss_component` SET `current_version` = '32.1.0'
 WHERE `component_type` = 'NPM' AND `package_ref` = 'unplugin-vue-components';
UPDATE `sys_oss_component` SET `current_version` = '10.14.0'
 WHERE `component_type` = 'NPM' AND `package_ref` = 'eslint';
UPDATE `sys_oss_component` SET `current_version` = '10.0.1'
 WHERE `component_type` = 'NPM' AND `package_ref` = '@eslint/js';
UPDATE `sys_oss_component` SET `current_version` = '17.14.0'
 WHERE `component_type` = 'NPM' AND `package_ref` = 'globals';

-- ------------------------------------------------------------
-- 开源组件升级 P4:Vue 生态大版本(2026-11-02)
--   3 个包同批安装(避免 peer 半新半旧),记 package-lock.json 实际锁定版本:
--   vue-router 4→5 / pinia 2→4 / vue-i18n 9→11;Vue 本体已在 P2 到 3.5.44。
--   重复执行安全:全部为幂等 UPDATE。
-- ------------------------------------------------------------
UPDATE `sys_oss_component` SET `current_version` = '5.4.0'
 WHERE `component_type` = 'NPM' AND `package_ref` = 'vue-router';
UPDATE `sys_oss_component` SET `current_version` = '4.1.0'
 WHERE `component_type` = 'NPM' AND `package_ref` = 'pinia';
UPDATE `sys_oss_component` SET `current_version` = '11.4.17'
 WHERE `component_type` = 'NPM' AND `package_ref` = 'vue-i18n';

-- ------------------------------------------------------------
-- 开源组件升级 P5:独立服务(2026-11-02)
--   Redis 6.2.6 → 8.10.3(生产实际是 6.2.6:容器沿用了 4 年前的 redis:latest 镜像,
--   台账原记 8.8.1 未探测,已按实跑版本更正);MySQL 8.4.10 → 8.4.11
--   (Ubuntu 26.04 源内最新补丁:8.4.13 未进发行版源,不为此新增第三方 APT 源)。
--   重复执行安全:全部为幂等 UPDATE。
-- ------------------------------------------------------------
UPDATE `sys_oss_component` SET `current_version` = '8.10.3'
 WHERE `component_type` = 'SERVICE' AND `package_ref` = 'redis/redis';
UPDATE `sys_oss_component` SET `current_version` = '8.4.11'
 WHERE `component_type` = 'SERVICE' AND `package_ref` = 'mysql/mysql-server';

-- ------------------------------------------------------------
-- V11.32 网页游戏:站点账号并入家庭保险箱(2026-11-03)
--   旧 game_site_account 的账号密码已是 AES-GCM 密文(盐值同为 sys_parameter.aes-salt),
--   原样搬进 family_vault_item(分类 SITE、保留本人可见),随后删除旧表。
--   重复执行安全:旧表不存在时整段跳过,迁移 SQL 只在 information_schema 判定存在时执行。
-- ------------------------------------------------------------
SET @has_game_site_account := (
  SELECT COUNT(*) FROM information_schema.TABLES
   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_site_account'
);
SET @migrate_game_site_account := IF(@has_game_site_account > 0,
  'INSERT INTO `family_vault_item` (`family_id`, `name`, `category`, `username`, `password_enc`, `url`, `note`, `owner_id`, `visibility`, `deleted`, `created_at`, `updated_at`)
   SELECT g.`family_id`, g.`name`, ''SITE'', a.`site_username`, a.`site_password`, g.`link_url`, a.`remark`, a.`user_id`, ''PRIVATE'', 0, a.`created_at`, a.`updated_at`
     FROM `game_site_account` a
     JOIN `game_info` g ON g.`id` = a.`game_id`
    WHERE g.`link_url` IS NOT NULL
      AND NOT EXISTS (
        SELECT 1 FROM `family_vault_item` v
         WHERE v.`owner_id` = a.`user_id` AND v.`family_id` = g.`family_id`
           AND v.`url` = g.`link_url` AND v.`deleted` = 0)',
  'SELECT ''skip: game_site_account already migrated'' AS msg');
PREPARE migrate_game_site_account_stmt FROM @migrate_game_site_account;
EXECUTE migrate_game_site_account_stmt;
DEALLOCATE PREPARE migrate_game_site_account_stmt;

DROP TABLE IF EXISTS `game_site_account`;

-- ------------------------------------------------------------
-- V11.43 贷款绑定还款账户(2026-11-06)
--   family_loan.account_id  = 初始还款账户(第 1 期起),空 = 不自动记账;
--   family_loan_event.account_id = ACCOUNT_CHANGE 事件生效后(第 N 期还款之后,即第 N+1 期起)的还款账户,空=从此停止自动记账;
--   family_loan_repay = 已记进记账本的期次台账,(loan_id, period) 唯一,保证重复同步不重复记账。
--   重复执行安全:information_schema 条件加列 / CREATE TABLE IF NOT EXISTS / INSERT IGNORE。
-- ------------------------------------------------------------
SET @add_loan_account := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `family_loan` ADD COLUMN `account_id` BIGINT DEFAULT NULL COMMENT ''还款账户ID(family_book_account.id;空=不自动记账)'' AFTER `rate`',
    'SELECT ''skip: family_loan.account_id already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_loan' AND COLUMN_NAME = 'account_id'
);
PREPARE add_loan_account_stmt FROM @add_loan_account;
EXECUTE add_loan_account_stmt;
DEALLOCATE PREPARE add_loan_account_stmt;

SET @add_loan_event_account := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `family_loan_event` ADD COLUMN `account_id` BIGINT DEFAULT NULL COMMENT ''变更后的还款账户ID(ACCOUNT_CHANGE时有效;空=从此不自动记账)'' AFTER `strategy`',
    'SELECT ''skip: family_loan_event.account_id already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_loan_event' AND COLUMN_NAME = 'account_id'
);
PREPARE add_loan_event_account_stmt FROM @add_loan_event_account;
EXECUTE add_loan_event_account_stmt;
DEALLOCATE PREPARE add_loan_event_account_stmt;

ALTER TABLE `family_loan_event`
  MODIFY COLUMN `type` VARCHAR(20) NOT NULL COMMENT '事件类型: RATE_CHANGE利率调整/PREPAY提前还款/ACCOUNT_CHANGE换还款账户';

CREATE TABLE IF NOT EXISTS `family_loan_repay` (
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

INSERT IGNORE INTO `sys_dict_item` (`dict_group`, `dict_value`, `meaning`) VALUES
('loan_event_type', 'ACCOUNT_CHANGE', '还款账户变更');

-- ------------------------------------------------------------
-- V11.46 贷款首次绑定还款账户(2026-11-06)
--   未绑定初始账户时,「第 1 期还款之后换账户」实际是首次绑定:并成初始账户(第 1 期起生效),
--   否则第 1 期永远没有账户、不会自动记账(用户按「绑定账户的日期」填事件时最容易踩)。
--   已有初始账户时不动 —— 那才是真正的换账户(第 N+1 期起)。
--   重复执行安全:UPDATE 带 account_id IS NULL 守卫;DELETE 只删与新初始账户同额、无备注的冗余事件。
-- ------------------------------------------------------------
UPDATE `family_loan` l
  JOIN `family_loan_event` e ON e.`loan_id` = l.`id`
   SET l.`account_id` = e.`account_id`
 WHERE l.`account_id` IS NULL
   AND e.`type` = 'ACCOUNT_CHANGE'
   AND e.`effective_period` = 1
   AND e.`account_id` IS NOT NULL;

DELETE e FROM `family_loan_event` e
  JOIN `family_loan` l ON l.`id` = e.`loan_id`
 WHERE e.`type` = 'ACCOUNT_CHANGE'
   AND e.`effective_period` = 1
   AND e.`note` IS NULL
   AND e.`account_id` = l.`account_id`;

-- ------------------------------------------------------------
-- V11.55 聊天消息富内容化(2026-11-07)
--   family_chat_message 增加 msg_type(消息类型)与 payload(结构化 JSON 负载):
--   TEXT 为存量默认值零迁移;非 TEXT 类型(IMAGE/LINK/CARD/GAME_INVITE/CALL)的
--   展示数据存 payload(≤4KB),content 保留文本摘要(卡片标题/链接地址)。
--   重复执行安全:information_schema 条件加列,列存在即跳过。
-- ------------------------------------------------------------
SET @add_chat_msg_type := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `family_chat_message` ADD COLUMN `msg_type` VARCHAR(20) NOT NULL DEFAULT ''TEXT'' COMMENT ''消息类型: TEXT/IMAGE/LINK/CARD/GAME_INVITE/CALL'' AFTER `content`',
    'SELECT ''skip: family_chat_message.msg_type already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_chat_message' AND COLUMN_NAME = 'msg_type'
);
PREPARE add_chat_msg_type_stmt FROM @add_chat_msg_type;
EXECUTE add_chat_msg_type_stmt;
DEALLOCATE PREPARE add_chat_msg_type_stmt;

SET @add_chat_payload := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `family_chat_message` ADD COLUMN `payload` TEXT NULL COMMENT ''结构化负载(JSON,≤4KB,按 msg_type 定义;TEXT 为 NULL)'' AFTER `msg_type`',
    'SELECT ''skip: family_chat_message.payload already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_chat_message' AND COLUMN_NAME = 'payload'
);
PREPARE add_chat_payload_stmt FROM @add_chat_payload;
EXECUTE add_chat_payload_stmt;
DEALLOCATE PREPARE add_chat_payload_stmt;

-- ------------------------------------------------------------
-- V11.55 家庭游戏对战表(2026-11-07,聊天室增强 P4)
--   family_game_match:同种子赛(ASYNC_SEED)与实时对战(REALTIME)的赛程与成绩。
--   结算幂等由应用层保证(同一用户重复 finish 不覆盖);积分按 game_match_win 规则发放。
--   重复执行安全:CREATE TABLE IF NOT EXISTS。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `family_game_match` (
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
-- V11.88 B1:相册自动备份(2026-11-10,Android 能力扩展 P1)
--   ① content_photo.checksum:客户端算好的 SHA-256,服务端只做唯一键去重(不读文件算哈希,
--      2GB 生产机上全量读大图算哈希会打穿内存与 IO)。
--   ② content_photo_album.backup_key:自动备份相册的稳定标识(android:<设备标识>),按标识
--      找相册而不是按名字找——否则用户手建同名相册会被写进去。
--   两处均只加列 + 唯一索引,表数不变(92);存量数据全 NULL(MySQL 唯一索引允许多个 NULL),
--   不影响任何现有照片/相册,不必回填。重复执行安全:information_schema 守卫。
-- ------------------------------------------------------------
SET @has := (SELECT COUNT(*) FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_photo' AND COLUMN_NAME = 'checksum');
SET @sql := IF(@has = 0,
  'ALTER TABLE `content_photo` ADD COLUMN `checksum` VARCHAR(64) DEFAULT NULL COMMENT ''内容 SHA-256(客户端计算,自动备份幂等用;NULL=未参与去重)'' AFTER `live_video_url`',
  'SELECT 1');
PREPARE add_photo_checksum_stmt FROM @sql;
EXECUTE add_photo_checksum_stmt;
DEALLOCATE PREPARE add_photo_checksum_stmt;

SET @has := (SELECT COUNT(*) FROM information_schema.STATISTICS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_photo' AND INDEX_NAME = 'uk_family_checksum');
SET @sql := IF(@has = 0,
  'ALTER TABLE `content_photo` ADD UNIQUE KEY `uk_family_checksum` (`family_id`, `checksum`)',
  'SELECT 1');
PREPARE add_photo_checksum_uk_stmt FROM @sql;
EXECUTE add_photo_checksum_uk_stmt;
DEALLOCATE PREPARE add_photo_checksum_uk_stmt;

SET @has := (SELECT COUNT(*) FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_photo_album' AND COLUMN_NAME = 'backup_key');
SET @sql := IF(@has = 0,
  'ALTER TABLE `content_photo_album` ADD COLUMN `backup_key` VARCHAR(64) DEFAULT NULL COMMENT ''自动备份相册标识(android:<设备标识>;NULL=普通相册),同家庭唯一'' AFTER `source_path`',
  'SELECT 1');
PREPARE add_album_backup_key_stmt FROM @sql;
EXECUTE add_album_backup_key_stmt;
DEALLOCATE PREPARE add_album_backup_key_stmt;

SET @has := (SELECT COUNT(*) FROM information_schema.STATISTICS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_photo_album' AND INDEX_NAME = 'uk_family_backup_key');
SET @sql := IF(@has = 0,
  'ALTER TABLE `content_photo_album` ADD UNIQUE KEY `uk_family_backup_key` (`family_id`, `backup_key`)',
  'SELECT 1');
PREPARE add_album_backup_key_uk_stmt FROM @sql;
EXECUTE add_album_backup_key_uk_stmt;
DEALLOCATE PREPARE add_album_backup_key_uk_stmt;

-- ------------------------------------------------------------
-- 家庭文件(2026-11-11,V12.2):通用文件入口(分享收件「存到文件」/文件页上传)
--   只新增一张表,按 family_id 隔离,软删;游客不可见(FileAccessMapper 不登记)
--   幂等:CREATE TABLE IF NOT EXISTS,重复执行安全
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `family_file` (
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

-- ------------------------------------------------------------
-- 「一起玩」房间(2026-11-11,V12.8)
--   family_game_room + family_game_room_member:2~8 人 PK/合作房间。
--   只新增两张表,按 family_id 隔离,软删;实时盘面状态不落库(房主经 WS 广播)。
--   幂等:CREATE TABLE IF NOT EXISTS,重复执行安全。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `family_game_room` (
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

CREATE TABLE IF NOT EXISTS `family_game_room_member` (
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
-- 用户界面偏好(2026-11-13,V12.13):首页布局跟账号走,换设备登录即恢复
--   一人一键一行,不带 family_id(布局跟人走)、不做逻辑删除(恢复默认是覆盖写)
--   幂等:CREATE TABLE IF NOT EXISTS,重复执行安全
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_user_pref` (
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
-- 亲友圈与跨家庭分享(2026-11-13,V12.18):3 张新表 + 家庭策略两列
--   ① family_circle / family_circle_member:家庭之间的「可分享关系」容器,
--      入圈不共享内容;公婆圈与岳父母圈默认互不相通。
--   ② content_audience:分享时把圈展开成逐家庭行,列表只多一个等值条件。
--   ③ sys_family_info.circle_enabled / share_policy:家庭级开关与外分享策略。
--   表数 96 → 99;幂等:CREATE TABLE IF NOT EXISTS + information_schema 守卫 + INSERT IGNORE。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `family_circle` (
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

CREATE TABLE IF NOT EXISTS `family_circle_member` (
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

CREATE TABLE IF NOT EXISTS `content_audience` (
  `id`               BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `content_type`     VARCHAR(20) NOT NULL COMMENT '内容类型: photo/album/video/blog/diary/wish/book',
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

SET @has := (SELECT COUNT(*) FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_family_info' AND COLUMN_NAME = 'circle_enabled');
SET @sql := IF(@has = 0,
  'ALTER TABLE `sys_family_info` ADD COLUMN `circle_enabled` TINYINT NOT NULL DEFAULT 1 COMMENT ''0=本家庭不参与亲友圈(加入也不生效)'' AFTER `share_token`',
  'SELECT 1');
PREPARE add_family_circle_enabled_stmt FROM @sql;
EXECUTE add_family_circle_enabled_stmt;
DEALLOCATE PREPARE add_family_circle_enabled_stmt;

SET @has := (SELECT COUNT(*) FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_family_info' AND COLUMN_NAME = 'share_policy');
SET @sql := IF(@has = 0,
  'ALTER TABLE `sys_family_info` ADD COLUMN `share_policy` VARCHAR(20) NOT NULL DEFAULT ''SELF_ONLY'' COMMENT ''外分享策略: SELF_ONLY只能分享自己创建的/OWNER_ONLY家长可分享家庭共有内容/OFF禁止外分享'' AFTER `circle_enabled`',
  'SELECT 1');
PREPARE add_family_share_policy_stmt FROM @sql;
EXECUTE add_family_share_policy_stmt;
DEALLOCATE PREPARE add_family_share_policy_stmt;

INSERT IGNORE INTO `sys_dict_item` (`dict_group`, `dict_value`, `meaning`) VALUES
('circle_status', 'ACTIVE', '正常'),
('circle_status', 'CLOSED', '已解散'),
('circle_member_status', 'ACTIVE', '在圈'),
('circle_member_status', 'LEFT',   '已退出'),
('share_policy', 'SELF_ONLY',  '只能分享自己创建的'),
('share_policy', 'OWNER_ONLY', '家长可分享家庭共有内容'),
('share_policy', 'OFF',        '禁止对外分享');

-- ------------------------------------------------------------
-- 可见性四档 + 默认分享目标 + 小游戏/物品/智能家居可见性(2026-11-13,V12.23)
--   ① visibility 新增 CIRCLE(亲友圈):自家人 + 发布时选中的圈内家庭(content_audience)。
--   ② family_share_default:家庭级默认分享目标,选「亲友圈」时预勾选。
--   ③ game_info / family_item 加 visibility(四档);sys_iot_device 加 visibility(仅两档)。
--   幂等:INSERT IGNORE + information_schema 条件加列/加索引 + CREATE TABLE IF NOT EXISTS。
-- ------------------------------------------------------------
INSERT IGNORE INTO `sys_dict_item` (`dict_group`, `dict_value`, `meaning`) VALUES
('visibility', 'CIRCLE', '亲友圈可见');

CREATE TABLE IF NOT EXISTS `family_share_default` (
  `id`               BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键',
  `family_id`        BIGINT   NOT NULL COMMENT '本家庭ID',
  `target_family_id` BIGINT   NOT NULL COMMENT '默认分享到的圈内家庭ID',
  `created_by`       BIGINT   DEFAULT NULL COMMENT '设置人用户ID',
  `created_at`       DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_family_target` (`family_id`, `target_family_id`),
  KEY `idx_target` (`target_family_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭默认分享目标(亲友圈预选)';

SET @has := (SELECT COUNT(*) FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_info' AND COLUMN_NAME = 'visibility');
SET @sql := IF(@has = 0,
  'ALTER TABLE `game_info` ADD COLUMN `visibility` VARCHAR(20) NOT NULL DEFAULT ''FAMILY'' COMMENT ''可见范围:PRIVATE仅导入人+家长/CIRCLE亲友圈/FAMILY家庭/PUBLIC公开'' AFTER `status`',
  'SELECT 1');
PREPARE add_game_visibility_stmt FROM @sql;
EXECUTE add_game_visibility_stmt;
DEALLOCATE PREPARE add_game_visibility_stmt;

SET @has := (SELECT COUNT(*) FROM information_schema.STATISTICS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_info' AND INDEX_NAME = 'idx_family_visibility');
SET @sql := IF(@has = 0,
  'ALTER TABLE `game_info` ADD KEY `idx_family_visibility` (`family_id`, `visibility`)',
  'SELECT 1');
PREPARE add_game_visibility_idx_stmt FROM @sql;
EXECUTE add_game_visibility_idx_stmt;
DEALLOCATE PREPARE add_game_visibility_idx_stmt;

SET @has := (SELECT COUNT(*) FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_item' AND COLUMN_NAME = 'visibility');
SET @sql := IF(@has = 0,
  'ALTER TABLE `family_item` ADD COLUMN `visibility` VARCHAR(20) NOT NULL DEFAULT ''FAMILY'' COMMENT ''可见范围:PRIVATE仅录入人+家长/CIRCLE亲友圈/FAMILY家庭/PUBLIC公开'' AFTER `type`',
  'SELECT 1');
PREPARE add_item_visibility_stmt FROM @sql;
EXECUTE add_item_visibility_stmt;
DEALLOCATE PREPARE add_item_visibility_stmt;

SET @has := (SELECT COUNT(*) FROM information_schema.STATISTICS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_item' AND INDEX_NAME = 'idx_family_visibility');
SET @sql := IF(@has = 0,
  'ALTER TABLE `family_item` ADD KEY `idx_family_visibility` (`family_id`, `visibility`)',
  'SELECT 1');
PREPARE add_item_visibility_idx_stmt FROM @sql;
EXECUTE add_item_visibility_idx_stmt;
DEALLOCATE PREPARE add_item_visibility_idx_stmt;

SET @has := (SELECT COUNT(*) FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_iot_device' AND COLUMN_NAME = 'visibility');
SET @sql := IF(@has = 0,
  'ALTER TABLE `sys_iot_device` ADD COLUMN `visibility` VARCHAR(20) NOT NULL DEFAULT ''FAMILY'' COMMENT ''可见范围:PRIVATE仅家长/FAMILY家庭成员'' AFTER `enabled`',
  'SELECT 1');
PREPARE add_iot_visibility_stmt FROM @sql;
EXECUTE add_iot_visibility_stmt;
DEALLOCATE PREPARE add_iot_visibility_stmt;

SET @has := (SELECT COUNT(*) FROM information_schema.STATISTICS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_iot_device' AND INDEX_NAME = 'idx_family_visibility');
SET @sql := IF(@has = 0,
  'ALTER TABLE `sys_iot_device` ADD KEY `idx_family_visibility` (`family_id`, `visibility`)',
  'SELECT 1');
PREPARE add_iot_visibility_idx_stmt FROM @sql;
EXECUTE add_iot_visibility_idx_stmt;
DEALLOCATE PREPARE add_iot_visibility_idx_stmt;

-- 工具箱归回生活组(殿后):category 是纯展示字段,sort_order 17 已在 life 组内最大,不动
UPDATE `sys_home_module` SET `category` = 'life'
WHERE `family_id` IS NULL AND `code` = 'tools' AND `category` <> 'life';

-- ④ content_photo_album 加 visibility(四档):首次加列时按 type 回填,保证游客与老客户端行为不变
SET @album_visibility_added := (SELECT COUNT(*) FROM information_schema.COLUMNS
             WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'content_photo_album' AND COLUMN_NAME = 'visibility');
SET @sql := IF(@album_visibility_added = 0,
  'ALTER TABLE `content_photo_album` ADD COLUMN `visibility` VARCHAR(20) NOT NULL DEFAULT ''FAMILY'' COMMENT ''可见范围:PRIVATE仅创建人+家长/CIRCLE亲友圈/FAMILY家庭/PUBLIC公开'' AFTER `type`',
  'SELECT 1');
PREPARE add_album_visibility_stmt FROM @sql;
EXECUTE add_album_visibility_stmt;
DEALLOCATE PREPARE add_album_visibility_stmt;

SET @sql := IF(@album_visibility_added = 0,
  'UPDATE `content_photo_album` SET `visibility` = CASE WHEN `type` = ''private'' THEN ''PRIVATE'' ELSE ''PUBLIC'' END',
  'SELECT 1');
PREPARE backfill_album_visibility_stmt FROM @sql;
EXECUTE backfill_album_visibility_stmt;
DEALLOCATE PREPARE backfill_album_visibility_stmt;

-- ⑤ 存量「已分享」内容回填为 CIRCLE(幂等:回填后不再满足 visibility='FAMILY')
UPDATE `content_blog` b JOIN `content_audience` ca
  ON ca.`content_type` = 'blog' AND ca.`content_id` = b.`id`
SET b.`visibility` = 'CIRCLE' WHERE b.`visibility` = 'FAMILY';
UPDATE `content_photo` p JOIN `content_audience` ca
  ON ca.`content_type` = 'photo' AND ca.`content_id` = p.`id`
SET p.`visibility` = 'CIRCLE' WHERE p.`visibility` = 'FAMILY';
UPDATE `content_diary` d JOIN `content_audience` ca
  ON ca.`content_type` = 'diary' AND ca.`content_id` = d.`id`
SET d.`visibility` = 'CIRCLE' WHERE d.`visibility` = 'FAMILY';
UPDATE `content_video` v JOIN `content_audience` ca
  ON ca.`content_type` = 'video' AND ca.`content_id` = v.`id`
SET v.`visibility` = 'CIRCLE' WHERE v.`visibility` = 'FAMILY';
UPDATE `content_wish` w JOIN `content_audience` ca
  ON ca.`content_type` = 'wish' AND ca.`content_id` = w.`id`
SET w.`visibility` = 'CIRCLE' WHERE w.`visibility` = 'FAMILY';
UPDATE `content_book` b JOIN `content_audience` ca
  ON ca.`content_type` = 'book' AND ca.`content_id` = b.`id`
SET b.`visibility` = 'CIRCLE' WHERE b.`visibility` = 'FAMILY';
UPDATE `content_photo_album` a JOIN `content_audience` ca
  ON ca.`content_type` = 'album' AND ca.`content_id` = a.`id`
SET a.`visibility` = 'CIRCLE'
WHERE a.`visibility` NOT IN ('CIRCLE', 'PRIVATE');

-- 私密相册里的照片同步为私密(只动仍是家庭档的存量照片,幂等)
UPDATE `content_photo` p JOIN `content_photo_album` a ON p.`album_id` = a.`id`
SET p.`visibility` = 'PRIVATE'
WHERE a.`visibility` = 'PRIVATE' AND p.`visibility` = 'FAMILY';

-- ------------------------------------------------------------
-- V12.40 小游戏新增 DESKTOP 类型(桌面游戏安装包:站内只给下载与安装说明,浏览器里不运行)
-- 只改列注释,可重复执行
-- ------------------------------------------------------------
ALTER TABLE `game_info`
  MODIFY COLUMN `type` VARCHAR(20) NOT NULL DEFAULT 'SWF' COMMENT '类型:SWF/GBA/LINK(外部网页)/DESKTOP(桌面游戏安装包,仅下载)';

-- ------------------------------------------------------------
-- 2026-11-15(V12.47):一起玩房间优化 + 私聊 + 房间排行榜
--   ① sys_chat_dm_message 私聊消息(同家庭/同亲友圈成员之间)
--   ② family_game_room_round 房间对局成绩(只记本房间,跨再来一局累计)
--   幂等:CREATE TABLE IF NOT EXISTS,可重复执行
-- ------------------------------------------------------------

CREATE TABLE IF NOT EXISTS `sys_chat_dm_message` (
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

CREATE TABLE IF NOT EXISTS `family_game_room_round` (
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
-- 2026-11-16(V12.54):备份与迁移任务记录
--   幂等:CREATE TABLE IF NOT EXISTS,可重复执行
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `sys_backup_job` (
  `id`              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `kind`            VARCHAR(20)  NOT NULL COMMENT '类型:BASIC基础/CONTENT内容/FULL全量/MIGRATION迁移包',
  `scope`           VARCHAR(20)  NOT NULL DEFAULT 'INSTANCE' COMMENT '范围:INSTANCE全实例/FAMILY单家庭',
  `trigger_type`    VARCHAR(20)  NOT NULL DEFAULT 'MANUAL' COMMENT '触发:MANUAL手动/SCHEDULED定时',
  `status`          VARCHAR(20)  NOT NULL DEFAULT 'RUNNING' COMMENT '状态:RUNNING执行中/SUCCESS成功/FAILED失败/PURGED已清理',
  `family_id`       BIGINT       DEFAULT NULL COMMENT '家庭导出时的家庭ID(全实例为NULL)',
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
  KEY `idx_created` (`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='备份与迁移任务记录';

-- ------------------------------------------------------------
-- 2026-11-17(V12.77):家庭成员在线状态偏好
--   sys_user.presence_status 只存本人手动状态(ONLINE/BUSY/AWAY);
--   OFFLINE 不落库,由 WS 连接态判定(成员列表/聊天左列头像右下角状态点)。
--   幂等:information_schema 条件加列 / INSERT IGNORE 字典种子。
-- ------------------------------------------------------------
SET @add_user_presence := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `sys_user` ADD COLUMN `presence_status` VARCHAR(20) NOT NULL DEFAULT ''ONLINE'' COMMENT ''在线状态偏好: ONLINE在线/BUSY忙碌/AWAY离开（离线由 WS 连接态判定）'' AFTER `status`',
    'SELECT ''skip: sys_user.presence_status already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_user' AND COLUMN_NAME = 'presence_status'
);
PREPARE add_user_presence_stmt FROM @add_user_presence;
EXECUTE add_user_presence_stmt;
DEALLOCATE PREPARE add_user_presence_stmt;

INSERT IGNORE INTO `sys_dict_item` (`dict_group`, `dict_value`, `meaning`) VALUES
('user_presence', 'ONLINE',  '在线'),
('user_presence', 'BUSY',    '忙碌'),
('user_presence', 'AWAY',    '离开'),
('user_presence', 'OFFLINE', '离线');


-- ------------------------------------------------------------
-- 2026-11-18(V12.79):纸牌/棋类小游戏分类
--   game_category 新增 CARD(纸牌)与 BOARD(棋类):
--   接龙/蜘蛛/自由/斗地主/掼蛋/保皇/够级归纸牌,象棋/黑白棋归棋类,
--   替代原先混在 休闲/策略 里的口径。纯字典种子,无表结构变更。
--   幂等:INSERT IGNORE。
-- ------------------------------------------------------------
INSERT IGNORE INTO `sys_dict_item` (`dict_group`, `dict_value`, `meaning`) VALUES
('game_category', 'BOARD', '棋类'),
('game_category', 'CARD',  '纸牌');


-- ------------------------------------------------------------
-- 2026-11-18(V12.88):健康数据接入(设计见 docs/设计想法/功能/健康数据接入-计划.md)
--   五表:family_health_sleep / family_health_sleep_stage / family_health_sample /
--         family_health_view_log / sys_health_token。
--   派生表重算即物理替换,不设 deleted 逻辑删列。
--   权限:health:view(OWNER 豁免 + MEMBER 显式授权);字典:health_metric 24+1 项。
--   幂等:CREATE TABLE IF NOT EXISTS / INSERT IGNORE。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `family_health_sleep` (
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

CREATE TABLE IF NOT EXISTS `family_health_sleep_stage` (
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

CREATE TABLE IF NOT EXISTS `family_health_sample` (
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
  KEY `idx_user_metric_time` (`user_id`, `metric`, `start_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家庭成员健康样本(日聚合/小时聚合)';

CREATE TABLE IF NOT EXISTS `family_health_view_log` (
  `id`             BIGINT      NOT NULL AUTO_INCREMENT,
  `family_id`      BIGINT      NOT NULL,
  `viewer_id`      BIGINT      NOT NULL COMMENT '查看者',
  `target_user_id` BIGINT      NOT NULL COMMENT '被查看的成员',
  `scope`          VARCHAR(20) NOT NULL COMMENT 'SLEEP/OVERVIEW/METRIC/SUMMARY',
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

CREATE TABLE IF NOT EXISTS `sys_health_token` (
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

INSERT IGNORE INTO `sys_auth` (`auth_code`, `auth_name`, `module`, `description`) VALUES
('health:view', '查看健康数据', 'HEALTH', '查看家庭成员健康数据(本人恒可读自己)');

INSERT IGNORE INTO `sys_role_auth` (`role_id`, `auth_id`)
SELECT r.id, a.id FROM `sys_role` r, `sys_auth` a
WHERE r.role_code = 'OWNER' AND a.auth_code = 'health:view';

INSERT IGNORE INTO `sys_role_auth` (`role_id`, `auth_id`)
SELECT r.id, a.id FROM `sys_role` r, `sys_auth` a
WHERE r.role_code = 'MEMBER' AND a.auth_code = 'health:view';

INSERT IGNORE INTO `sys_dict_item` (`dict_group`, `dict_value`, `meaning`) VALUES
('health_metric', 'SLEEP',           '睡眠'),
('health_metric', 'STEPS',           '步数'),
('health_metric', 'DISTANCE',        '步行跑步距离'),
('health_metric', 'ACTIVE_ENERGY',   '活动消耗'),
('health_metric', 'TOTAL_ENERGY',    '总消耗'),
('health_metric', 'FLIGHTS',         '爬楼层数'),
('health_metric', 'EXERCISE_MIN',    '锻炼分钟'),
('health_metric', 'STAND_HOUR',      '站立小时'),
('health_metric', 'MINDFUL_MIN',     '正念分钟'),
('health_metric', 'HEART_RATE',      '心率'),
('health_metric', 'RESTING_HR',      '静息心率'),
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
('health_metric', 'MENSTRUAL_FLOW',  '月经流量');

-- ------------------------------------------------------------
-- V12.89 健康数据接入 P1/P2(2026-11-18)
--   ① 首页/导航:生活组新增「健康」(sort 15 = 保险箱之后、聊天室之前);改完需重启后端(内存缓存,踩坑 §2.1)
--   ② 开源组件台账:Android 壳的 Health Connect 客户端(只进 APK,不进后端 jar)
--   幂等:SELECT ... WHERE NOT EXISTS 按 (code, family_id) 判重;台账按 package_ref 判重。
-- ------------------------------------------------------------
INSERT INTO `sys_home_module` (`code`, `title`, `icon`, `path`, `category`, `position`, `sort_order`, `enabled`)
SELECT 'health', '健康', 'icon-health', '/health', 'life', 'left', 15, 1
WHERE NOT EXISTS (SELECT 1 FROM `sys_home_module` WHERE `code` = 'health' AND `family_id` IS NULL);

-- 已有开发库可能把健康卡排到别处:统一回 15,保证与 schema.sql 一致
UPDATE `sys_home_module` SET `sort_order` = 15 WHERE `code` = 'health' AND `family_id` IS NULL AND `sort_order` <> 15;

INSERT INTO `sys_oss_component` (`name`, `component_type`, `package_ref`, `current_version`, `license`, `repo_url`, `purpose`, `integration_status`)
SELECT 'Health Connect Client', 'MAVEN', 'androidx.health.connect:connect-client', '1.1.0', 'Apache-2.0', 'https://developer.android.com/jetpack/androidx/releases/health-connect', 'Android 手环健康数据读取', 'FULL'
WHERE NOT EXISTS (SELECT 1 FROM `sys_oss_component` WHERE `package_ref` = 'androidx.health.connect:connect-client');

-- ------------------------------------------------------------
-- V12.91 健康数据接入 P3(2026-11-18)
--   family_health_sample 新增 (period, start_time) 复合索引:每天 04:20 的保留清理按
--   「period = POINT 且 start_time < 水位」删行,原有索引都以 family_id/user_id 起头,吃不上。
--   information_schema 守卫幂等,重跑无害。
-- ------------------------------------------------------------
SET @has := (SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'family_health_sample' AND index_name = 'idx_period_start');
SET @sql := IF(@has = 0, 'ALTER TABLE `family_health_sample` ADD INDEX `idx_period_start` (`period`, `start_time`)', 'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- ------------------------------------------------------------
-- 2026-11-19(V13.26):健康报表自定义与临时分享
--   ① 新表 family_health_share:报表快照(冻结 JSON)+ 32 位随机令牌,默认 7 天到期;
--      到期与手动删除都物理删行,快照里的数据随之消失(分享出去的只是当时那一份报告)。
--   ② family_health_view_log.viewer_id 改为可空:分享链接允许匿名访问,匿名访问记 NULL 仍留 IP;
--      scope 追加 SHARE。
--   ③ 退休 health:view:健康数据改为本人独占,跨成员只能看本人生成的分享快照。
--   幂等:CREATE TABLE IF NOT EXISTS / MODIFY 重跑等价 / DELETE 幂等。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `family_health_share` (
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

ALTER TABLE `family_health_view_log`
  MODIFY COLUMN `viewer_id` BIGINT DEFAULT NULL COMMENT '查看者;分享链接匿名访问为 NULL',
  MODIFY COLUMN `scope` VARCHAR(20) NOT NULL COMMENT 'SLEEP/OVERVIEW/METRIC/SUMMARY/EXPORT/SHARE';

DELETE FROM `sys_role_auth`
WHERE `auth_id` IN (SELECT `id` FROM `sys_auth` WHERE `auth_code` = 'health:view');
DELETE FROM `sys_auth` WHERE `auth_code` = 'health:view';

-- ------------------------------------------------------------
-- 2026-11-19(V13.28):健康数据补齐——步态/音量/BMI 指标与训练记录
--   ① 新表 family_health_workout:一次训练一行(类型/起止/距离/消耗/平均心率),
--      按 (user_id, source_app, start_time) 幂等覆盖;上报端新增 workouts 数组。
--   ② 字典补 8 个指标码 + 13 个训练类型码;HealthMetric 目录同步(合理范围校验在那边)。
--   ③ 体重/体脂/BMI 这类长期趋势点不再被 180 天 POINT 清理(LONG_TERM_POINT)。
--   幂等:CREATE TABLE IF NOT EXISTS / INSERT IGNORE,重跑无害。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `family_health_workout` (
  `id`           BIGINT       NOT NULL AUTO_INCREMENT,
  `family_id`    BIGINT       NOT NULL,
  `user_id`      BIGINT       NOT NULL,
  `workout_type` VARCHAR(30)  NOT NULL COMMENT 'WALKING/RUNNING/CYCLING/HIKING/BADMINTON/STRENGTH/CARDIO/MIND_BODY/OTHER',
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

INSERT IGNORE INTO `sys_dict_item` (`dict_group`, `dict_value`, `meaning`) VALUES
('health_metric', 'BMI',                    '身体质量指数'),
('health_metric', 'WALKING_SPEED',          '步行速度'),
('health_metric', 'WALKING_STEP_LENGTH',    '步长'),
('health_metric', 'WALKING_DOUBLE_SUPPORT', '双支撑时间占比'),
('health_metric', 'WALKING_ASYMMETRY',      '步行不对称度'),
('health_metric', 'WALKING_STEADINESS',     '步行稳定性'),
('health_metric', 'HEADPHONE_AUDIO',        '耳机音量'),
('health_metric', 'AMBIENT_AUDIO',          '环境音量'),
('health_workout_type', 'WALKING',    '步行'),
('health_workout_type', 'RUNNING',    '跑步'),
('health_workout_type', 'CYCLING',    '骑行'),
('health_workout_type', 'HIKING',     '徒步'),
('health_workout_type', 'SWIMMING',   '游泳'),
('health_workout_type', 'BADMINTON',  '羽毛球'),
('health_workout_type', 'BASKETBALL', '篮球'),
('health_workout_type', 'FOOTBALL',   '足球'),
('health_workout_type', 'STRENGTH',   '力量训练'),
('health_workout_type', 'YOGA',       '瑜伽'),
('health_workout_type', 'CARDIO',     '混合有氧'),
('health_workout_type', 'MIND_BODY',  '身心训练'),
('health_workout_type', 'OTHER',      '其他运动');

-- ------------------------------------------------------------
-- 2026-11-20(V13.86):日程提醒支持邮箱通道
--   ① family_reminder.notify_channels:提醒方式(逗号分隔 EMAIL/APP),NULL 或空=仅应用内(保持原行为)。
--   ② family_reminder.last_notified_date:到点通知原子抢占日期,邮件与应用内共用去重
--      (原来只靠 family_notification 行判断,邮件单独开启时没有通知行会每 5 分钟重发)。
--   幂等:information_schema 条件判断,重跑无害;不做 backfill(避免部署当天吞掉当天后续提醒)。
-- ------------------------------------------------------------
SET @add_reminder_channels := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `family_reminder` ADD COLUMN `notify_channels` VARCHAR(50) DEFAULT NULL COMMENT ''提醒方式(逗号分隔):EMAIL邮件/APP应用内;NULL或空=仅应用内'' AFTER `done`',
    'SELECT ''skip: notify_channels already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_reminder' AND COLUMN_NAME = 'notify_channels'
);
PREPARE add_reminder_channels_stmt FROM @add_reminder_channels;
EXECUTE add_reminder_channels_stmt;
DEALLOCATE PREPARE add_reminder_channels_stmt;

SET @add_reminder_notified := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `family_reminder` ADD COLUMN `last_notified_date` DATE DEFAULT NULL COMMENT ''最近一次到点通知日期(邮件/应用内共用,防 5 分钟重复推送)'' AFTER `notify_channels`',
    'SELECT ''skip: last_notified_date already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_reminder' AND COLUMN_NAME = 'last_notified_date'
);
PREPARE add_reminder_notified_stmt FROM @add_reminder_notified;
EXECUTE add_reminder_notified_stmt;
DEALLOCATE PREPARE add_reminder_notified_stmt;

-- 家庭助手:同一人每个家庭拥有独立对话。
SET @assistant_ddl = (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE sys_family_info ADD COLUMN assistant_enabled TINYINT NOT NULL DEFAULT 1 COMMENT ''本家庭助手总开关''',
  'SELECT 1') FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME = 'sys_family_info' AND COLUMN_NAME = 'assistant_enabled');
PREPARE assistant_setting FROM @assistant_ddl;
EXECUTE assistant_setting;
DEALLOCATE PREPARE assistant_setting;

CREATE TABLE IF NOT EXISTS `sys_ai_conversation` (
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

CREATE TABLE IF NOT EXISTS `sys_ai_message` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `conversation_id` BIGINT NOT NULL,
  `role` VARCHAR(16) NOT NULL,
  `content` MEDIUMTEXT NOT NULL,
  `payload` MEDIUMTEXT COMMENT '供本人展开的工具摘要与提示',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_conv` (`conversation_id`,`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='私人助手消息';

CREATE TABLE IF NOT EXISTS `sys_ai_action` (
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

-- 照片 AI 标题描述:照片新增 title(与 description 分开);家庭级总开关默认关闭。
SET @photo_title_ddl = (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE content_photo ADD COLUMN title VARCHAR(100) DEFAULT NULL COMMENT ''照片标题(AI 或手动补充)'' AFTER url',
  'SELECT 1') FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME = 'content_photo' AND COLUMN_NAME = 'title');
PREPARE photo_title_stmt FROM @photo_title_ddl;
EXECUTE photo_title_stmt;
DEALLOCATE PREPARE photo_title_stmt;

SET @photo_caption_ddl = (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE sys_family_info ADD COLUMN photo_ai_caption_enabled TINYINT NOT NULL DEFAULT 0 COMMENT ''照片 AI 标题描述总开关(0=关闭;开启后新上传照片自动生成)''',
  'SELECT 1') FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME = 'sys_family_info' AND COLUMN_NAME = 'photo_ai_caption_enabled');
PREPARE photo_caption_stmt FROM @photo_caption_ddl;
EXECUTE photo_caption_stmt;
DEALLOCATE PREPARE photo_caption_stmt;

-- 2026-11-24: 备份策略化(V14.51):策略表 + 任务归属策略 + 默认每日全量策略
CREATE TABLE IF NOT EXISTS `sys_backup_policy` (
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

SET @backup_policy_id_ddl = (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE `sys_backup_job` ADD COLUMN `policy_id` BIGINT DEFAULT NULL COMMENT ''来源备份策略ID(手动固定类型为NULL)'' AFTER `family_id`',
  'SELECT 1') FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME = 'sys_backup_job' AND COLUMN_NAME = 'policy_id');
PREPARE backup_policy_id_stmt FROM @backup_policy_id_ddl;
EXECUTE backup_policy_id_stmt;
DEALLOCATE PREPARE backup_policy_id_stmt;

SET @backup_job_modules_ddl = (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE `sys_backup_job` ADD COLUMN `modules` VARCHAR(255) DEFAULT NULL COMMENT ''策略备份勾选的模块码(逗号分隔)'' AFTER `policy_id`',
  'SELECT 1') FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME = 'sys_backup_job' AND COLUMN_NAME = 'modules');
PREPARE backup_job_modules_stmt FROM @backup_job_modules_ddl;
EXECUTE backup_job_modules_stmt;
DEALLOCATE PREPARE backup_job_modules_stmt;

SET @backup_policy_idx_ddl = (SELECT IF(COUNT(*) = 0,
  'ALTER TABLE `sys_backup_job` ADD KEY `idx_policy` (`policy_id`, `started_at`)',
  'SELECT 1') FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME = 'sys_backup_job' AND INDEX_NAME = 'idx_policy');
PREPARE backup_policy_idx_stmt FROM @backup_policy_idx_ddl;
EXECUTE backup_policy_idx_stmt;
DEALLOCATE PREPARE backup_policy_idx_stmt;

-- 只在策略表为空时插入默认策略,避免覆盖运维已建好的策略
INSERT INTO `sys_backup_policy` (`name`, `modules`, `schedule_type`, `schedule_time`, `schedule_day`, `retention_days`, `enabled`)
SELECT '每日全量备份',
       'MEMBER,LIFE,SCHEDULE,BOOK,CONTENT,CHAT,HEALTH,GAME,REPORT,CONFIG,FILES',
       'DAILY', '03:30', NULL, 7, 1
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `sys_backup_policy`);

-- V15.8 家庭地点时区映射依赖
INSERT INTO `sys_oss_component` (`name`, `component_type`, `package_ref`, `current_version`, `license`, `repo_url`, `purpose`, `integration_status`)
SELECT 'LatLongToTimezoneMaven', 'MAVEN', 'com.moodysalem:LatLongToTimezoneMaven', '1.2', 'MIT', 'https://github.com/moodysalem/LatLongToTimezoneMaven', '离线查询家庭地点时区', 'FULL'
WHERE NOT EXISTS (SELECT 1 FROM `sys_oss_component` WHERE `package_ref` = 'com.moodysalem:LatLongToTimezoneMaven');

-- V15.14 小面包房家庭榜已随 V15.39 下线(表在建库时不再创建,老库由文件末尾的 DROP 清理)

-- 2026-11-26: 成就系统(V15.17):解锁记录 + 游戏完成记录 + 字典 + 导航入口
CREATE TABLE IF NOT EXISTS `family_achievement` (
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

CREATE TABLE IF NOT EXISTS `family_game_record` (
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

-- dict 表有 uk_group_value,IGNORE 即幂等
INSERT IGNORE INTO `sys_dict_item` (`dict_group`, `dict_value`, `meaning`) VALUES
('ACHIEVEMENT_CATEGORY', 'CHECKIN', '签到'),
('ACHIEVEMENT_CATEGORY', 'POINTS',  '积分'),
('ACHIEVEMENT_CATEGORY', 'CONTENT', '内容发布'),
('ACHIEVEMENT_CATEGORY', 'GAME',    '游戏'),
('ACHIEVEMENT_CATEGORY', 'TASK',    '任务');

-- sys_home_module 的 uk_code_family 对 NULL 不去重,用 NOT EXISTS 防重
INSERT INTO `sys_home_module` (`code`, `title`, `icon`, `path`, `category`, `position`, `sort_order`, `enabled`)
SELECT 'achievement', '成就', 'icon-achievement', '/achievements', 'life', 'left', 13, 1
FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM `sys_home_module` WHERE `code` = 'achievement' AND `family_id` IS NULL);

-- ------------------------------------------------------------
-- V15.33 房子协作共享(物品定位):把一所房子授权给另一个家庭共同维护。
-- 幂等:表不存在才建;已有行不动。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `family_house_share` (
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
-- V15.39 小院慢生活(game_homestead_*):服务端权威放置游戏存档,4 张表。
-- 幂等:表不存在才建;已有行/进度一律不动(游戏进度不可被迁移覆盖)。
-- 榜单指数不落列,由 HomesteadIndex 读取时现算,故无需回填。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `game_homestead_player` (
  `id`                 BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`            BIGINT      NOT NULL COMMENT '用户ID',
  `family_id`          BIGINT      DEFAULT NULL COMMENT '最近一次进入时的家庭ID(仅冗余,榜单按 sys_user_role 现算)',
  `coins`              BIGINT      NOT NULL DEFAULT 0 COMMENT '铜板',
  `action_code`        VARCHAR(32) DEFAULT NULL COMMENT '当前挂机动作(NULL=空闲)',
  `action_seq`         BIGINT      NOT NULL DEFAULT 0 COMMENT '当前动作累计完成次数(稀有掉落计数,换动作归零)',
  `action_progress_ms` BIGINT      NOT NULL DEFAULT 0 COMMENT '当前动作已积累毫秒',
  `last_settle_at`     DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '上次结算时刻(离线补算锚点)',
  `total_actions`      BIGINT      NOT NULL DEFAULT 0 COMMENT '历史完成动作总数(成就指标)',
  `content_version`    CHAR(64)    DEFAULT NULL COMMENT '落库时的内容版本',
  `created_at`         DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '建档时间',
  `updated_at`         DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活玩家档';

CREATE TABLE IF NOT EXISTS `game_homestead_skill` (
  `id`         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`    BIGINT      NOT NULL COMMENT '用户ID',
  `skill_code` VARCHAR(16) NOT NULL COMMENT '技能编码(WOOD/FORAGE/FISHING/STONE/COOKING/BREWING/CRAFT)',
  `level`      INT         NOT NULL DEFAULT 1 COMMENT '当前等级',
  `xp`         BIGINT      NOT NULL DEFAULT 0 COMMENT '当前等级内经验(满级后不再增长)',
  `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '建档时间',
  `updated_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_skill` (`user_id`, `skill_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活技能档';

CREATE TABLE IF NOT EXISTS `game_homestead_item` (
  `id`         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`    BIGINT      NOT NULL COMMENT '用户ID',
  `item_code`  VARCHAR(24) NOT NULL COMMENT '物品编码(见 content/homestead/items.json)',
  `qty`        BIGINT      NOT NULL DEFAULT 0 COMMENT '持有数量(0 行保留,卖出不清行)',
  `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '建档时间',
  `updated_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_item` (`user_id`, `item_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活背包';

CREATE TABLE IF NOT EXISTS `game_homestead_tool` (
  `id`         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`    BIGINT      NOT NULL COMMENT '用户ID',
  `tool_code`  VARCHAR(16) NOT NULL COMMENT '工具编码(AXE/BASKET/ROD/SIEVE/POT/JAR/PLANE)',
  `tier`       INT         NOT NULL DEFAULT 0 COMMENT '等阶(0=徒手,5=最高)',
  `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '建档时间',
  `updated_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_tool` (`user_id`, `tool_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活工具档';

-- ------------------------------------------------------------
-- V15.39 小面包房下线:榜单表与积分规则孤儿行一并清理。
-- 进度本来只在客户端,这张表只存「一个数字」,已无任何消费者;
-- family_game_record 里的历史 bakery 行保留(成就的完成/胜场统计沿用)。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `game_bakery_idle_score`;

DELETE FROM `family_points_rule` WHERE `feature_code` = 'game_bakery';

-- ------------------------------------------------------------
-- 小院慢生活赶集日:玩家档加「当天收购额度」两列(与 schema.sql 同结构)。
-- MySQL 8 不支持 ADD COLUMN IF NOT EXISTS,用 information_schema 条件判断保证幂等。
-- ------------------------------------------------------------
SET @add_homestead_market := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `game_homestead_player` ADD COLUMN `market_date` DATE DEFAULT NULL COMMENT ''上次赶集卖货日期(与今天不同即当天额度已重置)'' AFTER `total_actions`, ADD COLUMN `market_used` INT NOT NULL DEFAULT 0 COMMENT ''当天已用掉的集市收购额度(件)'' AFTER `market_date`',
    'SELECT ''skip: homestead market columns already exist'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_homestead_player' AND COLUMN_NAME = 'market_date'
);
PREPARE add_homestead_market_stmt FROM @add_homestead_market;
EXECUTE add_homestead_market_stmt;
DEALLOCATE PREPARE add_homestead_market_stmt;

-- ------------------------------------------------------------
-- 小院慢生活穿戴:五部位一人一行(0 阶=未穿),与 schema.sql 同结构。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `game_homestead_equipment` (
  `id`         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`    BIGINT      NOT NULL COMMENT '用户ID',
  `slot_code`  VARCHAR(16) NOT NULL COMMENT '部位编码(HAT/APRON/SLEEVE/BOOTS/CHARM)',
  `tier`       INT         NOT NULL DEFAULT 0 COMMENT '阶数(0=未穿,5=最高)',
  `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '建档时间',
  `updated_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_slot` (`user_id`, `slot_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活穿戴档';

-- ------------------------------------------------------------
-- V15.42 旧「花园」小游戏下线(仅保留家圃时光):共养植物两张表、停用的
-- 首页模块种子与积分规则孤儿行一并清理。历史积分流水保留。
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `family_plant_log`;
DROP TABLE IF EXISTS `family_plant`;

DELETE FROM `sys_home_module` WHERE `code` = 'plant';
DELETE FROM `family_points_rule` WHERE `feature_code` IN ('plant_water','plant_sun','plant_harvest');

-- ------------------------------------------------------------
-- V15.45 小院慢生活大扩版(11 技能 / 100 级 / 66 工具 / 15 装备 / 14 场地 / 料理 buff):
--   旧存档按产品决定整体重置一次,用 game_homestead_meta 的 reset_v16 守卫,
--   保证本段迁移重跑不会再次清档(第二遍跑时 @hs_reset 为 0,所有 DELETE 影响 0 行)。
--   旧 game_homestead_equipment(按部位记阶数)由 gear + wear 两表替代,直接丢弃。
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `game_homestead_meta` (
  `k`          VARCHAR(48) NOT NULL COMMENT '键(当前只放存档重置守卫 reset_v16)',
  `v`          VARCHAR(64) NOT NULL COMMENT '值',
  `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '写入时间',
  PRIMARY KEY (`k`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活全局键值(迁移守卫)';

CREATE TABLE IF NOT EXISTS `game_homestead_gear` (
  `id`         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`    BIGINT      NOT NULL COMMENT '用户ID',
  `gear_code`  VARCHAR(24) NOT NULL COMMENT '装备编码(见 content/homestead/equipment.json)',
  `enhance`    INT         NOT NULL DEFAULT 0 COMMENT '强化等级(0–5,每级效果 +50%)',
  `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '建档时间',
  `updated_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_gear` (`user_id`, `gear_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活装备(已制造)';

CREATE TABLE IF NOT EXISTS `game_homestead_wear` (
  `id`         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`    BIGINT      NOT NULL COMMENT '用户ID',
  `slot_code`  VARCHAR(16) NOT NULL COMMENT '部位编码(HEAD/BODY/HANDS/FEET/CHARM)',
  `gear_code`  VARCHAR(24) DEFAULT NULL COMMENT '穿着的装备编码(NULL=空着)',
  `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '建档时间',
  `updated_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_slot` (`user_id`, `slot_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活穿戴(一人一部位)';

CREATE TABLE IF NOT EXISTS `game_homestead_building` (
  `id`            BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`       BIGINT      NOT NULL COMMENT '用户ID',
  `building_code` VARCHAR(24) NOT NULL COMMENT '场地编码(见 content/homestead/buildings.json)',
  `level`         INT         NOT NULL DEFAULT 0 COMMENT '等级(0=未建,10=满级)',
  `created_at`    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '建档时间',
  `updated_at`    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_building` (`user_id`, `building_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活场地';

CREATE TABLE IF NOT EXISTS `game_homestead_buff` (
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

-- 工具编码从 7 件固定道具改成 T_<动作编码>(最长 22 字符),列宽同步放宽。
ALTER TABLE `game_homestead_tool` MODIFY COLUMN `tool_code` VARCHAR(24) NOT NULL COMMENT '工具编码(T_<动作编码>,每个动作一件)';

-- 一次性清档(只有 meta 里没有 reset_v16 时才生效)
SET @hs_reset := (SELECT COUNT(*) = 0 FROM `game_homestead_meta` WHERE `k` = 'reset_v16');

DELETE FROM `game_homestead_player` WHERE @hs_reset = 1;
DELETE FROM `game_homestead_skill`  WHERE @hs_reset = 1;
DELETE FROM `game_homestead_item`   WHERE @hs_reset = 1;
DELETE FROM `game_homestead_tool`   WHERE @hs_reset = 1;
DELETE FROM `game_homestead_gear`   WHERE @hs_reset = 1;
DELETE FROM `game_homestead_wear`   WHERE @hs_reset = 1;
DELETE FROM `game_homestead_building` WHERE @hs_reset = 1;
DELETE FROM `game_homestead_buff`   WHERE @hs_reset = 1;

DROP TABLE IF EXISTS `game_homestead_equipment`;

INSERT IGNORE INTO `game_homestead_meta` (`k`, `v`)
VALUES ('reset_v16', DATE_FORMAT(NOW(), '%Y-%m-%d %H:%i:%s'));

-- ------------------------------------------------------------
-- V15.47 小院慢生活装备大扩版(12 槽 / 44 蓝本 / 品质词缀 / 套装 / 探险 / 积分商店 / 换装预设):
--   装备从「按蓝本一行」改成「实例制」(同一蓝本可多件),穿戴记实例 id;
--   新增 loadout(换装预设)与 expedition(探险)两张表;player 加探险积分与每日次数三列。
--   reset_v17 只清 gear / wear / expedition / loadout:技能、库存、工具、场地、铜板全部保留,
--   旧装备结构不可迁移(蓝本与强化记录对不上实例 id),由产品决定重来一次。
-- ------------------------------------------------------------

-- 1) player:探险积分与每日次数(按首列存在性判断,三列一起加)
SET @hs_sql := IF(
  (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_homestead_player' AND COLUMN_NAME = 'explore_points') = 0,
  'ALTER TABLE `game_homestead_player`
     ADD COLUMN `explore_points` BIGINT NOT NULL DEFAULT 0 COMMENT ''探险积分(商店换宝箱/物品)'' AFTER `market_used`,
     ADD COLUMN `expedition_date` DATE DEFAULT NULL COMMENT ''上次派遣探险的日期(按自然日重置次数)'' AFTER `explore_points`,
     ADD COLUMN `expedition_used` INT NOT NULL DEFAULT 0 COMMENT ''当天已派遣探险次数'' AFTER `expedition_date`',
  'DO 0');
PREPARE hs_stmt FROM @hs_sql;
EXECUTE hs_stmt;
DEALLOCATE PREPARE hs_stmt;

-- 2) gear:品质 / 词缀 / 锁定三列
SET @hs_sql := IF(
  (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_homestead_gear' AND COLUMN_NAME = 'quality') = 0,
  'ALTER TABLE `game_homestead_gear`
     ADD COLUMN `quality` VARCHAR(16) NOT NULL DEFAULT ''COMMON'' COMMENT ''品质(COMMON/FINE/RARE/EPIC/LEGENDARY,打造固定 COMMON)'' AFTER `gear_code`,
     ADD COLUMN `affixes` VARCHAR(255) NOT NULL DEFAULT '''' COMMENT ''词缀(SPEED:ALL:120,XP:FARM:80;打造装为空串)'' AFTER `quality`,
     ADD COLUMN `locked` TINYINT NOT NULL DEFAULT 0 COMMENT ''锁定(1=防误分解/重铸)'' AFTER `enhance`',
  'DO 0');
PREPARE hs_stmt FROM @hs_sql;
EXECUTE hs_stmt;
DEALLOCATE PREPARE hs_stmt;

-- 2b) 兑换 / 重铸的掷点序号:两者都必须「每做一次结果必变」,所以落一个累计计数器当掷点种子
SET @hs_sql := IF(
  (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_homestead_player' AND COLUMN_NAME = 'shop_seq') = 0,
  'ALTER TABLE `game_homestead_player`
     ADD COLUMN `shop_seq` BIGINT NOT NULL DEFAULT 0 COMMENT ''积分商店兑换累计次数(确定性掷点序号)'' AFTER `expedition_used`',
  'DO 0');
PREPARE hs_stmt FROM @hs_sql;
EXECUTE hs_stmt;
DEALLOCATE PREPARE hs_stmt;

SET @hs_sql := IF(
  (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_homestead_gear' AND COLUMN_NAME = 'reroll_seq') = 0,
  'ALTER TABLE `game_homestead_gear`
     ADD COLUMN `reroll_seq` INT NOT NULL DEFAULT 0 COMMENT ''词缀重铸累计次数(确定性掷点序号,换词缀必变)'' AFTER `locked`',
  'DO 0');
PREPARE hs_stmt FROM @hs_sql;
EXECUTE hs_stmt;
DEALLOCATE PREPARE hs_stmt;

-- 3) gear 索引:去掉「一人一蓝本一件」的唯一键,换成按用户查蓝本的普通索引
SET @hs_sql := IF(
  (SELECT COUNT(*) FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_homestead_gear' AND INDEX_NAME = 'uk_user_gear') > 0,
  'ALTER TABLE `game_homestead_gear` DROP INDEX `uk_user_gear`',
  'DO 0');
PREPARE hs_stmt FROM @hs_sql;
EXECUTE hs_stmt;
DEALLOCATE PREPARE hs_stmt;

SET @hs_sql := IF(
  (SELECT COUNT(*) FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_homestead_gear' AND INDEX_NAME = 'idx_user_code') = 0,
  'ALTER TABLE `game_homestead_gear` ADD KEY `idx_user_code` (`user_id`, `gear_code`)',
  'DO 0');
PREPARE hs_stmt FROM @hs_sql;
EXECUTE hs_stmt;
DEALLOCATE PREPARE hs_stmt;

-- 4) wear:gear_code → gear_id(穿戴记实例 id)
SET @hs_sql := IF(
  (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_homestead_wear' AND COLUMN_NAME = 'gear_id') = 0,
  'ALTER TABLE `game_homestead_wear`
     ADD COLUMN `gear_id` BIGINT DEFAULT NULL COMMENT ''穿着的装备实例 id(NULL=空着,同一实例只能穿一格)'' AFTER `slot_code`',
  'DO 0');
PREPARE hs_stmt FROM @hs_sql;
EXECUTE hs_stmt;
DEALLOCATE PREPARE hs_stmt;

SET @hs_sql := IF(
  (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_homestead_wear' AND COLUMN_NAME = 'gear_code') > 0,
  'ALTER TABLE `game_homestead_wear` DROP COLUMN `gear_code`',
  'DO 0');
PREPARE hs_stmt FROM @hs_sql;
EXECUTE hs_stmt;
DEALLOCATE PREPARE hs_stmt;

SET @hs_sql := IF(
  (SELECT COUNT(*) FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_homestead_wear' AND INDEX_NAME = 'idx_user_gear') = 0,
  'ALTER TABLE `game_homestead_wear` ADD KEY `idx_user_gear` (`user_id`, `gear_id`)',
  'DO 0');
PREPARE hs_stmt FROM @hs_sql;
EXECUTE hs_stmt;
DEALLOCATE PREPARE hs_stmt;

-- 5) 换装预设与探险
CREATE TABLE IF NOT EXISTS `game_homestead_loadout` (
  `id`         BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`    BIGINT        NOT NULL COMMENT '用户ID',
  `slot_index` INT           NOT NULL COMMENT '预设序号(1–50,1/2 建号即有,3 起铜板解锁)',
  `name`       VARCHAR(24)   NOT NULL DEFAULT '' COMMENT '预设名(空则前端按序号展示)',
  `payload`    VARCHAR(1024) NOT NULL DEFAULT '' COMMENT '穿戴快照(HEAD:蓝本编码,RING_A:15;数字=旧实例 id;空串=空预设)',
  `bind_skill` VARCHAR(24)   NULL COMMENT '绑定的技能编码(NULL=不自动换装,一门技能只归一套)',
  `created_at` DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '建档时间',
  `updated_at` DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_index` (`user_id`, `slot_index`),
  UNIQUE KEY `uk_user_bind` (`user_id`, `bind_skill`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活换装预设(最多 50 套,可绑技能自动换装)';

CREATE TABLE IF NOT EXISTS `game_homestead_expedition` (
  `id`          BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键(也是掉落掷点序号的一部分)',
  `user_id`     BIGINT        NOT NULL COMMENT '用户ID',
  `region_code` VARCHAR(24)   NOT NULL COMMENT '探险区域编码(见 content/homestead/expeditions.json)',
  `status`      VARCHAR(16)   NOT NULL DEFAULT 'ACTIVE' COMMENT '状态(ACTIVE 在途 / DONE 已结算)',
  `started_at`  DATETIME(3)   NOT NULL COMMENT '出发时刻',
  `ends_at`     DATETIME(3)   NOT NULL COMMENT '返回时刻(到点由结算惰性收尾)',
  `report`      VARCHAR(2048) DEFAULT NULL COMMENT '探险手记(结算后写入的紧凑 JSON,含事件判定与掉落)',
  `created_at`  DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '建档时间',
  PRIMARY KEY (`id`),
  KEY `idx_user_status` (`user_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活探险(每天 3 趟,与挂机并行)';

-- 6) 一次性清装备(只有 meta 里没有 reset_v17 时才生效;技能/库存/工具/场地/铜板保留)
SET @hs_reset17 := (SELECT COUNT(*) = 0 FROM `game_homestead_meta` WHERE `k` = 'reset_v17');

DELETE FROM `game_homestead_wear`       WHERE @hs_reset17 = 1;
DELETE FROM `game_homestead_gear`       WHERE @hs_reset17 = 1;
DELETE FROM `game_homestead_expedition` WHERE @hs_reset17 = 1;
DELETE FROM `game_homestead_loadout`    WHERE @hs_reset17 = 1;

INSERT IGNORE INTO `game_homestead_meta` (`k`, `v`)
VALUES ('reset_v17', DATE_FORMAT(NOW(), '%Y-%m-%d %H:%i:%s'));

-- ------------------------------------------------------------
-- V15.54 小院慢生活内容扩版(150 级 / 11 技能×12 动作 / 9 阶工具 / 强化 0→+10 / 稀有 ppm+保底):
--   新增 rare_stat 稀有硬保底计数(一人一物一行,结算回写 since);
--   内容表的物品/工具编码整体换代,旧存档里的库存与工具行保留但读不到(内容找不到即忽略),
--   一次性清档留到产品确认后由 reset_v18 执行,本次不动玩家进度。
-- ------------------------------------------------------------

CREATE TABLE IF NOT EXISTS `game_homestead_rare_stat` (
  `id`         BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`    BIGINT      NOT NULL COMMENT '用户ID',
  `item_code`  VARCHAR(24) NOT NULL COMMENT '稀有物编码(见 content/homestead/items.json)',
  `since`      BIGINT      NOT NULL DEFAULT 0 COMMENT '距上次命中的完成次数(硬保底计数,命中归零)',
  `created_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '建档时间',
  `updated_at` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_item` (`user_id`, `item_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活稀有保底计数';

-- ------------------------------------------------------------
-- V15.55 小院慢生活 P2 战斗(3 门战斗技能 / 修具石 / 胜场统计):
--   player 增 total_battles / total_wins(战斗成就指标,幂等补列);
--   内容表新增 3 门战斗技能与修具石 REPAIR_STONE(物品工具动作全在 JSON,无需建表)。
-- ------------------------------------------------------------

SET @hs_add_battles := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `game_homestead_player` ADD COLUMN `total_battles` BIGINT NOT NULL DEFAULT 0 COMMENT ''历史战斗场次(成就指标)'' AFTER `total_actions`, ADD COLUMN `total_wins` BIGINT NOT NULL DEFAULT 0 COMMENT ''历史战斗胜场(成就指标)'' AFTER `total_battles`',
    'SELECT ''skip: total_battles already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_homestead_player' AND COLUMN_NAME = 'total_battles'
);
PREPARE hs_add_battles_stmt FROM @hs_add_battles;
EXECUTE hs_add_battles_stmt;
DEALLOCATE PREPARE hs_add_battles_stmt;

-- ------------------------------------------------------------
-- V15.56 小院慢生活 P3 强化三轴(概率强化 / 磨损 / 修具石修复):
--   tool 与 gear 各补 wear / worn_level(幂等补列);
--   新表 enhance_stat 只存掷点序号 attempt_seq(强化/洗练/重铸共用,失败也 +1)。
-- ------------------------------------------------------------

SET @hs_add_tool_wear := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `game_homestead_tool` ADD COLUMN `enhance` INT NOT NULL DEFAULT 0 COMMENT ''强化等级(0–10)'' AFTER `tier`, ADD COLUMN `wear` INT NOT NULL DEFAULT 0 COMMENT ''磨损计数'' AFTER `enhance`, ADD COLUMN `worn_level` INT NOT NULL DEFAULT 0 COMMENT ''磨损欠账'' AFTER `wear`',
    'SELECT ''skip: tool wear already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_homestead_tool' AND COLUMN_NAME = 'wear'
);
PREPARE hs_add_tool_wear_stmt FROM @hs_add_tool_wear;
EXECUTE hs_add_tool_wear_stmt;
DEALLOCATE PREPARE hs_add_tool_wear_stmt;

SET @hs_add_gear_wear := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `game_homestead_gear` ADD COLUMN `wear` INT NOT NULL DEFAULT 0 COMMENT ''磨损计数'' AFTER `enhance`, ADD COLUMN `worn_level` INT NOT NULL DEFAULT 0 COMMENT ''磨损欠账'' AFTER `wear`',
    'SELECT ''skip: gear wear already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_homestead_gear' AND COLUMN_NAME = 'wear'
);
PREPARE hs_add_gear_wear_stmt FROM @hs_add_gear_wear;
EXECUTE hs_add_gear_wear_stmt;
DEALLOCATE PREPARE hs_add_gear_wear_stmt;

CREATE TABLE IF NOT EXISTS `game_homestead_enhance_stat` (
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

-- ------------------------------------------------------------
-- V15.58 小院慢生活随身携带(食盒/水囊):
--   carry 表一格一种,容量由穿戴中的行囊品质决定;划拨守恒,不吃背包。
-- ------------------------------------------------------------

CREATE TABLE IF NOT EXISTS `game_homestead_carry` (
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

-- ------------------------------------------------------------
-- V15.60 小院慢生活任务与支线(计划 §11.5):
--   任务板 6 格、四类任务、凭证兑换所与访客赠礼。
--   player 增 task_token(凭证只落列不进背包);
--   quest_state 记每格状态(内容按 用户/轮次/格位/刷新次数 现算,接取时快照);
--   quest_meta 记屏蔽牌与访客赠礼;quest_exchange 记兑换所每周限购。
-- ------------------------------------------------------------

SET @hs_add_task_token := (
  SELECT IF(
    (SELECT COUNT(*) FROM information_schema.COLUMNS
      WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_homestead_player'
        AND COLUMN_NAME = 'task_token') = 0,
    'ALTER TABLE `game_homestead_player` ADD COLUMN `task_token` INT NOT NULL DEFAULT 0 COMMENT ''任务凭证(兑换所货币,只落本列,不进背包)'' AFTER `shop_seq`',
    'DO 0'
  )
);
PREPARE hs_add_task_token_stmt FROM @hs_add_task_token;
EXECUTE hs_add_task_token_stmt;
DEALLOCATE PREPARE hs_add_task_token_stmt;

CREATE TABLE IF NOT EXISTS `game_homestead_quest_state` (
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
  `skill`          VARCHAR(16) DEFAULT NULL COMMENT '目标技能编码',
  `action_code`    VARCHAR(32) DEFAULT NULL COMMENT '目标动作编码',
  `item_code`      VARCHAR(24) DEFAULT NULL COMMENT '交付物编码(仅 DELIVER)',
  `target`         INT         NOT NULL DEFAULT 0 COMMENT '目标值(次数/件数/累计伤害)',
  `hits`           INT         NOT NULL DEFAULT 0 COMMENT '讨伐场数(仅 HUNT,奖励按它折算)',
  `minutes`        INT         NOT NULL DEFAULT 0 COMMENT '模板时长(分钟)',
  `coins`          BIGINT      NOT NULL DEFAULT 0 COMMENT '奖励铜板(接取时锁定)',
  `tokens`         INT         NOT NULL DEFAULT 0 COMMENT '奖励任务凭证',
  `progress`       INT         NOT NULL DEFAULT 0 COMMENT '已完成进度(结算累计,不跨格共享)',
  `blocked`        TINYINT     NOT NULL DEFAULT 0 COMMENT '此格已用屏蔽牌(不再出杂务)',
  `cooldown_until` DATETIME(3) DEFAULT NULL COMMENT '冷却结束时刻(领取/放弃后开始计时)',
  `accepted_at`    DATETIME(3) DEFAULT NULL COMMENT '接取时刻',
  `updated_at`     DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_slot` (`user_id`, `slot`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活任务格状态(板面内容不落库,接取时快照)';

CREATE TABLE IF NOT EXISTS `game_homestead_quest_meta` (
  `id`           BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`      BIGINT   NOT NULL COMMENT '用户ID',
  `blocks`       INT      NOT NULL DEFAULT 0 COMMENT '持有的屏蔽牌数(上限 3,买来未用时留在这里)',
  `last_spawn_epoch` BIGINT NOT NULL DEFAULT 0 COMMENT '上次补充任务的生成轮次(满了也照常前移,间隙不补)',
  `visitor_date` DATE     DEFAULT NULL COMMENT '上次领取访客赠礼的日期(等于今天即已领)',
  `created_at`   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '建档时间',
  `updated_at`   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活任务元数据(屏蔽牌/访客赠礼)';

CREATE TABLE IF NOT EXISTS `game_homestead_quest_exchange` (
  `id`            BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id`       BIGINT      NOT NULL COMMENT '用户ID',
  `exchange_code` VARCHAR(24) NOT NULL COMMENT '兑换所条目编码(QEX_BADGE 等)',
  `week_key`      VARCHAR(12) NOT NULL DEFAULT '' COMMENT '统计周(ISO 周键,如 2026-W48;跨周自动清零)',
  `used`          INT         NOT NULL DEFAULT 0 COMMENT '本周已兑换次数(对照 quests.json 的 week 限购)',
  `updated_at`    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_code` (`user_id`, `exchange_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活凭证兑换所每周限购计数';

-- ------------------------------------------------------------
-- V15.61 小院慢生活存档整体重置(reset_v18,产品已确认):
--   内容与结构整体换代后旧档无从对齐(工具/技能/装备编码全换),
--   一次性清空全部玩家进度;守卫本身留在 meta,重跑迁移不再清档。
-- ------------------------------------------------------------
SET @hs_reset18 := (SELECT COUNT(*) = 0 FROM `game_homestead_meta` WHERE `k` = 'reset_v18');

DELETE FROM `game_homestead_quest_state`    WHERE @hs_reset18 = 1;
DELETE FROM `game_homestead_quest_exchange` WHERE @hs_reset18 = 1;
DELETE FROM `game_homestead_quest_meta`     WHERE @hs_reset18 = 1;
DELETE FROM `game_homestead_carry`          WHERE @hs_reset18 = 1;
DELETE FROM `game_homestead_enhance_stat`   WHERE @hs_reset18 = 1;
DELETE FROM `game_homestead_rare_stat`      WHERE @hs_reset18 = 1;
DELETE FROM `game_homestead_buff`           WHERE @hs_reset18 = 1;
DELETE FROM `game_homestead_building`       WHERE @hs_reset18 = 1;
DELETE FROM `game_homestead_loadout`        WHERE @hs_reset18 = 1;
DELETE FROM `game_homestead_expedition`     WHERE @hs_reset18 = 1;
DELETE FROM `game_homestead_wear`           WHERE @hs_reset18 = 1;
DELETE FROM `game_homestead_gear`           WHERE @hs_reset18 = 1;
DELETE FROM `game_homestead_tool`           WHERE @hs_reset18 = 1;
DELETE FROM `game_homestead_item`           WHERE @hs_reset18 = 1;
DELETE FROM `game_homestead_skill`          WHERE @hs_reset18 = 1;
DELETE FROM `game_homestead_player`         WHERE @hs_reset18 = 1;

INSERT IGNORE INTO `game_homestead_meta` (`k`, `v`)
VALUES ('reset_v18', DATE_FORMAT(NOW(), '%Y-%m-%d %H:%i:%s'));

-- ------------------------------------------------------------
-- V15.62 小院慢生活装备体系收口(与 schema.sql 同结构):
--   装备加「洗练分配」、工具加「加冕」、玩家档加「已加冕套装」;三列都幂等补。
-- ------------------------------------------------------------
SET @add_homestead_refine := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `game_homestead_gear` ADD COLUMN `refine` VARCHAR(32) NOT NULL DEFAULT '''' COMMENT ''洗练分配(atk:def:hp:powerBp;空串=按部位权重)'' AFTER `reroll_seq`',
    'SELECT ''skip: homestead gear refine already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_homestead_gear' AND COLUMN_NAME = 'refine'
);
PREPARE add_homestead_refine_stmt FROM @add_homestead_refine;
EXECUTE add_homestead_refine_stmt;
DEALLOCATE PREPARE add_homestead_refine_stmt;

SET @add_homestead_crowned := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `game_homestead_tool` ADD COLUMN `crowned` TINYINT NOT NULL DEFAULT 0 COMMENT ''已加冕(1=满阶加冕;+2% 速度、磨损阈值 ×2)'' AFTER `worn_level`',
    'SELECT ''skip: homestead tool crowned already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_homestead_tool' AND COLUMN_NAME = 'crowned'
);
PREPARE add_homestead_crowned_stmt FROM @add_homestead_crowned;
EXECUTE add_homestead_crowned_stmt;
DEALLOCATE PREPARE add_homestead_crowned_stmt;

SET @add_homestead_crowned_sets := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `game_homestead_player` ADD COLUMN `crowned_sets` VARCHAR(255) NOT NULL DEFAULT '''' COMMENT ''已加冕的套装编码(逗号分隔;档位 3/6/9、效果 ×1.5、磨损阈值 ×2)'' AFTER `task_token`',
    'SELECT ''skip: homestead player crowned_sets already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_homestead_player' AND COLUMN_NAME = 'crowned_sets'
);
PREPARE add_homestead_crowned_sets_stmt FROM @add_homestead_crowned_sets;
EXECUTE add_homestead_crowned_sets_stmt;
DEALLOCATE PREPARE add_homestead_crowned_sets_stmt;

-- 瓦舍炊烟场地筹建和施工。已完成的场地保留原等级。
SET @hs_ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
  AND table_name = 'game_homestead_building' AND column_name = 'construction_at'), 'SELECT 1',
  'ALTER TABLE game_homestead_building ADD COLUMN construction_at BIGINT NOT NULL DEFAULT 0 COMMENT ''施工开始的 Unix 毫秒，空闲为 0'' AFTER level');
PREPARE hs_stmt FROM @hs_ddl;
EXECUTE hs_stmt;
DEALLOCATE PREPARE hs_stmt;
SET @hs_ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
  AND table_name = 'game_homestead_building' AND column_name = 'finish_at'), 'SELECT 1',
  'ALTER TABLE game_homestead_building ADD COLUMN finish_at BIGINT NOT NULL DEFAULT 0 COMMENT ''竣工的 Unix 毫秒，空闲为 0'' AFTER construction_at');
PREPARE hs_stmt FROM @hs_ddl;
EXECUTE hs_stmt;
DEALLOCATE PREPARE hs_stmt;

-- 瓦舍炊烟工坊在途项目；旧档首次结算按已穿装备承接工艺。
SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
  AND table_name = 'game_homestead_player' AND column_name = 'workshop_projects'), 'SELECT 1',
  'ALTER TABLE game_homestead_player ADD COLUMN workshop_projects JSON DEFAULT NULL');
PREPARE workshop_stmt FROM @ddl;
EXECUTE workshop_stmt;
DEALLOCATE PREPARE workshop_stmt;
SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
  AND table_name = 'game_homestead_player' AND column_name = 'gear_craft_tier'), 'SELECT 1',
  'ALTER TABLE game_homestead_player ADD COLUMN gear_craft_tier TINYINT DEFAULT NULL');
PREPARE workshop_stmt FROM @ddl;
EXECUTE workshop_stmt;
DEALLOCATE PREPARE workshop_stmt;
SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
  AND table_name = 'game_homestead_player' AND column_name = 'combat_journal'), 'SELECT 1',
  'ALTER TABLE game_homestead_player ADD COLUMN combat_journal JSON DEFAULT NULL');
PREPARE battle_stmt FROM @ddl;
EXECUTE battle_stmt;
DEALLOCATE PREPARE battle_stmt;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
  AND table_name = 'game_homestead_player' AND column_name = 'active_hand'), 'SELECT 1',
  'ALTER TABLE game_homestead_player ADD COLUMN active_hand VARCHAR(16) NOT NULL DEFAULT ''WEAPON''');
PREPARE battle_stmt FROM @ddl;
EXECUTE battle_stmt;
DEALLOCATE PREPARE battle_stmt;

-- 瓦舍炊烟服务类工作位(换物/换钱/强化/分解/兑换/副本):与挂机动作共用唯一工作位,改为按时完成。
SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
  AND table_name = 'game_homestead_player' AND column_name = 'service_job'), 'SELECT 1',
  'ALTER TABLE game_homestead_player ADD COLUMN service_job JSON DEFAULT NULL');
PREPARE service_job_stmt FROM @ddl;
EXECUTE service_job_stmt;
DEALLOCATE PREPARE service_job_stmt;

-- 瓦舍炊烟主动战斗技能:各流派技能栏顺序、技能等级与施放熟练度(JSON 信封)。
SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
  AND table_name = 'game_homestead_player' AND column_name = 'combat_skills'), 'SELECT 1',
  'ALTER TABLE game_homestead_player ADD COLUMN combat_skills JSON DEFAULT NULL');
PREPARE combat_skills_stmt FROM @ddl;
EXECUTE combat_skills_stmt;
DEALLOCATE PREPARE combat_skills_stmt;

-- 瓦舍炊烟对局回放:最近一场战斗的逐回合日志(副本十五波或挂机一场),前端播放后 ack 清空。
SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
  AND table_name = 'game_homestead_player' AND column_name = 'battle_log'), 'SELECT 1',
  'ALTER TABLE game_homestead_player ADD COLUMN battle_log JSON DEFAULT NULL');
PREPARE battle_log_stmt FROM @ddl;
EXECUTE battle_log_stmt;
DEALLOCATE PREPARE battle_log_stmt;

-- 瓦舍炊烟任务板改为「每 8 小时新增一条、上限 20 条」的累计列表:
--   每行记住生成轮次(内容按它现算),元数据记住上次补充轮次(满了也照常前移,间隙不补)。
SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
  AND table_name = 'game_homestead_quest_state' AND column_name = 'spawn_epoch'), 'SELECT 1',
  'ALTER TABLE game_homestead_quest_state ADD COLUMN spawn_epoch BIGINT NOT NULL DEFAULT 0 COMMENT ''生成该任务的 8 小时轮次'' AFTER board_epoch');
PREPARE quest_spawn_stmt FROM @ddl;
EXECUTE quest_spawn_stmt;
DEALLOCATE PREPARE quest_spawn_stmt;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
  AND table_name = 'game_homestead_quest_meta' AND column_name = 'last_spawn_epoch'), 'SELECT 1',
  'ALTER TABLE game_homestead_quest_meta ADD COLUMN last_spawn_epoch BIGINT NOT NULL DEFAULT 0 COMMENT ''上次补充任务的生成轮次'' AFTER blocks');
PREPARE quest_last_spawn_stmt FROM @ddl;
EXECUTE quest_last_spawn_stmt;
DEALLOCATE PREPARE quest_last_spawn_stmt;

-- 瓦舍炊烟装备工艺台阶由 1/4/7/9 改为 1/3/5/7/9:旧「4」是四阶素材(37 级)的钥匙,新口径下叫 T5。
-- 新台阶不再产生 4,重复执行无副作用;在途研习跨版本完成由服务端归正。
UPDATE game_homestead_player SET gear_craft_tier = 5 WHERE gear_craft_tier = 4;

-- 瓦舍炊烟技能动作队列:一格任务 = 动作 + 执行次数,做完自动接下一件。
-- 格数(含正在做的那格)初始 2(正在做 + 能排一件),铜板扩容;队列本体存 JSON(队头与 action_code 同一行,便于离线切段结算)。
SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
  AND table_name = 'game_homestead_player' AND column_name = 'queue_slots'), 'SELECT 1',
  'ALTER TABLE game_homestead_player ADD COLUMN queue_slots TINYINT NOT NULL DEFAULT 2 COMMENT ''技能动作队列格数(含正在做的那格)'' AFTER service_job');
PREPARE queue_slots_stmt FROM @ddl;
EXECUTE queue_slots_stmt;
DEALLOCATE PREPARE queue_slots_stmt;

-- 队列默认格数由 1 抬到 2:建列之前的老库已经按 DEFAULT 1 落过,这里把列默认值与存量 1 格一起抬到 2,
-- 否则「有活在干时排下一件」在默认档位下会被判队列已满。重复执行无副作用。
ALTER TABLE game_homestead_player MODIFY COLUMN queue_slots TINYINT NOT NULL DEFAULT 2 COMMENT '技能动作队列格数(含正在做的那格,铜板扩容到 5)';
UPDATE game_homestead_player SET queue_slots = 2 WHERE queue_slots < 2;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
  AND table_name = 'game_homestead_player' AND column_name = 'action_queue'), 'SELECT 1',
  'ALTER TABLE game_homestead_player ADD COLUMN action_queue JSON DEFAULT NULL COMMENT ''技能动作队列([{action,times,done}];队头即 action_code)'' AFTER queue_slots');
PREPARE action_queue_stmt FROM @ddl;
EXECUTE action_queue_stmt;
DEALLOCATE PREPARE action_queue_stmt;

-- 瓦舍炊烟换装预设扩到 50 套:可绑技能自动换装(一门技能只归一套),payload 改存蓝本编码后需要更长。
SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
  AND table_name = 'game_homestead_loadout' AND column_name = 'bind_skill'), 'SELECT 1',
  'ALTER TABLE game_homestead_loadout ADD COLUMN bind_skill VARCHAR(24) NULL COMMENT ''绑定的技能编码(NULL=不自动换装,一门技能只归一套)'' AFTER payload');
PREPARE loadout_bind_stmt FROM @ddl;
EXECUTE loadout_bind_stmt;
DEALLOCATE PREPARE loadout_bind_stmt;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
  AND table_name = 'game_homestead_loadout' AND column_name = 'payload' AND character_maximum_length >= 1024), 'SELECT 1',
  'ALTER TABLE game_homestead_loadout MODIFY COLUMN payload VARCHAR(1024) NOT NULL DEFAULT '''' COMMENT ''穿戴快照(HEAD:蓝本编码,RING_A:15;数字=旧实例 id;空串=空预设)''');
PREPARE loadout_payload_stmt FROM @ddl;
EXECUTE loadout_payload_stmt;
DEALLOCATE PREPARE loadout_payload_stmt;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema = DATABASE()
  AND table_name = 'game_homestead_loadout' AND index_name = 'uk_user_bind'), 'SELECT 1',
  'ALTER TABLE game_homestead_loadout ADD UNIQUE KEY uk_user_bind (user_id, bind_skill)');
PREPARE loadout_bind_idx_stmt FROM @ddl;
EXECUTE loadout_bind_idx_stmt;
DEALLOCATE PREPARE loadout_bind_idx_stmt;

-- 瓦舍炊烟技能栏跟着战斗配装走:配装里再存一份三流派技能栏快照(NULL=老配装,应用时不改技能栏)。
SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
  AND table_name = 'game_homestead_loadout' AND column_name = 'combat_skills'), 'SELECT 1',
  'ALTER TABLE game_homestead_loadout ADD COLUMN combat_skills JSON DEFAULT NULL COMMENT ''技能栏快照(流派→slots/triggers;NULL=不随配装切换)'' AFTER bind_skill');
PREPARE loadout_combat_stmt FROM @ddl;
EXECUTE loadout_combat_stmt;
DEALLOCATE PREPARE loadout_combat_stmt;

-- 瓦舍炊烟七维修为。存量玩家在持有玩家行锁时按技能与当前武器折算。
SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
  AND table_name = 'game_homestead_player' AND column_name = 'professions'), 'SELECT 1',
  'ALTER TABLE game_homestead_player ADD COLUMN professions JSON DEFAULT NULL');
PREPARE homestead_professions_stmt FROM @ddl;
EXECUTE homestead_professions_stmt;
DEALLOCATE PREPARE homestead_professions_stmt;

-- 强化翻到 20 级：事务内一次性保留每件旧装备的强度与磨损欠账。
SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
  AND table_name = 'game_homestead_gear' AND column_name = 'legacy_enhance'), 'SELECT 1',
  'ALTER TABLE game_homestead_gear ADD COLUMN legacy_enhance INT NOT NULL DEFAULT 0');
PREPARE hs_enhance_stmt FROM @ddl;
EXECUTE hs_enhance_stmt;
DEALLOCATE PREPARE hs_enhance_stmt;

START TRANSACTION;
INSERT IGNORE INTO game_homestead_meta (k, v) VALUES ('enhance_20', 'migrated');
SET @hs_legacy_enhance = ROW_COUNT();
SELECT 'gear' AS clamped_old_enhance, COUNT(*) AS rows_affected FROM game_homestead_gear
WHERE @hs_legacy_enhance = 1 AND (enhance NOT BETWEEN 0 AND 10 OR worn_level NOT BETWEEN 0 AND 10) HAVING COUNT(*) > 0
UNION ALL
SELECT 'tool', COUNT(*) FROM game_homestead_tool WHERE @hs_legacy_enhance = 1
AND (enhance NOT BETWEEN 0 AND 10 OR worn_level NOT BETWEEN 0 AND 10) HAVING COUNT(*) > 0;
UPDATE game_homestead_gear
SET legacy_enhance = LEAST(10, GREATEST(0, enhance, worn_level)),
    enhance = LEAST(10, GREATEST(0, enhance)), worn_level = LEAST(10, GREATEST(0, worn_level))
WHERE @hs_legacy_enhance = 1 AND (enhance <> 0 OR worn_level <> 0);
UPDATE game_homestead_tool SET enhance = LEAST(10, GREATEST(0, enhance)), worn_level = LEAST(10, GREATEST(0, worn_level))
WHERE @hs_legacy_enhance = 1 AND (enhance NOT BETWEEN 0 AND 10 OR worn_level NOT BETWEEN 0 AND 10);
COMMIT;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
  AND table_name = 'game_homestead_player' AND column_name = 'quest_points'), 'SELECT 1',
  'ALTER TABLE game_homestead_player ADD COLUMN quest_points INT NOT NULL DEFAULT 0');
PREPARE quest_upgrade_stmt FROM @ddl;
EXECUTE quest_upgrade_stmt;
DEALLOCATE PREPARE quest_upgrade_stmt;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
  AND table_name = 'game_homestead_player' AND column_name = 'gift_seq'), 'SELECT 1',
  'ALTER TABLE game_homestead_player ADD COLUMN gift_seq BIGINT NOT NULL DEFAULT 0');
PREPARE quest_upgrade_stmt FROM @ddl;
EXECUTE quest_upgrade_stmt;
DEALLOCATE PREPARE quest_upgrade_stmt;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
  AND table_name = 'game_homestead_quest_meta' AND column_name = 'upgrades'), 'SELECT 1',
  'ALTER TABLE game_homestead_quest_meta ADD COLUMN upgrades JSON DEFAULT NULL');
PREPARE quest_upgrade_stmt FROM @ddl;
EXECUTE quest_upgrade_stmt;
DEALLOCATE PREPARE quest_upgrade_stmt;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
  AND table_name = 'game_homestead_quest_state' AND column_name IN ('blocked_skill', 'blocked_code')), 'SELECT 1',
  'ALTER TABLE game_homestead_quest_state ADD COLUMN blocked_skill VARCHAR(16) DEFAULT NULL');
PREPARE quest_upgrade_stmt FROM @ddl;
EXECUTE quest_upgrade_stmt;
DEALLOCATE PREPARE quest_upgrade_stmt;

-- ---------------------------------------------------------------------------
-- 瓦舍炊烟 V16.67:彻底解绑狩猎/守夜/驱邪
-- 1) 任务格归属改 target_code/blocked_code(讨伐单存地图码);2) 配装去掉 bind_skill;
-- 3) 清理三门旧技能、三件工具、三栋场地、九条旧 buff 目标和指向旧战斗动作的在途挂机。
-- ---------------------------------------------------------------------------
SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
  AND table_name = 'game_homestead_quest_state' AND column_name = 'skill')
  AND NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
  AND table_name = 'game_homestead_quest_state' AND column_name = 'target_code'),
  'ALTER TABLE game_homestead_quest_state CHANGE COLUMN `skill` `target_code` VARCHAR(24) DEFAULT NULL COMMENT ''归属编码(讨伐存地图码,其余存技能码)''',
  'SELECT 1');
PREPARE hs_unbind_stmt FROM @ddl;
EXECUTE hs_unbind_stmt;
DEALLOCATE PREPARE hs_unbind_stmt;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
  AND table_name = 'game_homestead_quest_state' AND column_name = 'target_code'), 'SELECT 1',
  'ALTER TABLE game_homestead_quest_state ADD COLUMN target_code VARCHAR(24) DEFAULT NULL COMMENT ''归属编码(讨伐存地图码,其余存技能码)''');
PREPARE hs_unbind_stmt FROM @ddl;
EXECUTE hs_unbind_stmt;
DEALLOCATE PREPARE hs_unbind_stmt;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
  AND table_name = 'game_homestead_quest_state' AND column_name = 'blocked_skill')
  AND NOT EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
  AND table_name = 'game_homestead_quest_state' AND column_name = 'blocked_code'),
  'ALTER TABLE game_homestead_quest_state CHANGE COLUMN `blocked_skill` `blocked_code` VARCHAR(24) DEFAULT NULL COMMENT ''屏蔽的归属编码(地图码或技能码,NULL=按牌面档位)''',
  'SELECT 1');
PREPARE hs_unbind_stmt FROM @ddl;
EXECUTE hs_unbind_stmt;
DEALLOCATE PREPARE hs_unbind_stmt;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
  AND table_name = 'game_homestead_quest_state' AND column_name = 'blocked_code'), 'SELECT 1',
  'ALTER TABLE game_homestead_quest_state ADD COLUMN blocked_code VARCHAR(24) DEFAULT NULL COMMENT ''屏蔽的归属编码(地图码或技能码,NULL=按牌面档位)''');
PREPARE hs_unbind_stmt FROM @ddl;
EXECUTE hs_unbind_stmt;
DEALLOCATE PREPARE hs_unbind_stmt;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema = DATABASE()
  AND table_name = 'game_homestead_loadout' AND index_name = 'uk_user_bind'),
  'ALTER TABLE game_homestead_loadout DROP INDEX uk_user_bind', 'SELECT 1');
PREPARE hs_unbind_stmt FROM @ddl;
EXECUTE hs_unbind_stmt;
DEALLOCATE PREPARE hs_unbind_stmt;

SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
  AND table_name = 'game_homestead_loadout' AND column_name = 'bind_skill'),
  'ALTER TABLE game_homestead_loadout DROP COLUMN bind_skill', 'SELECT 1');
PREPARE hs_unbind_stmt FROM @ddl;
EXECUTE hs_unbind_stmt;
DEALLOCATE PREPARE hs_unbind_stmt;

SET @hs_unbind_pattern = '^(CLEAN_HOUSE|EXORCISE_BOSS_1|DRIVE_FRIGHT|EXORCISE_PATROL_2|BREAK_CURSE|EXORCISE_PATROL_3|CAPTURE_DEMON|EXORCISE_BOSS_4|CALM_SOUL|EXORCISE_PATROL_5|FERRY_GHOST|EXORCISE_PATROL_6|SLAY_PHANTOM|EXORCISE_BOSS_7|SEAL_DEMON|SEAL_NINE_NETHER|PURGE_EVIL|EXORCISE_PATROL_9|TAIYI_CLEANSE|LUOTIAN_RITE|HUNT_RABBIT|HUNT_BOSS_1|SHOOT_PHEASANT|HUNT_PATROL_2|TRACK_DEER|HUNT_PATROL_3|FIGHT_WOLF|HUNT_BOSS_4|HUNT_BEAR|HUNT_PATROL_5|AMBUSH_TIGER|HUNT_PATROL_6|CHASE_LEOPARD|HUNT_BOSS_7|BIND_JIAO|PIERCE_CLOUD|SLAY_DRAGON|HUNT_PATROL_9|BEAST_KING|HUNT_RITE|NIGHT_PATROL|WARD_BOSS_1|GUARD_GRANARY|WARD_PATROL_2|FIGHT_MOUNTAIN_SPIRIT|WARD_PATROL_3|CALM_NIGHT_CRY|WARD_BOSS_4|GUARD_VILLAGE_GATE|WARD_PATROL_5|GUARD_ANCESTRAL_HALL|WARD_PATROL_6|FIGHT_YAKSHA|WARD_BOSS_7|WARD_HOUSE|ETERNAL_LAMP|ETERNAL_LIGHT|WARD_PATROL_9|WARD_RITE|TEN_THOUSAND_LIGHTS)$';
SET @hs_unbind_json = '(CLEAN_HOUSE|EXORCISE_BOSS_1|DRIVE_FRIGHT|EXORCISE_PATROL_2|BREAK_CURSE|EXORCISE_PATROL_3|CAPTURE_DEMON|EXORCISE_BOSS_4|CALM_SOUL|EXORCISE_PATROL_5|FERRY_GHOST|EXORCISE_PATROL_6|SLAY_PHANTOM|EXORCISE_BOSS_7|SEAL_DEMON|SEAL_NINE_NETHER|PURGE_EVIL|EXORCISE_PATROL_9|TAIYI_CLEANSE|LUOTIAN_RITE|HUNT_RABBIT|HUNT_BOSS_1|SHOOT_PHEASANT|HUNT_PATROL_2|TRACK_DEER|HUNT_PATROL_3|FIGHT_WOLF|HUNT_BOSS_4|HUNT_BEAR|HUNT_PATROL_5|AMBUSH_TIGER|HUNT_PATROL_6|CHASE_LEOPARD|HUNT_BOSS_7|BIND_JIAO|PIERCE_CLOUD|SLAY_DRAGON|HUNT_PATROL_9|BEAST_KING|HUNT_RITE|NIGHT_PATROL|WARD_BOSS_1|GUARD_GRANARY|WARD_PATROL_2|FIGHT_MOUNTAIN_SPIRIT|WARD_PATROL_3|CALM_NIGHT_CRY|WARD_BOSS_4|GUARD_VILLAGE_GATE|WARD_PATROL_5|GUARD_ANCESTRAL_HALL|WARD_PATROL_6|FIGHT_YAKSHA|WARD_BOSS_7|WARD_HOUSE|ETERNAL_LAMP|ETERNAL_LIGHT|WARD_PATROL_9|WARD_RITE|TEN_THOUSAND_LIGHTS)';
START TRANSACTION;
INSERT IGNORE INTO game_homestead_meta (k, v) VALUES ('unbind_combat_v16_67', 'migrated');
SET @hs_unbind = ROW_COUNT();
DELETE FROM game_homestead_skill WHERE @hs_unbind = 1 AND skill_code IN ('HUNT', 'WARD', 'EXORCISE');
DELETE FROM game_homestead_tool WHERE @hs_unbind = 1 AND tool_code IN ('T_HUNT', 'T_WARD', 'T_EXORCISE');
DELETE FROM game_homestead_building WHERE @hs_unbind = 1 AND building_code IN ('HUNTING_LODGE', 'WATCHTOWER', 'ALTAR');
DELETE FROM game_homestead_buff WHERE @hs_unbind = 1 AND target IN ('HUNT', 'WARD', 'EXORCISE');
DELETE FROM game_homestead_quest_state
WHERE @hs_unbind = 1 AND (type = 'HUNT' OR target_code IN ('HUNT', 'WARD', 'EXORCISE'));
UPDATE game_homestead_player SET action_code = NULL, action_progress_ms = 0
WHERE @hs_unbind = 1 AND action_code REGEXP @hs_unbind_pattern;
UPDATE game_homestead_player SET action_queue = NULL
WHERE @hs_unbind = 1 AND action_queue IS NOT NULL AND action_queue REGEXP @hs_unbind_json;
UPDATE game_homestead_player SET service_job = NULL
WHERE @hs_unbind = 1 AND service_job IS NOT NULL AND service_job REGEXP @hs_unbind_json;
COMMIT;

-- 2026-12-04: 工具也是装备。穿戴格加 tool_code(与 gear_id 互斥),手位穿工具才生效
SET @hs_sql := IF(
  (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_homestead_wear' AND COLUMN_NAME = 'tool_code') = 0,
  'ALTER TABLE `game_homestead_wear`
     ADD COLUMN `tool_code` VARCHAR(24) DEFAULT NULL COMMENT ''穿着的工具编码(主手 T_<技能> / 副手 OFF_GATHER|OFF_PROCESS|OFF_SERVICE;与 gear_id 互斥)'' AFTER `gear_id`',
  'DO 0');
PREPARE hs_stmt FROM @hs_sql;
EXECUTE hs_stmt;
DEALLOCATE PREPARE hs_stmt;

-- 2026-12-06: 小院慢生活学徒(第四轮 §8 D)。一门技能一名,离线按该技能最低阶动作 40% 产量结算,
-- 最多攒 12 小时;待领取产出存在 pending 里,领取后清空。
CREATE TABLE IF NOT EXISTS `game_homestead_apprentice` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL,
  `skill_code` VARCHAR(16) NOT NULL,
  `level` INT NOT NULL DEFAULT 1,
  `hired_at` DATETIME(3) NOT NULL,
  `last_settle_at` DATETIME(3) NOT NULL,
  `pending` JSON DEFAULT NULL,
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_skill` (`user_id`, `skill_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活学徒(离线 40% 产量,12 小时封顶)';

-- 2026-12-06: 小院慢生活技能周常委托(第四轮 §8 E)。每门技能每周一单,目标次数与奖励配在
-- quests.json 的 weekly 段;周一零点换周(ISO 周键),跨周不改历史行,读档时清掉上周的行。
CREATE TABLE IF NOT EXISTS `game_homestead_weekly` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL,
  `skill_code` VARCHAR(16) NOT NULL,
  `week_key` VARCHAR(10) NOT NULL,
  `target` INT NOT NULL,
  `progress` INT NOT NULL DEFAULT 0,
  `claimed` TINYINT NOT NULL DEFAULT 0,
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_skill_week` (`user_id`, `skill_code`, `week_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活技能周常委托(每门每周一单)';

-- 2026-12-07: 贷款合同编号。family_loan 加 contract_no(选填,照合同填写,只做留存与展示)
SET @fb_contract_sql := IF(
  (SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_loan' AND COLUMN_NAME = 'contract_no') = 0,
  'ALTER TABLE `family_loan` ADD COLUMN `contract_no` VARCHAR(100) DEFAULT NULL COMMENT ''贷款合同编号(选填)'' AFTER `name`',
  'DO 0');
PREPARE fb_contract_stmt FROM @fb_contract_sql;
EXECUTE fb_contract_stmt;
DEALLOCATE PREPARE fb_contract_stmt;

-- 2026-12-10: 小院慢生活宝石镶嵌(材质独立与产物体系 P6)。装备加一列已镶宝石,
-- 逗号分隔且空位留空(槽位由蓝本档位推导,不建表);照 refine 的幂等补列做法。
SET @add_homestead_gear_gems := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `game_homestead_gear` ADD COLUMN `gems` VARCHAR(64) NOT NULL DEFAULT '''' COMMENT ''已镶宝石(GEM_<家族>_T<阶> 逗号分隔,空位留空)'' AFTER `refine`',
    'SELECT ''skip: homestead gear gems already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_homestead_gear' AND COLUMN_NAME = 'gems'
);
PREPARE add_homestead_gear_gems_stmt FROM @add_homestead_gear_gems;
EXECUTE add_homestead_gear_gems_stmt;
DEALLOCATE PREPARE add_homestead_gear_gems_stmt;

-- 2026-12-11: 博客 AI 封面总开关。家庭级默认关闭;开启后博客编辑页在封面上传框右侧显示 AI 生图入口,
-- 复用「图片生成(IMAGE)」功能绑定的模型。幂等补列。
SET @add_blog_ai_cover := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `sys_family_info` ADD COLUMN `blog_ai_cover_enabled` TINYINT NOT NULL DEFAULT 0 COMMENT ''博客 AI 封面总开关(0=关闭;开启后编辑页显示 AI 生图入口)'' AFTER `photo_ai_caption_enabled`',
    'SELECT ''skip: blog ai cover already exists'' AS msg')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_family_info' AND COLUMN_NAME = 'blog_ai_cover_enabled'
);
PREPARE add_blog_ai_cover_stmt FROM @add_blog_ai_cover;
EXECUTE add_blog_ai_cover_stmt;
DEALLOCATE PREPARE add_blog_ai_cover_stmt;

-- 瓦舍炊烟个人蓝图与成品工艺
SET @hs_craft_column := IF(EXISTS(SELECT 1 FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'game_homestead_player' AND column_name = 'craft_blueprints'), 'SELECT 1',
  'ALTER TABLE game_homestead_player ADD COLUMN craft_blueprints JSON DEFAULT NULL');
PREPARE hs_craft_stmt FROM @hs_craft_column;
EXECUTE hs_craft_stmt;
DEALLOCATE PREPARE hs_craft_stmt;

SET @hs_craft_column := IF(EXISTS(SELECT 1 FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'game_homestead_tool' AND column_name = 'craft_spec'), 'SELECT 1',
  'ALTER TABLE game_homestead_tool ADD COLUMN craft_spec JSON DEFAULT NULL');
PREPARE hs_craft_stmt FROM @hs_craft_column;
EXECUTE hs_craft_stmt;
DEALLOCATE PREPARE hs_craft_stmt;

SET @hs_craft_column := IF(EXISTS(SELECT 1 FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'game_homestead_gear' AND column_name = 'craft_spec'), 'SELECT 1',
  'ALTER TABLE game_homestead_gear ADD COLUMN craft_spec JSON DEFAULT NULL');
PREPARE hs_craft_stmt FROM @hs_craft_column;
EXECUTE hs_craft_stmt;
DEALLOCATE PREPARE hs_craft_stmt;

SET @hs_craft_column := IF(EXISTS(SELECT 1 FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'game_homestead_player' AND column_name = 'gem_legacy_tier'), 'SELECT 1',
  'ALTER TABLE game_homestead_player ADD COLUMN gem_legacy_tier TINYINT DEFAULT NULL');
PREPARE hs_craft_stmt FROM @hs_craft_column;
EXECUTE hs_craft_stmt;
DEALLOCATE PREPARE hs_craft_stmt;

SET @hs_craft_column := IF(EXISTS(SELECT 1 FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'game_homestead_expedition' AND column_name = 'star_route'), 'SELECT 1',
  'ALTER TABLE game_homestead_expedition ADD COLUMN star_route VARCHAR(24) DEFAULT NULL');
PREPARE hs_craft_stmt FROM @hs_craft_column;
EXECUTE hs_craft_stmt;
DEALLOCATE PREPARE hs_craft_stmt;

-- 2026-12-18 V17.96 健康日指标：跑步、运动后心率恢复、站立分钟。
INSERT IGNORE INTO `sys_dict_item` (`dict_group`, `dict_value`, `meaning`) VALUES
('health_metric', 'STAND_TIME_MIN',                '站立分钟'),
('health_metric', 'HEART_RATE_RECOVERY',           '运动后 1 分钟心率恢复'),
('health_metric', 'RUNNING_SPEED',                 '跑步速度'),
('health_metric', 'RUNNING_POWER',                 '跑步功率'),
('health_metric', 'RUNNING_STRIDE_LENGTH',         '跑步步长'),
('health_metric', 'RUNNING_GROUND_CONTACT_TIME',   '跑步触地时间'),
('health_metric', 'RUNNING_VERTICAL_OSCILLATION',  '跑步垂直振幅'),
('health_metric', 'RUNNING_CADENCE',               '跑步步频');

-- iOS 商店版，默认关闭，仅全站备份包含敏感工单
CREATE TABLE IF NOT EXISTS `sys_store_case` (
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

-- 2026-12-22: 瓦舍炊烟任务屏蔽槽。前 9 格选采集/加工技能,第 10 格讨伐屏蔽需先解锁 COMBAT_BLOCK。
SET @hs_quest_block_slots := IF(EXISTS(SELECT 1 FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'game_homestead_quest_meta' AND column_name = 'block_slots'), 'SELECT 1',
  'ALTER TABLE game_homestead_quest_meta ADD COLUMN block_slots JSON DEFAULT NULL COMMENT ''屏蔽槽选择(JSON: slots 技能码数组, combat 是否屏蔽讨伐)'' AFTER upgrades');
PREPARE hs_quest_block_slots_stmt FROM @hs_quest_block_slots;
EXECUTE hs_quest_block_slots_stmt;
DEALLOCATE PREPARE hs_quest_block_slots_stmt;

-- 2026-12-22 V18.82 开源组件台账：Android 系统密码记录器（Credential Manager）
INSERT INTO `sys_oss_component` (`name`, `component_type`, `package_ref`, `current_version`, `license`, `repo_url`, `purpose`, `integration_status`)
SELECT 'AndroidX Credential Manager', 'MAVEN', 'androidx.credentials:credentials', '1.6.0', 'Apache-2.0', 'https://developer.android.com/jetpack/androidx/releases/credentials', 'Android 系统密码记录器读写登录凭据', 'FULL'
WHERE NOT EXISTS (SELECT 1 FROM `sys_oss_component` WHERE `package_ref` = 'androidx.credentials:credentials');
INSERT INTO `sys_oss_component` (`name`, `component_type`, `package_ref`, `current_version`, `license`, `repo_url`, `purpose`, `integration_status`)
SELECT 'Credential Manager Play Services Auth', 'MAVEN', 'androidx.credentials:credentials-play-services-auth', '1.6.0', 'Apache-2.0', 'https://developer.android.com/jetpack/androidx/releases/credentials', 'Android Credential Manager 的 Google Play 服务实现', 'FULL'
WHERE NOT EXISTS (SELECT 1 FROM `sys_oss_component` WHERE `package_ref` = 'androidx.credentials:credentials-play-services-auth');
-- 2026-12-22: 瓦舍炊烟场地施工加速。记录当前在建项目已雇工人数，开工/竣工时归零。
SET @hs_building_workers := IF(EXISTS(SELECT 1 FROM information_schema.columns
  WHERE table_schema = DATABASE() AND table_name = 'game_homestead_building' AND column_name = 'workers'), 'SELECT 1',
  'ALTER TABLE game_homestead_building ADD COLUMN workers INT NOT NULL DEFAULT 0 COMMENT ''当前施工已雇工人数，空闲为 0'' AFTER finish_at');
PREPARE hs_building_workers_stmt FROM @hs_building_workers;
EXECUTE hs_building_workers_stmt;
DEALLOCATE PREPARE hs_building_workers_stmt;
-- 2026-12-22: 瓦舍炊烟学徒 v2。学堂解锁、档位/升级、每日工时与冷却、流水线;流水线存 meta 一行。
SET @hs_apprentice_col := IF((SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_homestead_apprentice' AND COLUMN_NAME = 'tier') = 0,
  'ALTER TABLE `game_homestead_apprentice` ADD COLUMN `tier` INT NOT NULL DEFAULT 1 COMMENT ''学徒档位(1–5)'' AFTER `level`', 'DO 0');
PREPARE hs_apprentice_col_stmt FROM @hs_apprentice_col; EXECUTE hs_apprentice_col_stmt; DEALLOCATE PREPARE hs_apprentice_col_stmt;
SET @hs_apprentice_col := IF((SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_homestead_apprentice' AND COLUMN_NAME = 'upgrades') = 0,
  'ALTER TABLE `game_homestead_apprentice` ADD COLUMN `upgrades` JSON DEFAULT NULL COMMENT ''升级等级(JSON)'' AFTER `pending`', 'DO 0');
PREPARE hs_apprentice_col_stmt FROM @hs_apprentice_col; EXECUTE hs_apprentice_col_stmt; DEALLOCATE PREPARE hs_apprentice_col_stmt;
SET @hs_apprentice_col := IF((SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_homestead_apprentice' AND COLUMN_NAME = 'work_day') = 0,
  'ALTER TABLE `game_homestead_apprentice` ADD COLUMN `work_day` VARCHAR(10) DEFAULT NULL COMMENT ''当前工作日(yyyy-MM-dd)'' AFTER `upgrades`', 'DO 0');
PREPARE hs_apprentice_col_stmt FROM @hs_apprentice_col; EXECUTE hs_apprentice_col_stmt; DEALLOCATE PREPARE hs_apprentice_col_stmt;
SET @hs_apprentice_col := IF((SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_homestead_apprentice' AND COLUMN_NAME = 'work_used_ms') = 0,
  'ALTER TABLE `game_homestead_apprentice` ADD COLUMN `work_used_ms` BIGINT NOT NULL DEFAULT 0 COMMENT ''当日已用工作时长(毫秒)'' AFTER `work_day`', 'DO 0');
PREPARE hs_apprentice_col_stmt FROM @hs_apprentice_col; EXECUTE hs_apprentice_col_stmt; DEALLOCATE PREPARE hs_apprentice_col_stmt;
SET @hs_apprentice_col := IF((SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_homestead_apprentice' AND COLUMN_NAME = 'cooldown_until') = 0,
  'ALTER TABLE `game_homestead_apprentice` ADD COLUMN `cooldown_until` DATETIME(3) DEFAULT NULL COMMENT ''冷却截止时刻'' AFTER `work_used_ms`', 'DO 0');
PREPARE hs_apprentice_col_stmt FROM @hs_apprentice_col; EXECUTE hs_apprentice_col_stmt; DEALLOCATE PREPARE hs_apprentice_col_stmt;
SET @hs_apprentice_col := IF((SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'game_homestead_apprentice' AND COLUMN_NAME = 'pipeline_id') = 0,
  'ALTER TABLE `game_homestead_apprentice` ADD COLUMN `pipeline_id` BIGINT DEFAULT NULL COMMENT ''当前绑定流水线 id'' AFTER `cooldown_until`', 'DO 0');
PREPARE hs_apprentice_col_stmt FROM @hs_apprentice_col; EXECUTE hs_apprentice_col_stmt; DEALLOCATE PREPARE hs_apprentice_col_stmt;
CREATE TABLE IF NOT EXISTS `game_homestead_apprentice_meta` (
  `user_id` BIGINT NOT NULL,
  `pipeline_level` INT NOT NULL DEFAULT 0,
  `pipelines` JSON DEFAULT NULL,
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='小院慢生活学徒流水线(每人一行)';


-- 2026-12-22 V18.85 家庭保险箱支持保密文本条目:kind 区分账密/保密文本,secret_enc 存加密长文本。
SET @vault_kind_col := IF((SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_vault_item' AND COLUMN_NAME = 'kind') = 0,
  'ALTER TABLE `family_vault_item` ADD COLUMN `kind` VARCHAR(20) NOT NULL DEFAULT ''CREDENTIAL'' COMMENT ''条目类型: CREDENTIAL账密/SECRET保密文本'' AFTER `family_id`', 'DO 0');
PREPARE vault_kind_col_stmt FROM @vault_kind_col; EXECUTE vault_kind_col_stmt; DEALLOCATE PREPARE vault_kind_col_stmt;
SET @vault_secret_col := IF((SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_vault_item' AND COLUMN_NAME = 'secret_enc') = 0,
  'ALTER TABLE `family_vault_item` ADD COLUMN `secret_enc` MEDIUMTEXT COMMENT ''保密文本密文 ENC(...)(AES-GCM,盐值 sys_parameter.aes-salt,仅 SECRET)'' AFTER `password_enc`', 'DO 0');
PREPARE vault_secret_col_stmt FROM @vault_secret_col; EXECUTE vault_secret_col_stmt; DEALLOCATE PREPARE vault_secret_col_stmt;
INSERT IGNORE INTO `sys_dict_item` (`dict_group`, `dict_value`, `meaning`) VALUES
('vault_kind', 'CREDENTIAL', '账号密码'),
('vault_kind', 'SECRET',     '保密文本');

-- 2026-12-25 V19.25 日程「记一笔」记录表(个人私有):按 user_id 归属与查询,family_id 用于备份归档;
-- client_key 为前端幂等键(唯一约束允许多个 NULL);撤回/删除为物理删除,无 updated_at/deleted 列。
CREATE TABLE IF NOT EXISTS `family_schedule_record` (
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

-- 2026-12-25 V19.26 日程农历录入:家庭计划目标日支持农历(存换算后的公历日 + 农历字段)。
-- 提醒表 calendar/lunar_month/lunar_day/is_leap 列已存在,仅放开任意周期可录入;纪念日 recurring 放开 MONTHLY 每月。
INSERT IGNORE INTO `sys_dict_item` (`dict_group`, `dict_value`, `meaning`) VALUES
('ann_recurring', 'MONTHLY', '每月');
SET @plan_calendar_col := IF((SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_plan' AND COLUMN_NAME = 'calendar') = 0,
  'ALTER TABLE `family_plan` ADD COLUMN `calendar` VARCHAR(20) NOT NULL DEFAULT ''solar'' COMMENT ''历法: solar阳历/lunar农历(target_date 非空时有意义)'' AFTER `target_date`', 'DO 0');
PREPARE plan_calendar_col_stmt FROM @plan_calendar_col; EXECUTE plan_calendar_col_stmt; DEALLOCATE PREPARE plan_calendar_col_stmt;
SET @plan_lunar_month_col := IF((SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_plan' AND COLUMN_NAME = 'lunar_month') = 0,
  'ALTER TABLE `family_plan` ADD COLUMN `lunar_month` TINYINT DEFAULT NULL COMMENT ''农历月(1-12,农历目标日时必填)'' AFTER `calendar`', 'DO 0');
PREPARE plan_lunar_month_col_stmt FROM @plan_lunar_month_col; EXECUTE plan_lunar_month_col_stmt; DEALLOCATE PREPARE plan_lunar_month_col_stmt;
SET @plan_lunar_day_col := IF((SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_plan' AND COLUMN_NAME = 'lunar_day') = 0,
  'ALTER TABLE `family_plan` ADD COLUMN `lunar_day` TINYINT DEFAULT NULL COMMENT ''农历日(1-30,农历目标日时必填)'' AFTER `lunar_month`', 'DO 0');
PREPARE plan_lunar_day_col_stmt FROM @plan_lunar_day_col; EXECUTE plan_lunar_day_col_stmt; DEALLOCATE PREPARE plan_lunar_day_col_stmt;
SET @plan_is_leap_col := IF((SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_plan' AND COLUMN_NAME = 'is_leap') = 0,
  'ALTER TABLE `family_plan` ADD COLUMN `is_leap` TINYINT NOT NULL DEFAULT 0 COMMENT ''农历是否闰月: 0否/1是'' AFTER `lunar_day`', 'DO 0');
PREPARE plan_is_leap_col_stmt FROM @plan_is_leap_col; EXECUTE plan_is_leap_col_stmt; DEALLOCATE PREPARE plan_is_leap_col_stmt;

-- 2026-12-25 Markdown 渲染栈切换:marked → markdown-it + github-markdown-css + highlight.js(按需高亮)。
--   旧坐标先删再插新坐标(与历史种子重放兼容);NPM 行统一置 RENOVATE。
DELETE FROM `sys_oss_component` WHERE `component_type` = 'NPM' AND `package_ref` = 'marked';
INSERT IGNORE INTO `sys_oss_component` (`name`, `component_type`, `package_ref`, `current_version`, `license`, `repo_url`, `purpose`, `integration_status`) VALUES
('Markdown-it', 'NPM', 'markdown-it', '15.2.1', 'MIT', 'https://github.com/markdown-it/markdown-it', 'Markdown 解析(全站富文本渲染)', 'FULL'),
('GitHub Markdown CSS', 'NPM', 'github-markdown-css', '5.9.0', 'MIT', 'https://github.com/sindresorhus/github-markdown-css', 'Markdown 正文排版基线', 'FULL'),
('highlight.js', 'NPM', 'highlight.js', '11.13.0', 'BSD-3-Clause', 'https://github.com/highlightjs/highlight.js', 'Markdown 代码块语法高亮(按需加载)', 'FULL');
UPDATE `sys_oss_component` SET `managed_by` = 'RENOVATE'
 WHERE `component_type` = 'NPM' AND `package_ref` IN ('markdown-it', 'github-markdown-css', 'highlight.js');

CREATE TABLE IF NOT EXISTS `sys_ai_turn` (
  id CHAR(36) NOT NULL,
  thread_id CHAR(36) NOT NULL,
  family_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  title VARCHAR(80) NOT NULL,
  prompt TEXT NOT NULL,
  reply MEDIUMTEXT NOT NULL,
  status VARCHAR(16) NOT NULL,
  created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
  PRIMARY KEY (id),
  KEY idx_ai_thread (family_id,user_id,thread_id,created_at,id),
  KEY idx_ai_recent (family_id,user_id,created_at,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='私人 AI 聊天轮次，删除后仅保留当日额度记录';

-- P1 chat model options
SET @p1_sql = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='sys_family_ai_model' AND column_name='chat_rounds'), 'SELECT 1', 'ALTER TABLE sys_family_ai_model ADD COLUMN `chat_rounds` INT DEFAULT NULL');
PREPARE p1_stmt FROM @p1_sql;
EXECUTE p1_stmt;
DEALLOCATE PREPARE p1_stmt;
SET @p1_sql = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='sys_family_ai_model' AND column_name='chat_max_tokens'), 'SELECT 1', 'ALTER TABLE sys_family_ai_model ADD COLUMN `chat_max_tokens` INT DEFAULT NULL');
PREPARE p1_stmt FROM @p1_sql;
EXECUTE p1_stmt;
DEALLOCATE PREPARE p1_stmt;
SET @p1_sql = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='sys_family_ai_model' AND column_name='chat_temperature'), 'SELECT 1', 'ALTER TABLE sys_family_ai_model ADD COLUMN `chat_temperature` DOUBLE DEFAULT NULL');
PREPARE p1_stmt FROM @p1_sql;
EXECUTE p1_stmt;
DEALLOCATE PREPARE p1_stmt;

-- P1 chat protocols
SET @p1_sql = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='sys_family_ai_model' AND column_name='chat_protocol'), 'SELECT 1', 'ALTER TABLE sys_family_ai_model ADD COLUMN chat_protocol VARCHAR(16) DEFAULT NULL');
PREPARE p1_stmt FROM @p1_sql;
EXECUTE p1_stmt;
DEALLOCATE PREPARE p1_stmt;
SET @p1_sql = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='sys_family_ai_model' AND column_name='chat_thinking'), 'SELECT 1', 'ALTER TABLE sys_family_ai_model ADD COLUMN chat_thinking VARCHAR(16) DEFAULT NULL');
PREPARE p1_stmt FROM @p1_sql;
EXECUTE p1_stmt;
DEALLOCATE PREPARE p1_stmt;
SET @p1_sql = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='sys_family_ai_model' AND column_name='chat_effort'), 'SELECT 1', 'ALTER TABLE sys_family_ai_model ADD COLUMN chat_effort VARCHAR(16) DEFAULT NULL');
PREPARE p1_stmt FROM @p1_sql;
EXECUTE p1_stmt;
DEALLOCATE PREPARE p1_stmt;

-- P2 private chat pictures
SET @p2_sql = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='sys_ai_turn' AND column_name='source_image'), 'SELECT 1', 'ALTER TABLE sys_ai_turn ADD COLUMN source_image CHAR(36) DEFAULT NULL');
PREPARE p2_stmt FROM @p2_sql;
EXECUTE p2_stmt;
DEALLOCATE PREPARE p2_stmt;
SET @p2_sql = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='sys_ai_turn' AND column_name='output_image'), 'SELECT 1', 'ALTER TABLE sys_ai_turn ADD COLUMN output_image CHAR(36) DEFAULT NULL');
PREPARE p2_stmt FROM @p2_sql;
EXECUTE p2_stmt;
DEALLOCATE PREPARE p2_stmt;

-- 智慧厨房：每个家庭每餐一条，版本用于多设备条件更新，配方在首次保存时冻结。
CREATE TABLE IF NOT EXISTS `family_kitchen_meal` (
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

-- 物品与户型图。历史坐标不回填，未知来源不能升级为手动标点。
SET @ihomy_item_ddl = IF(EXISTS (SELECT 1 FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_house' AND COLUMN_NAME = 'plan_version'),
    'SELECT 1', 'ALTER TABLE `family_house` ADD COLUMN `plan_version` BIGINT NOT NULL DEFAULT 0 COMMENT ''房屋布局版本''');
PREPARE ihomy_item_stmt FROM @ihomy_item_ddl;
EXECUTE ihomy_item_stmt;
DEALLOCATE PREPARE ihomy_item_stmt;
SET @ihomy_item_ddl = IF(EXISTS (SELECT 1 FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_house' AND INDEX_NAME = 'idx_house_image'),
    'SELECT 1', 'ALTER TABLE `family_house` ADD INDEX `idx_house_image` ((JSON_CONTAINS_PATH(IF(JSON_VALID(floor_plans),floor_plans,''{}''),''one'',''$.*.imageUrl'')))');
PREPARE ihomy_item_stmt FROM @ihomy_item_ddl;
EXECUTE ihomy_item_stmt;
DEALLOCATE PREPARE ihomy_item_stmt;
SET @ihomy_item_ddl = IF(EXISTS (SELECT 1 FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_item' AND COLUMN_NAME = 'location_version'),
    'SELECT 1', 'ALTER TABLE `family_item` ADD COLUMN `location_version` BIGINT NOT NULL DEFAULT 0 COMMENT ''物品位置版本''');
PREPARE ihomy_item_stmt FROM @ihomy_item_ddl;
EXECUTE ihomy_item_stmt;
DEALLOCATE PREPARE ihomy_item_stmt;
SET @ihomy_item_ddl = IF(EXISTS (SELECT 1 FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_item' AND COLUMN_NAME = 'mark_source'),
    'SELECT 1', 'ALTER TABLE `family_item` ADD COLUMN `mark_source` VARCHAR(12) DEFAULT NULL COMMENT ''标点来源，空为旧数据，NONE无标点，MANUAL手动''');
PREPARE ihomy_item_stmt FROM @ihomy_item_ddl;
EXECUTE ihomy_item_stmt;
DEALLOCATE PREPARE ihomy_item_stmt;
SET @ihomy_item_ddl = IF(EXISTS (SELECT 1 FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_item' AND INDEX_NAME = 'idx_item_room'),
    'SELECT 1', 'ALTER TABLE `family_item` ADD INDEX `idx_item_room` (`room_id`,`furniture_id`,`id`)');
PREPARE ihomy_item_stmt FROM @ihomy_item_ddl;
EXECUTE ihomy_item_stmt;
DEALLOCATE PREPARE ihomy_item_stmt;
SET @ihomy_item_ddl = IF(EXISTS (SELECT 1 FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_item' AND INDEX_NAME = 'idx_item_image'),
    'SELECT 1', 'ALTER TABLE `family_item` ADD INDEX `idx_item_image` (`image_url`(191))');
PREPARE ihomy_item_stmt FROM @ihomy_item_ddl;
EXECUTE ihomy_item_stmt;
DEALLOCATE PREPARE ihomy_item_stmt;

CREATE TABLE IF NOT EXISTS `family_item_operation` (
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

INSERT IGNORE INTO `sys_dict_item` (`dict_group`, `dict_value`, `meaning`) VALUES
('item_mark_source', 'NONE', '未标点'),
('item_mark_source', 'MANUAL', '手动标点'),
('item_operation_status', 'PENDING', '提交中'),
('item_operation_status', 'SAVED', '已保存'),
('item_operation_status', 'UNDONE', '已撤销');

-- 一碰即达：只保存资源引用，访问时复核权限。
CREATE TABLE IF NOT EXISTS `family_touch_tag` (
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

INSERT IGNORE INTO `sys_oss_component` (`name`, `component_type`, `package_ref`, `current_version`, `license`, `repo_url`, `purpose`, `integration_status`) VALUES
('qrcode-generator', 'NPM', 'qrcode-generator', '2.0.4', 'MIT', 'https://github.com/kazuhikoarase/qrcode-generator', '离线生成家庭标签二维码', 'FULL'),
('jsQR', 'NPM', 'jsqr', '1.4.0', 'Apache-2.0', 'https://github.com/cozmo/jsQR', '本机识别家庭标签二维码', 'FULL');

INSERT INTO `sys_home_module` (`code`, `title`, `icon`, `path`, `category`, `position`, `sort_order`, `enabled`)
SELECT 'touch','一碰即达','icon-touch','/touch','life','left',16,1
WHERE NOT EXISTS (SELECT 1 FROM `sys_home_module` WHERE `code`='touch' AND `family_id` IS NULL);

-- 一碰即达：按当前家庭分页选择可见内容。
SET @sql := IF(EXISTS (SELECT 1 FROM information_schema.statistics
  WHERE table_schema=DATABASE() AND table_name='family_recipe' AND index_name='idx_touch_picker'),
  'SELECT 1', 'ALTER TABLE `family_recipe` ADD KEY `idx_touch_picker` (`family_id`, `deleted`, `id` DESC)');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @sql := IF(EXISTS (SELECT 1 FROM information_schema.statistics
  WHERE table_schema=DATABASE() AND table_name='family_item' AND index_name='idx_touch_picker'),
  'SELECT 1', 'ALTER TABLE `family_item` ADD KEY `idx_touch_picker` (`family_id`, `id` DESC)');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @sql := IF(EXISTS (SELECT 1 FROM information_schema.statistics
  WHERE table_schema=DATABASE() AND table_name='family_anniversary' AND index_name='idx_touch_picker'),
  'SELECT 1', 'ALTER TABLE `family_anniversary` ADD KEY `idx_touch_picker` (`family_id`, `deleted`, `id` DESC)');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @sql := IF(EXISTS (SELECT 1 FROM information_schema.statistics
  WHERE table_schema=DATABASE() AND table_name='content_diary' AND index_name='idx_touch_picker'),
  'SELECT 1', 'ALTER TABLE `content_diary` ADD KEY `idx_touch_picker` (`family_id`, `deleted`, `id` DESC)');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @sql := IF(EXISTS (SELECT 1 FROM information_schema.statistics
  WHERE table_schema=DATABASE() AND table_name='content_video' AND index_name='idx_touch_picker'),
  'SELECT 1', 'ALTER TABLE `content_video` ADD KEY `idx_touch_picker` (`family_id`, `deleted`, `id` DESC)');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @sql := IF(EXISTS (SELECT 1 FROM information_schema.statistics
  WHERE table_schema=DATABASE() AND table_name='content_photo_album' AND index_name='idx_touch_picker'),
  'SELECT 1', 'ALTER TABLE `content_photo_album` ADD KEY `idx_touch_picker` (`family_id`, `deleted`, `id` DESC)');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
SET @sql := IF(EXISTS (SELECT 1 FROM information_schema.statistics
  WHERE table_schema=DATABASE() AND table_name='content_book' AND index_name='idx_touch_picker'),
  'SELECT 1', 'ALTER TABLE `content_book` ADD KEY `idx_touch_picker` (`family_id`, `deleted`, `status`, `id` DESC)');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 户型材质、家具方向和家庭设备挂点。保留原布局及旧客户端默认方向。

SET @plan_ddl := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `family_room` ADD COLUMN `design` TEXT DEFAULT NULL COMMENT ''材质、墙高与已确认门窗（米）'' AFTER `geometry`',
    'SELECT 1')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_room' AND COLUMN_NAME = 'design'
);
PREPARE plan_ddl_stmt FROM @plan_ddl;
EXECUTE plan_ddl_stmt;
DEALLOCATE PREPARE plan_ddl_stmt;

SET @plan_ddl := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `family_room` ADD COLUMN `mount_version` BIGINT NOT NULL DEFAULT 0 COMMENT ''设备挂点失效代次'' AFTER `design`',
    'SELECT 1')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_room' AND COLUMN_NAME = 'mount_version'
);
PREPARE plan_ddl_stmt FROM @plan_ddl;
EXECUTE plan_ddl_stmt;
DEALLOCATE PREPARE plan_ddl_stmt;

SET @plan_ddl := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `family_furniture` ADD COLUMN `rotation` SMALLINT NOT NULL DEFAULT 0 COMMENT ''顺时针朝向（0、90、180、270）'' AFTER `h`',
    'SELECT 1')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'family_furniture' AND COLUMN_NAME = 'rotation'
);
PREPARE plan_ddl_stmt FROM @plan_ddl;
EXECUTE plan_ddl_stmt;
DEALLOCATE PREPARE plan_ddl_stmt;

SET @plan_ddl := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `sys_iot_device` ADD COLUMN `state_attrs` TEXT DEFAULT NULL COMMENT ''允许展示的设备属性'' AFTER `state`',
    'SELECT 1')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_iot_device' AND COLUMN_NAME = 'state_attrs'
);
PREPARE plan_ddl_stmt FROM @plan_ddl;
EXECUTE plan_ddl_stmt;
DEALLOCATE PREPARE plan_ddl_stmt;

SET @plan_ddl := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `sys_iot_device` ADD COLUMN `state_micros` BIGINT DEFAULT NULL COMMENT ''HA 状态更新时间（微秒）'' AFTER `state_attrs`',
    'SELECT 1')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_iot_device' AND COLUMN_NAME = 'state_micros'
);
PREPARE plan_ddl_stmt FROM @plan_ddl;
EXECUTE plan_ddl_stmt;
DEALLOCATE PREPARE plan_ddl_stmt;

SET @plan_ddl := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `sys_iot_device` ADD COLUMN `plan_anchor` TEXT DEFAULT NULL COMMENT ''户型挂点及复核依据'' AFTER `state_micros`',
    'SELECT 1')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_iot_device' AND COLUMN_NAME = 'plan_anchor'
);
PREPARE plan_ddl_stmt FROM @plan_ddl;
EXECUTE plan_ddl_stmt;
DEALLOCATE PREPARE plan_ddl_stmt;

SET @plan_ddl := (
  SELECT IF(COUNT(*) = 0,
    'ALTER TABLE `sys_iot_device` ADD COLUMN `anchor_version` BIGINT NOT NULL DEFAULT 0 COMMENT ''户型挂点版本'' AFTER `plan_anchor`',
    'SELECT 1')
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'sys_iot_device' AND COLUMN_NAME = 'anchor_version'
);
PREPARE plan_ddl_stmt FROM @plan_ddl;
EXECUTE plan_ddl_stmt;
DEALLOCATE PREPARE plan_ddl_stmt;
