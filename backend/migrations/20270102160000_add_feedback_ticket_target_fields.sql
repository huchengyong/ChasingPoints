-- +goose Up
-- 为反馈工单增加可选的结构化关联对象字段，避免客户端把内部 ID 拼进正文。

SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'feedback_tickets' AND COLUMN_NAME = 'target_type');
SET @ddl = IF(@col_exists = 0, 'ALTER TABLE `feedback_tickets` ADD COLUMN `target_type` VARCHAR(32) NOT NULL DEFAULT '''' COMMENT ''关联对象类型: venue/user'' AFTER `category`', 'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'feedback_tickets' AND COLUMN_NAME = 'target_id');
SET @ddl = IF(@col_exists = 0, 'ALTER TABLE `feedback_tickets` ADD COLUMN `target_id` BIGINT NOT NULL DEFAULT 0 COMMENT ''关联对象ID'' AFTER `target_type`', 'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @idx_exists = (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'feedback_tickets' AND INDEX_NAME = 'idx_feedback_target');
SET @ddl = IF(@idx_exists = 0, 'ALTER TABLE `feedback_tickets` ADD KEY `idx_feedback_target` (`target_type`, `target_id`)', 'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- +goose Down

SET @idx_exists = (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'feedback_tickets' AND INDEX_NAME = 'idx_feedback_target');
SET @ddl = IF(@idx_exists = 1, 'ALTER TABLE `feedback_tickets` DROP INDEX `idx_feedback_target`', 'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'feedback_tickets' AND COLUMN_NAME = 'target_id');
SET @ddl = IF(@col_exists = 1, 'ALTER TABLE `feedback_tickets` DROP COLUMN `target_id`', 'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'feedback_tickets' AND COLUMN_NAME = 'target_type');
SET @ddl = IF(@col_exists = 1, 'ALTER TABLE `feedback_tickets` DROP COLUMN `target_type`', 'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
