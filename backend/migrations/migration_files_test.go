package migrations

import (
	"errors"
	"os"
	"strings"
	"testing"
)

func TestAdminTablesMigrationDownDoesNotWrapPlainDropsInStatementBlock(t *testing.T) {
	content, err := os.ReadFile("20260319180000_add_admin_tables.sql")
	if err != nil {
		t.Fatalf("read migration file: %v", err)
	}

	text := string(content)
	downIndex := strings.Index(text, "-- +goose Down")
	if downIndex < 0 {
		t.Fatal("expected goose down block")
	}

	downBlock := text[downIndex:]
	if strings.Contains(downBlock, "-- +goose StatementBegin") {
		t.Fatal("plain DROP TABLE statements in down block should not be wrapped by goose StatementBegin")
	}
}

func TestInitMigrationContainsFinalUserColumns(t *testing.T) {
	content, err := os.ReadFile("1765095195000_init.sql")
	if err != nil {
		t.Fatalf("read init migration: %v", err)
	}

	text := string(content)
	if !strings.Contains(text, "`push_token`") {
		t.Fatal("init migration should include users.push_token in final ddl")
	}
	if !strings.Contains(text, "`member_expires_at`") {
		t.Fatal("init migration should include users.member_expires_at in final ddl")
	}
}

func TestVenueMigrationContainsFinalRewardReviewColumn(t *testing.T) {
	content, err := os.ReadFile("20260303100001_add_tournament_season_venue_notification_rules_tables.sql")
	if err != nil {
		t.Fatalf("read tournament season venue migration: %v", err)
	}

	text := string(content)
	if !strings.Contains(text, "`reject_reason`") {
		t.Fatal("venue baseline migration should include venues.reject_reason in final ddl")
	}
}

func TestFavoriteVenueRewardMigrationDoesNotAlterBaseTables(t *testing.T) {
	content, err := os.ReadFile("20260326173000_add_favorite_venue_reward_tables.sql")
	if err != nil {
		t.Fatalf("read favorite venue reward migration: %v", err)
	}

	text := string(content)
	if strings.Contains(text, "ALTER TABLE `users`") || strings.Contains(text, "ALTER TABLE `venues`") {
		t.Fatal("favorite venue reward migration should be pure create/drop ddl after baseline reset")
	}
	if strings.Contains(text, "PREPARE ") || strings.Contains(text, "information_schema.COLUMNS") {
		t.Fatal("favorite venue reward migration should not include compatibility patch sql after baseline reset")
	}
}

func TestLegacyEventNewsSingleTableMigrationRemoved(t *testing.T) {
	_, err := os.Stat("20260323150000_add_event_news_table.sql")
	if err == nil {
		t.Fatal("legacy single-table event_news migration should be removed from clean baseline")
	}
	if !errors.Is(err, os.ErrNotExist) {
		t.Fatalf("stat legacy event_news migration: %v", err)
	}
}

func TestEventNewsScheduleMigrationDoesNotRecreateLegacyTableInDown(t *testing.T) {
	content, err := os.ReadFile("20260325110500_replace_event_news_with_schedule_tables.sql")
	if err != nil {
		t.Fatalf("read event news schedule migration: %v", err)
	}

	text := string(content)
	downIndex := strings.Index(text, "-- +goose Down")
	if downIndex < 0 {
		t.Fatal("expected goose down block")
	}
	downBlock := text[downIndex:]
	if strings.Contains(downBlock, "CREATE TABLE IF NOT EXISTS `event_news`") {
		t.Fatal("clean baseline event news migration should not recreate legacy single-table schema in down block")
	}
}

