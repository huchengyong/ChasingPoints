-- +goose Up
-- 只记录签到是否通过到店距离核对，不保存用户坐标；历史签到和未核对位置的客户端均为 0。

SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'venue_checkins' AND COLUMN_NAME = 'on_site');
SET @ddl = IF(@col_exists = 0, 'ALTER TABLE `venue_checkins` ADD COLUMN `on_site` TINYINT(1) NOT NULL DEFAULT 0 COMMENT ''是否通过到店距离核对'' AFTER `user_id`', 'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- +goose Down

SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'venue_checkins' AND COLUMN_NAME = 'on_site');
SET @ddl = IF(@col_exists = 1, 'ALTER TABLE `venue_checkins` DROP COLUMN `on_site`', 'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
