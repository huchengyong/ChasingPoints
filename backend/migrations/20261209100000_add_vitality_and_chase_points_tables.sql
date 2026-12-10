-- +goose Up

CREATE TABLE IF NOT EXISTS `vitality_chase_configs` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `config_key` VARCHAR(64) NOT NULL COMMENT '配置键',
  `config_json` TEXT NOT NULL COMMENT '活力值与追分值配置JSON',
  `updated_by` BIGINT NOT NULL DEFAULT 0 COMMENT '更新管理员ID',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_vitality_chase_configs_key` (`config_key`)
) ENGINE=InnoDB COMMENT='活力值与追分值配置表';

CREATE TABLE IF NOT EXISTS `user_vitality_profiles` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
  `current_vitality` INT NOT NULL DEFAULT 3 COMMENT '当前活力值',
  `last_refill_date` VARCHAR(10) NOT NULL DEFAULT '' COMMENT '最近回满业务日 YYYY-MM-DD',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_vitality_profiles_user_id` (`user_id`)
) ENGINE=InnoDB COMMENT='用户活力值档案表';

CREATE TABLE IF NOT EXISTS `user_vitality_logs` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
  `biz_type` VARCHAR(32) NOT NULL COMMENT '业务类型: match_loss/revive_card/match_void_refund',
  `biz_id` VARCHAR(64) NOT NULL COMMENT '幂等业务键',
  `change_amount` INT NOT NULL DEFAULT 0 COMMENT '变动值',
  `balance_after` INT NOT NULL DEFAULT 0 COMMENT '变动后活力值',
  `match_id` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '关联对局ID',
  `remark` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '备注',
  `biz_date` VARCHAR(10) NOT NULL DEFAULT '' COMMENT '业务日 YYYY-MM-DD',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_vitality_logs_biz` (`user_id`, `biz_type`, `biz_id`),
  KEY `idx_user_vitality_logs_user_id` (`user_id`, `id`),
  KEY `idx_user_vitality_logs_biz_date` (`biz_date`, `biz_type`)
) ENGINE=InnoDB COMMENT='用户活力值流水表';

CREATE TABLE IF NOT EXISTS `user_revive_cards` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
  `card_type` VARCHAR(32) NOT NULL COMMENT '卡类型: member_daily/checkin',
  `source_key` VARCHAR(64) NOT NULL COMMENT '发放幂等来源键',
  `status` VARCHAR(16) NOT NULL DEFAULT 'available' COMMENT '状态: available/used/expired',
  `expires_at` DATETIME NOT NULL COMMENT '过期时间',
  `used_at` DATETIME DEFAULT NULL COMMENT '使用时间',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_revive_cards_source` (`user_id`, `card_type`, `source_key`),
  KEY `idx_user_revive_cards_lookup` (`user_id`, `status`, `expires_at`),
  KEY `idx_user_revive_cards_created` (`created_at`, `card_type`)
) ENGINE=InnoDB COMMENT='用户复活卡包表';

CREATE TABLE IF NOT EXISTS `user_daily_checkins` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
  `checkin_date` VARCHAR(10) NOT NULL COMMENT '签到业务日 YYYY-MM-DD',
  `streak_days` INT NOT NULL DEFAULT 1 COMMENT '连续签到天数',
  `reward_granted` TINYINT NOT NULL DEFAULT 0 COMMENT '本次是否发放签到复活卡',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_daily_checkins_user_date` (`user_id`, `checkin_date`),
  KEY `idx_user_daily_checkins_user_id` (`user_id`, `id`)
) ENGINE=InnoDB COMMENT='用户每日签到记录表';

CREATE TABLE IF NOT EXISTS `user_chase_point_accounts` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
  `available_points` INT NOT NULL DEFAULT 0 COMMENT '可用追分值(允许为负)',
  `pending_points` INT NOT NULL DEFAULT 0 COMMENT '待核验追分值',
  `frozen` TINYINT NOT NULL DEFAULT 0 COMMENT '是否冻结: 0=否 1=是',
  `frozen_reason` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '冻结原因',
  `frozen_at` DATETIME DEFAULT NULL COMMENT '冻结时间',
  `frozen_by` BIGINT NOT NULL DEFAULT 0 COMMENT '操作管理员ID',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_chase_point_accounts_user_id` (`user_id`),
  KEY `idx_user_chase_point_accounts_frozen` (`frozen`)
) ENGINE=InnoDB COMMENT='用户追分值账户表';