func TestWSTSyncMigrationAddsOfficialSourceFieldsAndIndexes(t *testing.T) {
	content, err := os.ReadFile("20260405100000_add_wst_sync_fields_and_indexes.sql")
	if err != nil {
		t.Fatalf("read wst sync migration: %v", err)
	}

	text := string(content)
	requiredSnippets := []string{
		"`source_tournament_id`",
		"`source_season_id`",
		"`information_page`",
		"`ticketing_link`",
		"`last_synced_at`",
		"`players`",
		"`tournaments`",
		"`tournament_matches`",
		"`source_player_id`",
		"`source_match_id`",
		"UNIQUE",
	}

	for _, snippet := range requiredSnippets {
		if !strings.Contains(text, snippet) {
			t.Fatalf("expected wst sync migration to contain %q", snippet)
		}
	}
}

func TestWSTSyncJobStatesMigrationCreatesCursorTable(t *testing.T) {
	content, err := os.ReadFile("20260408170000_add_wst_sync_job_states.sql")
	if err != nil {
		t.Fatalf("read wst sync job states migration: %v", err)
	}

	text := string(content)
	requiredSnippets := []string{
		"wst_sync_job_states",
		"`job_name`",
		"`last_successful_sync_at`",
		"UNIQUE KEY `uk_wst_sync_job_states_job_name`",
	}

	for _, snippet := range requiredSnippets {
		if !strings.Contains(text, snippet) {
			t.Fatalf("expected wst sync job state migration to contain %q", snippet)
		}
	}
}

func TestUserOauthProviderOpenIDMigrationAuditsDuplicatesBeforeUniqueIndex(t *testing.T) {
	content, err := os.ReadFile("20260820110000_add_user_oauth_provider_open_id_unique_constraint.sql")
	if err != nil {
		t.Fatalf("read user oauth unique migration: %v", err)
	}

	text := string(content)
	requiredSnippets := []string{
		"duplicate_user_oauth_provider_open_id",
		"SIGNAL SQLSTATE",
		"information_schema.STATISTICS",
		"idx_provider_openid",
		"uk_user_oauth_provider_open_id",
		"UNIQUE KEY `uk_user_oauth_provider_open_id` (`provider`, `open_id`)",
	}
	for _, snippet := range requiredSnippets {
		if !strings.Contains(text, snippet) {
			t.Fatalf("expected user oauth unique migration to contain %q", snippet)
		}
	}
}

func TestMemberGrowthMigrationCreatesProfileAndLogTables(t *testing.T) {
	content, err := os.ReadFile("20260411110000_add_member_growth_tables.sql")
	if err != nil {
		t.Fatalf("read member growth migration: %v", err)
	}

	text := string(content)
	requiredSnippets := []string{
		"member_growth_profiles",
		"member_growth_logs",
		"`growth_points`",
		"`growth_level`",
		"`today_growth_count`",
		"`today_growth_date`",
		"`match_id`",
		"`source`",
		"uniq_member_growth_log",
	}

	for _, snippet := range requiredSnippets {
		if !strings.Contains(text, snippet) {
			t.Fatalf("expected member growth migration to contain %q", snippet)
		}
	}
}

func TestMemberRankingRightsMigrationUpdatesAchievementRewardScores(t *testing.T) {
	content, err := os.ReadFile("20260412193000_update_member_ranking_rights_achievement_scores.sql")
	if err != nil {
		t.Fatalf("read member ranking rights migration: %v", err)
	}

	text := string(content)
	requiredSnippets := []string{
		"achievement_reward_config",
		"'break_50'",
		"'golden_break'",
		"'break_and_run'",
		"'run_out'",
		"'break_100'",
		"'nine_on_break'",
		"'break_147'",
		"8",
		"4",
		"6",
		"16",
		"30",
	}

	for _, snippet := range requiredSnippets {
		if !strings.Contains(text, snippet) {
			t.Fatalf("expected member ranking rights migration to contain %q", snippet)
		}
	}
}

