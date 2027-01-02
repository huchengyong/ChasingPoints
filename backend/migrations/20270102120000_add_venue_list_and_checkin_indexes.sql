-- +goose Up

SET @idx_exists = (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'venues' AND INDEX_NAME = 'idx_venues_public_list');
SET @ddl = IF(@idx_exists = 0, 'ALTER TABLE `venues` ADD KEY `idx_venues_public_list` (`status`, `geo_status`, `duplicate_of_venue_id`, `id`)', 'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @idx_exists = (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'venues' AND INDEX_NAME = 'idx_venues_city_list');
SET @ddl = IF(@idx_exists = 0, 'ALTER TABLE `venues` ADD KEY `idx_venues_city_list` (`city`, `status`, `geo_status`, `duplicate_of_venue_id`, `id`)', 'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @idx_exists = (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'venue_checkins' AND INDEX_NAME = 'idx_venue_checkins_user_created_id');
SET @ddl = IF(@idx_exists = 0, 'ALTER TABLE `venue_checkins` ADD KEY `idx_venue_checkins_user_created_id` (`user_id`, `created_at`, `id`)', 'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- +goose Down

SET @idx_exists = (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'venue_checkins' AND INDEX_NAME = 'idx_venue_checkins_user_created_id');
SET @ddl = IF(@idx_exists > 0, 'ALTER TABLE `venue_checkins` DROP INDEX `idx_venue_checkins_user_created_id`', 'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @idx_exists = (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'venues' AND INDEX_NAME = 'idx_venues_city_list');
SET @ddl = IF(@idx_exists > 0, 'ALTER TABLE `venues` DROP INDEX `idx_venues_city_list`', 'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @idx_exists = (SELECT COUNT(*) FROM information_schema.STATISTICS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'venues' AND INDEX_NAME = 'idx_venues_public_list');
SET @ddl = IF(@idx_exists > 0, 'ALTER TABLE `venues` DROP INDEX `idx_venues_public_list`', 'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
