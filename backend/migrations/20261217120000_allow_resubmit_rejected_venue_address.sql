-- +goose Up
-- 允许被拒绝（status = 3）的球馆释放完整地址，使用户补充资料后可按原地址重新提交；
-- 非拒绝状态（隐藏/已发布/待审核）的非空 full_address 仍受唯一索引约束。

SET @col_exists = (
  SELECT COUNT(*)
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'venues' AND COLUMN_NAME = 'active_full_address'
);
SET @ddl = IF(
  @col_exists = 0,
  'ALTER TABLE `venues` ADD COLUMN `active_full_address` VARCHAR(512) GENERATED ALWAYS AS (CASE WHEN `status` <> 3 AND `full_address` <> '''' THEN `full_address` ELSE NULL END) STORED',
  'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @idx_exists = (
  SELECT COUNT(*)
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'venues' AND INDEX_NAME = 'uniq_active_full_address'
);
SET @ddl = IF(
  @idx_exists = 0,
  'ALTER TABLE `venues` ADD UNIQUE KEY `uniq_active_full_address` (`active_full_address`)',
  'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @idx_exists = (
  SELECT COUNT(*)
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'venues' AND INDEX_NAME = 'idx_full_address'
);
SET @ddl = IF(
  @idx_exists = 0,
  'ALTER TABLE `venues` ADD KEY `idx_full_address` (`full_address`)',
  'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @idx_exists = (
  SELECT COUNT(*)
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'venues' AND INDEX_NAME = 'uniq_full_address'
);
SET @ddl = IF(
  @idx_exists > 0,
  'ALTER TABLE `venues` DROP INDEX `uniq_full_address`',
  'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- +goose Down
-- 说明：仅当表中不存在重复的已拒绝 full_address 时，回滚重建 uniq_full_address 才会成功。

SET @idx_exists = (
  SELECT COUNT(*)
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'venues' AND INDEX_NAME = 'uniq_full_address'
);
SET @ddl = IF(
  @idx_exists = 0,
  'ALTER TABLE `venues` ADD UNIQUE KEY `uniq_full_address` (`full_address`)',
  'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @idx_exists = (
  SELECT COUNT(*)
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'venues' AND INDEX_NAME = 'idx_full_address'
);
SET @ddl = IF(
  @idx_exists > 0,
  'ALTER TABLE `venues` DROP INDEX `idx_full_address`',
  'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @idx_exists = (
  SELECT COUNT(*)
  FROM information_schema.STATISTICS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'venues' AND INDEX_NAME = 'uniq_active_full_address'
);
SET @ddl = IF(
  @idx_exists > 0,
  'ALTER TABLE `venues` DROP INDEX `uniq_active_full_address`',
  'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @col_exists = (
  SELECT COUNT(*)
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'venues' AND COLUMN_NAME = 'active_full_address'
);
SET @ddl = IF(
  @col_exists = 1,
  'ALTER TABLE `venues` DROP COLUMN `active_full_address`',
  'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