func TestAdminMemberRightsConfigMigrationCreatesConfigTable(t *testing.T) {
	content, err := os.ReadFile("20260413103000_add_member_rights_config_table.sql")
	if err != nil {
		t.Fatalf("read admin member rights config migration: %v", err)
	}

	text := string(content)
	requiredSnippets := []string{
		"member_rights_configs",
		"`config_key`",
		"`growth_rules_json`",
		"`ranking_rights_rules_json`",
		"`updated_by`",
		"uniq_member_rights_configs_key",
	}

	for _, snippet := range requiredSnippets {
		if !strings.Contains(text, snippet) {
			t.Fatalf("expected admin member rights config migration to contain %q", snippet)
		}
	}
}

func TestReputationMigrationCreatesConfigProfileAndLogTables(t *testing.T) {
	content, err := os.ReadFile("20260413160000_add_reputation_tables.sql")
	if err != nil {
		t.Fatalf("read reputation migration: %v", err)
	}

	text := string(content)
	requiredSnippets := []string{
		"CREATE TABLE IF NOT EXISTS `reputation_configs`",
		"CREATE TABLE IF NOT EXISTS `user_reputation_profiles`",
		"CREATE TABLE IF NOT EXISTS `user_reputation_logs`",
		"`base_rules_json` JSON NOT NULL",
		"`recovery_rules_json` JSON NOT NULL",
		"`detection_rules_json` JSON NOT NULL",
		"`ban_until` DATETIME DEFAULT NULL",
		"`match_id` BIGINT DEFAULT NULL COMMENT '对局ID，非对局变更为NULL'",
		"UNIQUE KEY `uniq_user_match_change_type_reason_code` (`user_id`, `match_id`, `change_type`, `reason_code`)",
		"DROP TABLE IF EXISTS `user_reputation_logs`",
		"DROP TABLE IF EXISTS `user_reputation_profiles`",
		"DROP TABLE IF EXISTS `reputation_configs`",
	}

	for _, snippet := range requiredSnippets {
		if !strings.Contains(text, snippet) {
			t.Fatalf("expected reputation migration to contain %q", snippet)
		}
	}

	if strings.Contains(text, "`reputation_score` INT NOT NULL DEFAULT 100") {
		t.Fatal("reputation profile schema should not hardcode a default reputation score")
	}
}

func TestLlmConfigsMigrationCreatesConfigTableWithoutCharsetOverride(t *testing.T) {
	content, err := os.ReadFile("20261016100000_create_llm_configs.sql")
	if err != nil {
		t.Fatalf("read llm configs migration: %v", err)
	}

	text := string(content)
	requiredSnippets := []string{
		"-- +goose Up",
		"-- +goose Down",
		"CREATE TABLE IF NOT EXISTS `llm_configs`",
		"`config_key` VARCHAR(64) NOT NULL",
		"`api_format` VARCHAR(32) NOT NULL",
		"`endpoint_url` VARCHAR(512) NOT NULL",
		"`api_key` VARCHAR(512) NOT NULL",
		"`model` VARCHAR(128) NOT NULL",
		"`max_tokens` INT NOT NULL",
		"`updated_by`",
		"UNIQUE KEY `uniq_llm_configs_key` (`config_key`)",
		"DROP TABLE IF EXISTS `llm_configs`",
	}
	for _, snippet := range requiredSnippets {
		if !strings.Contains(text, snippet) {
			t.Fatalf("expected llm configs migration to contain %q", snippet)
		}
	}

	upper := strings.ToUpper(text)
	for _, forbidden := range []string{"CHARSET", "CHARACTER SET", "COLLATE"} {
		if strings.Contains(upper, forbidden) {
			t.Fatalf("llm configs migration must not specify %s, keep the database default", forbidden)
		}
	}
}