CREATE TABLE IF NOT EXISTS `user_chase_watermarks` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
  `game_type` TINYINT NOT NULL COMMENT '球种',
  `season_id` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '赛季ID',
  `baseline_score` INT NOT NULL DEFAULT 1250 COMMENT '初始追分基线',
  `watermark_score` INT NOT NULL DEFAULT 1250 COMMENT '当前赛季追分线',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_chase_watermarks_ugs` (`user_id`, `game_type`, `season_id`),
  KEY `idx_user_chase_watermarks_user_season` (`user_id`, `season_id`)
) ENGINE=InnoDB COMMENT='用户赛季追分高水位表';

CREATE TABLE IF NOT EXISTS `chase_point_match_grants` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
  `match_id` BIGINT UNSIGNED NOT NULL COMMENT '对局ID',
  `opponent_user_id` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '对手用户ID',
  `game_type` TINYINT NOT NULL COMMENT '球种',
  `season_id` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '赛季ID',
  `vitality_change` INT NOT NULL DEFAULT 0 COMMENT '本场活力值变化',
  `vitality_reason` VARCHAR(32) NOT NULL DEFAULT '' COMMENT '活力值变化原因',
  `points` INT NOT NULL DEFAULT 0 COMMENT '本场产生的追分值',
  `status` VARCHAR(24) NOT NULL DEFAULT 'none' COMMENT '状态: none/pending_voucher/pending_review/approved/rejected/expired/voided',
  `reason_code` VARCHAR(32) NOT NULL DEFAULT '' COMMENT '未发放或状态原因码',
  `chase_line_before` INT NOT NULL DEFAULT 0 COMMENT '结算前追分线',
  `chase_line_after` INT NOT NULL DEFAULT 0 COMMENT '结算后追分线',
  `match_completed_at` DATETIME NOT NULL COMMENT '对局完成时间',
  `biz_date` VARCHAR(10) NOT NULL DEFAULT '' COMMENT '业务日 YYYY-MM-DD',
  `upload_deadline_at` DATETIME DEFAULT NULL COMMENT '凭证上传截止时间',
  `voucher_id` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '关联核验凭证ID',
  `reject_reason` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '驳回或作废原因',
  `reviewed_by` BIGINT NOT NULL DEFAULT 0 COMMENT '审核管理员ID',
  `reviewed_at` DATETIME DEFAULT NULL COMMENT '审核时间',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_chase_point_match_grants_user_match` (`user_id`, `match_id`),
  KEY `idx_chase_point_match_grants_match` (`match_id`),
  KEY `idx_chase_point_match_grants_deadline` (`status`, `upload_deadline_at`),
  KEY `idx_chase_point_match_grants_voucher` (`voucher_id`),
  KEY `idx_chase_point_match_grants_user_date` (`user_id`, `biz_date`, `status`),
  KEY `idx_chase_point_match_grants_biz_date` (`biz_date`, `status`)
) ENGINE=InnoDB COMMENT='对局活力与追分值结算记录表';

