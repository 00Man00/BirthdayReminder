CREATE TABLE `email_test_log` (
	`user_id` text PRIMARY KEY NOT NULL,
	`last_sent_at` text NOT NULL,
	FOREIGN KEY (`user_id`) REFERENCES `user_settings`(`user_id`) ON UPDATE no action ON DELETE cascade
);