func TestAchievementTitleClosedLoopMigrationContainsClosedLoopSchema(t *testing.T) {
	content, err := os.ReadFile("20260423110000_achievement_title_closed_loop.sql")
	if err != nil {
		t.Fatalf("read achievement title closed loop migration: %v", err)
	}

	text := string(content)
	requiredSnippets := []string{
		"match_achievements",
		"`actor`",
		"uk_match_actor_achievement",
		"`match_id`, `actor`, `achievement_type`",
		"`game_type`",
		"`metric_key`",
		"`progress_mode`",
		"DEFAULT ''sum''",
		"`reward_title_key`",
		"`reward_title_name`",
		"`sort`",
		"`status`",
		"`updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP",
		"`reward_granted`",
		"`reward_granted_at`",
		"`user_achievements` ADD COLUMN `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP",
		"`title_key`",
		"`source_type`",
		"`source_ref_id`",
		"`source_ref_id` BIGINT UNSIGNED NOT NULL DEFAULT 0",
		"`source_ref_name`",
		"`granted_by_achievement_id`",
		"`equipped_at`",
		"`granted_at`",
		"uk_user_title_source",
		"`user_id`, `title_key`, `source_type`, `source_ref_id`",
		"CREATE TABLE IF NOT EXISTS `achievement_progress_events`",
		"`source_id`",
		"`metric_value`",
		"uk_user_source_metric",
		"`user_id`, `source_type`, `source_id`, `metric_key`",
	}

	for _, snippet := range requiredSnippets {
		if !strings.Contains(text, snippet) {
			t.Fatalf("expected achievement title closed loop migration to contain %q", snippet)
		}
	}

	if strings.Contains(text, "`source_ref_id` BIGINT UNSIGNED DEFAULT NULL") {
		t.Fatal("user_titles.source_ref_id should not stay nullable, otherwise uk_user_title_source cannot deduplicate rows")
	}
}

func TestSeedMinimumAchievementsMigrationContainsClosedLoopDefinitions(t *testing.T) {
	content, err := os.ReadFile("20260423113000_seed_minimum_achievements.sql")
	if err != nil {
		t.Fatalf("read seed minimum achievements migration: %v", err)
	}

	text := string(content)
	requiredSnippets := []string{
		"match_10",
		"wins_100",
		"streak_10",
		"break_147_1",
		"tournament_champion_1",
		"matches_total",
		"wins_total",
		"max_win_streak",
		"break_147_total",
		"tournament_champion_total",
		"ON DUPLICATE KEY UPDATE",
	}

	for _, snippet := range requiredSnippets {
		if !strings.Contains(text, snippet) {
			t.Fatalf("expected seed minimum achievements migration to contain %q", snippet)
		}
	}
}

func TestSnookerRulesV2MigrationUsesCompatibleConditionalColumns(t *testing.T) {
	content, err := os.ReadFile("20260730120000_add_snooker_rules_v2.sql")
	if err != nil {
		t.Fatalf("read snooker rules migration: %v", err)
	}

	text := string(content)
	for _, snippet := range []string{
		"-- +goose Up",
		"-- +goose Down",
		"`snooker_rules_version`",
		"`best_of_frames`",
		"`starting_actor`",
		"information_schema.COLUMNS",
		"PREPARE stmt FROM @ddl",
	} {
		if !strings.Contains(text, snippet) {
			t.Fatalf("expected snooker rules migration to contain %q", snippet)
		}
	}
	if strings.Contains(text, "ADD COLUMN IF NOT EXISTS") || strings.Contains(text, "DROP COLUMN IF EXISTS") {
		t.Fatal("snooker rules migration must keep MySQL-compatible information_schema guards")
	}
}