CREATE TABLE IF NOT EXISTS `chase_point_vouchers` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT UNSIGNED NOT NULL COMMENT '提交用户ID',
  `match_id` BIGINT UNSIGNED NOT NULL COMMENT '主关联对局ID',
  `biz_date` VARCHAR(10) NOT NULL DEFAULT '' COMMENT '对局业务日 YYYY-MM-DD',
  `venue_id` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '球馆ID',
  `venue_name` VARCHAR(128) NOT NULL DEFAULT '' COMMENT '球馆名称',
  `order_no` VARCHAR(128) NOT NULL DEFAULT '' COMMENT '开台订单号',
  `order_start_at` DATETIME DEFAULT NULL COMMENT '订单开始时间',
  `order_end_at` DATETIME DEFAULT NULL COMMENT '订单结束时间',
  `image_urls_json` TEXT NOT NULL COMMENT '凭证截图URL列表JSON',
  `images_purged_at` DATETIME DEFAULT NULL COMMENT '截图清理时间',
  `status` VARCHAR(24) NOT NULL DEFAULT 'pending' COMMENT '审核状态: pending/approved/rejected',
  `suspicious` TINYINT NOT NULL DEFAULT 0 COMMENT '是否可疑: 0=否 1=是',
  `suspicious_reasons` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '可疑原因列表',
  `reject_reason` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '审核驳回原因',
  `reviewed_by` BIGINT NOT NULL DEFAULT 0 COMMENT '审核管理员ID',
  `reviewed_at` DATETIME DEFAULT NULL COMMENT '审核时间',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_chase_point_vouchers_status_created` (`status`, `created_at`),
  KEY `idx_chase_point_vouchers_user_date_venue` (`user_id`, `biz_date`, `venue_name`),
  KEY `idx_chase_point_vouchers_order_venue` (`order_no`, `venue_name`),
  KEY `idx_chase_point_vouchers_purge` (`reviewed_at`, `images_purged_at`)
) ENGINE=InnoDB COMMENT='追分值开台订单核验凭证表';

CREATE TABLE IF NOT EXISTS `user_chase_point_logs` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
  `biz_type` VARCHAR(32) NOT NULL COMMENT '业务类型',
  `biz_id` VARCHAR(64) NOT NULL COMMENT '幂等业务键',
  `available_change` INT NOT NULL DEFAULT 0 COMMENT '可用追分值变化',
  `pending_change` INT NOT NULL DEFAULT 0 COMMENT '待核验追分值变化',
  `available_after` INT NOT NULL DEFAULT 0 COMMENT '变化后可用追分值',
  `pending_after` INT NOT NULL DEFAULT 0 COMMENT '变化后待核验追分值',
  `match_id` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '关联对局ID',
  `season_id` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '关联赛季ID',
  `operator_id` BIGINT NOT NULL DEFAULT 0 COMMENT '操作管理员ID',
  `remark` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '说明',
  `biz_date` VARCHAR(10) NOT NULL DEFAULT '' COMMENT '业务日 YYYY-MM-DD',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_chase_point_logs_biz` (`user_id`, `biz_type`, `biz_id`),
  KEY `idx_user_chase_point_logs_user_id` (`user_id`, `id`),
  KEY `idx_user_chase_point_logs_biz_date` (`biz_date`, `biz_type`)
) ENGINE=InnoDB COMMENT='用户追分值流水表';

CREATE TABLE IF NOT EXISTS `chase_point_redemptions` (
  `id` BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  `request_no` VARCHAR(64) NOT NULL COMMENT '幂等请求号',
  `user_id` BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
  `tier_code` VARCHAR(32) NOT NULL COMMENT '兑换档位编码',
  `tier_name` VARCHAR(64) NOT NULL COMMENT '兑换档位名称',
  `points_cost` INT NOT NULL COMMENT '消耗追分值',
  `member_days` INT NOT NULL COMMENT '兑换会员天数',
  `member_expires_before` DATETIME DEFAULT NULL COMMENT '兑换前会员到期时间',
  `member_expires_after` DATETIME NOT NULL COMMENT '兑换后会员到期时间',
  `biz_date` VARCHAR(10) NOT NULL DEFAULT '' COMMENT '业务日 YYYY-MM-DD',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_chase_point_redemptions_req` (`request_no`),
  KEY `idx_chase_point_redemptions_user_id` (`user_id`, `id`),
  KEY `idx_chase_point_redemptions_biz_date` (`biz_date`)
) ENGINE=InnoDB COMMENT='追分值兑换会员记录表';

SELECT COUNT(*) INTO @chase_points_completed_at_exists
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'season_settlements' AND COLUMN_NAME = 'chase_points_completed_at';
SET @ddl = IF(
  @chase_points_completed_at_exists = 0,
  'ALTER TABLE `season_settlements` ADD COLUMN `chase_points_completed_at` DATETIME DEFAULT NULL COMMENT ''赛季追分值奖励完成时间'' AFTER `titles_completed_at`',
  'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- +goose Down

SELECT COUNT(*) INTO @chase_points_completed_at_exists
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'season_settlements' AND COLUMN_NAME = 'chase_points_completed_at';
SET @ddl = IF(
  @chase_points_completed_at_exists > 0,
  'ALTER TABLE `season_settlements` DROP COLUMN `chase_points_completed_at`',
  'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

DROP TABLE IF EXISTS `chase_point_redemptions`;
DROP TABLE IF EXISTS `user_chase_point_logs`;
DROP TABLE IF EXISTS `chase_point_vouchers`;
DROP TABLE IF EXISTS `chase_point_match_grants`;
DROP TABLE IF EXISTS `user_chase_watermarks`;
DROP TABLE IF EXISTS `user_chase_point_accounts`;
DROP TABLE IF EXISTS `user_daily_checkins`;
DROP TABLE IF EXISTS `user_revive_cards`;
DROP TABLE IF EXISTS `user_vitality_logs`;
DROP TABLE IF EXISTS `user_vitality_profiles`;
DROP TABLE IF EXISTS `vitality_chase_configs`;
