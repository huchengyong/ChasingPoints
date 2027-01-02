-- +goose Up

SET @idx_exists = (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'venues' AND INDEX_NAME = 'idx_venues_admin_list');
SET @ddl = IF(@idx_exists = 0, 'ALTER TABLE `venues` ADD KEY `idx_venues_admin_list` (`status`, `duplicate_of_venue_id`, `id`)', 'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- +goose Down

SET @idx_exists = (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'venues' AND INDEX_NAME = 'idx_venues_admin_list');
SET @ddl = IF(@idx_exists > 0, 'ALTER TABLE `venues` DROP INDEX `idx_venues_admin_list`', 'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