func TestContinuousSeasonLifecycleMigrationProtectsUniqueStartDates(t *testing.T) {
	content, err := os.ReadFile("20260810143000_add_continuous_season_lifecycle_indexes.sql")
	if err != nil {
		t.Fatalf("read continuous season lifecycle migration: %v", err)
	}

	text := string(content)
	for _, snippet := range []string{
		"-- +goose Up",
		"-- +goose Down",
		"information_schema.STATISTICS",
		"duplicate season start dates",
		"duplicate_season_start_dates_must_be_resolved",
		"uk_seasons_start_date",
		"`start_date`",
		"idx_seasons_window",
	} {
		if !strings.Contains(text, snippet) {
			t.Fatalf("expected continuous season lifecycle migration to contain %q", snippet)
		}
	}

	downIndex := strings.Index(text, "-- +goose Down")
	if downIndex < 0 {
		t.Fatal("expected goose down block")
	}
	downBlock := text[downIndex:]
	if strings.Contains(downBlock, "DELETE FROM `seasons`") || strings.Contains(downBlock, "DROP TABLE") {
		t.Fatal("continuous season lifecycle down migration must preserve season and user assets")
	}
}

func TestHonorWallSeasonAchievementsMigrationContainsRequiredSchema(t *testing.T) {
	content, err := os.ReadFile("20260723100000_add_honor_wall_season_achievements.sql")
	if err != nil {
		t.Fatalf("read honor wall season achievements migration: %v", err)
	}

	text := string(content)
	requiredSnippets := []string{
		"achievement_progress_events",
		"`occurred_at`",
		"idx_achievement_progress_events_season_scope",
		"user_achievements",
		"`unlocked_source_type`",
		"`unlocked_source_id`",
		"matches",
		"`achievement_synced_at`",
		"notifications",
		"`dedupe_key`",
		"uk_notifications_user_type_dedupe",
		"CREATE TABLE IF NOT EXISTS `season_challenge_snapshots`",
		"uk_season_challenge_snapshot",
		"idx_season_challenge_snapshots_user_season",
		"CREATE TABLE IF NOT EXISTS `season_settlements`",
		"uk_season_settlements_season",
		"idx_season_settlements_status",
		"information_schema.COLUMNS",
		"UPDATE `achievement_progress_events`",
		"`occurred_at` = `created_at`",
	}

	for _, snippet := range requiredSnippets {
		if !strings.Contains(text, snippet) {
			t.Fatalf("expected honor wall season achievements migration to contain %q", snippet)
		}
	}
}

func TestRebalanceRankedRatingMigrationIsGuardedAndKeepsDefaultCharset(t *testing.T) {
	content, err := os.ReadFile("20261019120000_rebalance_ranked_rating.sql")
	if err != nil {
		t.Fatalf("read rebalance ranked rating migration: %v", err)
	}

	text := string(content)
	upIndex := strings.Index(text, "-- +goose Up")
	downIndex := strings.Index(text, "-- +goose Down")
	if upIndex < 0 || downIndex < upIndex {
		t.Fatal("expected goose up and down blocks")
	}
	up, down := text[upIndex:downIndex], text[downIndex:]
	for _, snippet := range []string{
		"COLUMN_NAME = 'rating_version'",
		"ADD COLUMN `rating_version` TINYINT NOT NULL DEFAULT 1",
		"ADD COLUMN `rated_matches` INT NOT NULL DEFAULT 0",
		"ADD KEY `idx_user_ranking_rating_version` (`rating_version`, `id`)",
		"CREATE TABLE IF NOT EXISTS `rank_rating_seeds`",
		"UNIQUE KEY `uk_rank_rating_seed_user_game` (`user_id`, `game_type`)",
		"ADD COLUMN `distinct_opponents` INT NOT NULL DEFAULT 0",
		"ADD COLUMN `qualified` TINYINT NOT NULL DEFAULT 0",
		"ADD KEY `idx_season_game_qualified_rank` (`season_id`, `game_type`, `qualified`, `end_rank_score`, `wins`, `id`)",
		"DROP INDEX `idx_season_game_rank`",
		"ALTER COLUMN `rank_reset_ratio` SET DEFAULT 1.00",
	} {
		if !strings.Contains(up, snippet) {
			t.Fatalf("expected up migration to contain %q", snippet)
		}
	}
	for _, snippet := range []string{
		"ADD KEY `idx_season_game_rank` (`season_id`, `game_type`, `end_rank_score`, `wins`, `id`)",
		"DROP INDEX `idx_season_game_qualified_rank`",
		"DROP TABLE IF EXISTS `rank_rating_seeds`",
		"DROP COLUMN `rating_version`",
	} {
		if !strings.Contains(down, snippet) {
			t.Fatalf("expected down migration to contain %q", snippet)
		}
	}
	if strings.Contains(up, "ADD COLUMN IF NOT EXISTS") || strings.Contains(down, "DROP COLUMN IF EXISTS") {
		t.Fatal("MySQL column changes must be guarded through information_schema")
	}

	upper := strings.ToUpper(text)
	for _, forbidden := range []string{"CHARSET", "CHARACTER SET", "COLLATE"} {
		if strings.Contains(upper, forbidden) {
			t.Fatalf("rebalance ranked rating migration must not specify %s, keep the database default", forbidden)
		}
	}
}

