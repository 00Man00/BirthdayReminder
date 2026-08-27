CREATE TABLE `notification_log` (
	`id` text PRIMARY KEY NOT NULL,
	`user_id` text NOT NULL,
	`person_id` text NOT NULL,
	`occurrence_date` text NOT NULL,
	`lead_days` integer NOT NULL,
	`channel` text DEFAULT 'email' NOT NULL,
	`status` text DEFAULT 'pending' NOT NULL,
	`attempts` integer DEFAULT 0 NOT NULL,
	`provider_message_id` text,
	`last_error` text,
	`created_at` text DEFAULT CURRENT_TIMESTAMP NOT NULL,
	`updated_at` text DEFAULT CURRENT_TIMESTAMP NOT NULL,
	`sent_at` text,
	FOREIGN KEY (`user_id`) REFERENCES `user_settings`(`user_id`) ON UPDATE no action ON DELETE cascade,
	FOREIGN KEY (`person_id`) REFERENCES `people`(`id`) ON UPDATE no action ON DELETE cascade,
	CONSTRAINT "notification_status_check" CHECK("notification_log"."status" IN ('pending', 'processing', 'sent', 'failed')),
	CONSTRAINT "notification_attempts_check" CHECK("notification_log"."attempts" >= 0),
	CONSTRAINT "notification_lead_days_check" CHECK("notification_log"."lead_days" >= 0)
);
--> statement-breakpoint
CREATE UNIQUE INDEX `uniq_notification_occurrence_lead_channel` ON `notification_log` (`user_id`,`person_id`,`occurrence_date`,`lead_days`,`channel`);--> statement-breakpoint
CREATE INDEX `idx_notification_retry` ON `notification_log` (`status`,`attempts`,`updated_at`);--> statement-breakpoint
CREATE INDEX `idx_notification_user_created` ON `notification_log` (`user_id`,`created_at`);--> statement-breakpoint
CREATE TABLE `people` (
	`id` text PRIMARY KEY NOT NULL,
	`user_id` text NOT NULL,
	`name` text NOT NULL,
	`relationship` text NOT NULL,
	`calendar_type` text DEFAULT 'solar' NOT NULL,
	`month` integer NOT NULL,
	`day` integer NOT NULL,
	`birth_year` integer,
	`is_leap_month` integer DEFAULT false NOT NULL,
	`leap_month_policy` text DEFAULT 'leap_if_exists_else_regular' NOT NULL,
	`short_month_policy` text DEFAULT 'last_day' NOT NULL,
	`feb29_policy` text DEFAULT 'feb_28' NOT NULL,
	`reminder_days` text DEFAULT '[0]' NOT NULL,
	`notes` text DEFAULT '' NOT NULL,
	`active` integer DEFAULT true NOT NULL,
	`created_at` text DEFAULT CURRENT_TIMESTAMP NOT NULL,
	`updated_at` text DEFAULT CURRENT_TIMESTAMP NOT NULL,
	FOREIGN KEY (`user_id`) REFERENCES `user_settings`(`user_id`) ON UPDATE no action ON DELETE cascade,
	CONSTRAINT "people_calendar_type_check" CHECK("people"."calendar_type" IN ('solar', 'lunar')),
	CONSTRAINT "people_month_check" CHECK("people"."month" >= 1 AND "people"."month" <= 12),
	CONSTRAINT "people_day_check" CHECK("people"."day" >= 1 AND "people"."day" <= 31),
	CONSTRAINT "people_leap_month_policy_check" CHECK("people"."leap_month_policy" IN ('leap_if_exists_else_regular', 'regular_every_year', 'same_leap_month_only')),
	CONSTRAINT "people_short_month_policy_check" CHECK("people"."short_month_policy" IN ('last_day', 'next_month_first', 'skip_year')),
	CONSTRAINT "people_feb29_policy_check" CHECK("people"."feb29_policy" IN ('feb_28', 'mar_01', 'leap_years_only'))
);
--> statement-breakpoint
CREATE INDEX `idx_people_user_active` ON `people` (`user_id`,`active`);--> statement-breakpoint
CREATE INDEX `idx_people_user_name` ON `people` (`user_id`,`name`);--> statement-breakpoint
CREATE TABLE `user_settings` (
	`user_id` text PRIMARY KEY NOT NULL,
	`email` text NOT NULL,
	`display_name` text NOT NULL,
	`timezone` text DEFAULT 'Asia/Shanghai' NOT NULL,
	`reminder_hour` integer DEFAULT 9 NOT NULL,
	`enabled` integer DEFAULT true NOT NULL,
	`created_at` text DEFAULT CURRENT_TIMESTAMP NOT NULL,
	`updated_at` text DEFAULT CURRENT_TIMESTAMP NOT NULL,
	CONSTRAINT "user_settings_reminder_hour_check" CHECK("user_settings"."reminder_hour" >= 0 AND "user_settings"."reminder_hour" <= 23)
);
--> statement-breakpoint
CREATE INDEX `idx_user_settings_enabled` ON `user_settings` (`enabled`);