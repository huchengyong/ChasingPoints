-- +goose Up
-- 约球时间绝对时刻化：为 challenges 增加 scheduled_start_at / scheduled_end_at（DATETIME），回填历史北京时间预约记录，暂保留旧列一版以便回滚。

SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'challenges' AND COLUMN_NAME = 'scheduled_start_at');
SET @ddl = IF(@col_exists = 0, 'ALTER TABLE `challenges` ADD COLUMN `scheduled_start_at` DATETIME NULL COMMENT ''预约开始绝对时刻'' AFTER `game_type`', 'SELECT 1');
PREPARE challenge_abs_stmt FROM @ddl;
EXECUTE challenge_abs_stmt;
DEALLOCATE PREPARE challenge_abs_stmt;

SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'challenges' AND COLUMN_NAME = 'scheduled_end_at');
SET @ddl = IF(@col_exists = 0, 'ALTER TABLE `challenges` ADD COLUMN `scheduled_end_at` DATETIME NULL COMMENT ''预约结束绝对时刻'' AFTER `scheduled_start_at`', 'SELECT 1');
PREPARE challenge_abs_stmt FROM @ddl;
EXECUTE challenge_abs_stmt;
DEALLOCATE PREPARE challenge_abs_stmt;

UPDATE `challenges`
SET
  `scheduled_start_at` = DATE_ADD(
    TIMESTAMP(`scheduled_date`, SEC_TO_TIME(`start_hour` * 3600)),
    INTERVAL (TIMESTAMPDIFF(MINUTE, UTC_TIMESTAMP(), NOW()) - 480) MINUTE
  ),
  `scheduled_end_at` = DATE_ADD(
    DATE_ADD(TIMESTAMP(`scheduled_date`, '00:00:00'), INTERVAL `end_hour` HOUR),
    INTERVAL (TIMESTAMPDIFF(MINUTE, UTC_TIMESTAMP(), NOW()) - 480) MINUTE
  )
WHERE `scheduled_start_at` IS NULL
  AND `scheduled_date` IS NOT NULL
  AND `start_hour` IS NOT NULL
  AND `end_hour` IS NOT NULL;

-- +goose Down
SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'challenges' AND COLUMN_NAME = 'scheduled_end_at');
SET @ddl = IF(@col_exists > 0, 'ALTER TABLE `challenges` DROP COLUMN `scheduled_end_at`', 'SELECT 1');
PREPARE challenge_abs_stmt FROM @ddl;
EXECUTE challenge_abs_stmt;
DEALLOCATE PREPARE challenge_abs_stmt;

SET @col_exists = (SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'challenges' AND COLUMN_NAME = 'scheduled_start_at');
SET @ddl = IF(@col_exists > 0, 'ALTER TABLE `challenges` DROP COLUMN `scheduled_start_at`', 'SELECT 1');
PREPARE challenge_abs_stmt FROM @ddl;
EXECUTE challenge_abs_stmt;
DEALLOCATE PREPARE challenge_abs_stmt;