func TestAddGearTablesMigrationCreatesTablesWithoutCharsetOverride(t *testing.T) {
	content, err := os.ReadFile("20261025115843_add_gear_tables.sql")
	if err != nil {
		t.Fatalf("read gear tables migration: %v", err)
	}

	text := string(content)
	upBlock, downBlock, found := strings.Cut(text, "-- +goose Down")
	if !found {
		t.Fatal("expected gear tables migration to contain a goose Down block")
	}
	requiredUpSnippets := []string{
		"-- +goose Up",
		"CREATE TABLE IF NOT EXISTS `gear_brands`",
		"UNIQUE KEY `uniq_gear_brands_name` (`name`)",
		"CREATE TABLE IF NOT EXISTS `gear_products`",
		"`category` VARCHAR(16) NOT NULL",
		"`tip_diameter_mm` DECIMAL(5,2) NOT NULL DEFAULT 0",
		"UNIQUE KEY `uniq_gear_products_identity` (`category`, `brand_id`, `name`)",
		"KEY `idx_gear_products_list` (`category`, `status`, `brand_id`, `sort`, `id`)",
		"CREATE TABLE IF NOT EXISTS `user_gear_items`",
		"`custom_key` VARCHAR(255) NOT NULL DEFAULT ''",
		"KEY `idx_user_gear_items_user_status` (`user_id`, `status`, `id`)",
		"KEY `idx_user_gear_items_pending` (`product_id`, `custom_key`)",
		"CREATE TABLE IF NOT EXISTS `user_gear_defaults`",
		"UNIQUE KEY `uniq_user_gear_defaults` (`user_id`, `game_type`, `slot`)",
		"CREATE TABLE IF NOT EXISTS `match_gear_snapshots`",
		"UNIQUE KEY `uniq_match_gear_snapshots` (`match_id`, `user_id`)",
		"KEY `idx_match_gear_snapshots_user` (`user_id`, `match_id`)",
		"INSERT IGNORE INTO `gear_products`",
		"('cue', 0, '球房公杆', 1, 0, 1)",
		"('chalk', 0, '球房巧克', 1, 0, 1)",
	}
	for _, snippet := range requiredUpSnippets {
		if !strings.Contains(upBlock, snippet) {
			t.Fatalf("expected gear tables migration Up block to contain %q", snippet)
		}
	}
	for _, table := range []string{"gear_brands", "gear_products", "user_gear_items", "user_gear_defaults", "match_gear_snapshots"} {
		if !strings.Contains(downBlock, "DROP TABLE IF EXISTS `"+table+"`") {
			t.Fatalf("expected gear tables migration Down block to drop %s", table)
		}
	}

	upper := strings.ToUpper(text)
	for _, forbidden := range []string{"CHARSET", "CHARACTER SET", "COLLATE"} {
		if strings.Contains(upper, forbidden) {
			t.Fatalf("gear tables migration must not specify %s, keep the database default", forbidden)
		}
	}
}

func TestVenueCheckinsRecentIndexMigrationGuardsIndexWithoutCharsetOverride(t *testing.T) {
	content, err := os.ReadFile("20261214150000_add_venue_checkins_recent_index.sql")
	if err != nil {
		t.Fatalf("read venue checkins index migration: %v", err)
	}

	text := string(content)
	upBlock, downBlock, found := strings.Cut(text, "-- +goose Down")
	if !found {
		t.Fatal("expected venue checkins index migration to contain a goose Down block")
	}
	for _, snippet := range []string{
		"-- +goose Up",
		"information_schema.STATISTICS",
		"idx_venue_checkins_venue_created_id",
		"ADD KEY `idx_venue_checkins_venue_created_id` (`venue_id`, `created_at`, `id`)",
	} {
		if !strings.Contains(upBlock, snippet) {
			t.Fatalf("expected up block to contain %q", snippet)
		}
	}
	for _, snippet := range []string{
		"information_schema.STATISTICS",
		"idx_venue_checkins_venue_created_id",
		"DROP INDEX `idx_venue_checkins_venue_created_id`",
	} {
		if !strings.Contains(downBlock, snippet) {
			t.Fatalf("expected down block to contain %q", snippet)
		}
	}

	upper := strings.ToUpper(text)
	for _, forbidden := range []string{"CHARSET", "CHARACTER SET", "COLLATE"} {
		if strings.Contains(upper, forbidden) {
			t.Fatalf("venue checkins index migration must not specify %s, keep the database default", forbidden)
		}
	}
}

func TestVenueCheckinsOnSiteMigrationGuardsColumn(t *testing.T) {
	content, err := os.ReadFile("20261229180000_add_venue_checkins_on_site.sql")
	if err != nil {
		t.Fatalf("read venue checkins on_site migration: %v", err)
	}

	upBlock, downBlock, found := strings.Cut(string(content), "-- +goose Down")
	if !found {
		t.Fatal("expected on_site migration to contain a goose Down block")
	}
	for _, snippet := range []string{"-- +goose Up", "information_schema.COLUMNS", "ADD COLUMN `on_site` TINYINT(1) NOT NULL DEFAULT 0"} {
		if !strings.Contains(upBlock, snippet) {
			t.Fatalf("expected up block to contain %q", snippet)
		}
	}
	for _, snippet := range []string{"information_schema.COLUMNS", "DROP COLUMN `on_site`"} {
		if !strings.Contains(downBlock, snippet) {
			t.Fatalf("expected down block to contain %q", snippet)
		}
	}
}

func TestVenueListAndCheckinIndexesMigrationGuardsIndexesWithoutCharsetOverride(t *testing.T) {
	content, err := os.ReadFile("20270102120000_add_venue_list_and_checkin_indexes.sql")
	if err != nil {
		t.Fatalf("read venue list index migration: %v", err)
	}

	text := string(content)
	upBlock, downBlock, found := strings.Cut(text, "-- +goose Down")
	if !found {
		t.Fatal("expected venue list index migration to contain a goose Down block")
	}
	for _, snippet := range []string{
		"-- +goose Up",
		"information_schema.STATISTICS",
		"ADD KEY `idx_venues_public_list` (`status`, `geo_status`, `duplicate_of_venue_id`, `id`)",
		"ADD KEY `idx_venues_city_list` (`city`, `status`, `geo_status`, `duplicate_of_venue_id`, `id`)",
		"ADD KEY `idx_venue_checkins_user_created_id` (`user_id`, `created_at`, `id`)",
	} {
		if !strings.Contains(upBlock, snippet) {
			t.Fatalf("expected up block to contain %q", snippet)
		}
	}
	for _, snippet := range []string{
		"DROP INDEX `idx_venues_public_list`",
		"DROP INDEX `idx_venues_city_list`",
		"DROP INDEX `idx_venue_checkins_user_created_id`",
	} {
		if !strings.Contains(downBlock, snippet) {
			t.Fatalf("expected down block to contain %q", snippet)
		}
	}

	upper := strings.ToUpper(text)
	for _, forbidden := range []string{"CHARSET", "CHARACTER SET", "COLLATE"} {
		if strings.Contains(upper, forbidden) {
			t.Fatalf("venue list index migration must not specify %s, keep the database default", forbidden)
		}
	}
}

func TestVenueAdminListIndexMigrationGuardsIndexWithoutCharsetOverride(t *testing.T) {
	content, err := os.ReadFile("20270102140000_add_venue_admin_list_index.sql")
	if err != nil {
		t.Fatalf("read venue admin list index migration: %v", err)
	}

	text := string(content)
	upBlock, downBlock, found := strings.Cut(text, "-- +goose Down")
	if !found {
		t.Fatal("expected venue admin list index migration to contain a goose Down block")
	}
	for _, snippet := range []string{
		"-- +goose Up",
		"information_schema.STATISTICS",
		"ADD KEY `idx_venues_admin_list` (`status`, `duplicate_of_venue_id`, `id`)",
	} {
		if !strings.Contains(upBlock, snippet) {
			t.Fatalf("expected up block to contain %q", snippet)
		}
	}
	if !strings.Contains(downBlock, "DROP INDEX `idx_venues_admin_list`") {
		t.Fatal("expected down block to drop idx_venues_admin_list")
	}

	upper := strings.ToUpper(text)
	for _, forbidden := range []string{"CHARSET", "CHARACTER SET", "COLLATE"} {
		if strings.Contains(upper, forbidden) {
			t.Fatalf("venue admin list index migration must not specify %s, keep the database default", forbidden)
		}
	}
}

func TestFeedbackTicketTargetFieldsMigrationIsGuardedAndKeepsDefaultCharset(t *testing.T) {
	content, err := os.ReadFile("20270102160000_add_feedback_ticket_target_fields.sql")
	if err != nil {
		t.Fatalf("read feedback ticket target fields migration: %v", err)
	}

	text := string(content)
	upBlock, downBlock, found := strings.Cut(text, "-- +goose Down")
	if !found {
		t.Fatal("expected feedback ticket target fields migration to contain a goose Down block")
	}
	for _, snippet := range []string{
		"-- +goose Up",
		"information_schema.COLUMNS",
		"information_schema.STATISTICS",
		"ADD COLUMN `target_type` VARCHAR(32) NOT NULL DEFAULT ''",
		"ADD COLUMN `target_id` BIGINT NOT NULL DEFAULT 0",
		"ADD KEY `idx_feedback_target` (`target_type`, `target_id`)",
	} {
		if !strings.Contains(upBlock, snippet) {
			t.Fatalf("expected up block to contain %q", snippet)
		}
	}
	for _, snippet := range []string{
		"information_schema.STATISTICS",
		"information_schema.COLUMNS",
		"DROP INDEX `idx_feedback_target`",
		"DROP COLUMN `target_id`",
		"DROP COLUMN `target_type`",
	} {
		if !strings.Contains(downBlock, snippet) {
			t.Fatalf("expected down block to contain %q", snippet)
		}
	}
	if strings.Contains(upBlock, "ADD COLUMN IF NOT EXISTS") || strings.Contains(downBlock, "DROP COLUMN IF EXISTS") {
		t.Fatal("MySQL column changes must be guarded through information_schema")
	}

	upper := strings.ToUpper(text)
	for _, forbidden := range []string{"CHARSET", "CHARACTER SET", "COLLATE"} {
		if strings.Contains(upper, forbidden) {
			t.Fatalf("feedback ticket target fields migration must not specify %s, keep the database default", forbidden)
		}
	}
}
