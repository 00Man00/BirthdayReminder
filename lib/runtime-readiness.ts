export type ReminderRuntimeValues = {
  EMAIL_MODE?: string;
  RESEND_API_KEY?: string;
  RESEND_FROM_EMAIL?: string;
  CRON_SECRET?: string;
};

export type ReminderRuntimeReadiness = {
  emailDeliveryConfigured: boolean;
  reminderJobConfigured: boolean;
};

/**
 * Report only coarse readiness flags to the browser. Never expose the
 * underlying runtime values: they may contain provider and scheduler secrets.
 */
export function reminderRuntimeReadiness(
  runtime: ReminderRuntimeValues,
  nodeEnv = typeof process === "undefined" ? undefined : process.env.NODE_ENV,
): ReminderRuntimeReadiness {
  const emailMode = runtime.EMAIL_MODE?.trim().toLowerCase();
  const consoleEmailAvailable =
    emailMode === "console" &&
    (nodeEnv === "development" || nodeEnv === "test");
  const resendEmailAvailable =
    Boolean(runtime.RESEND_API_KEY?.trim()) &&
    Boolean(runtime.RESEND_FROM_EMAIL?.trim());

  return {
    emailDeliveryConfigured:
      emailMode === "console" ? consoleEmailAvailable : resendEmailAvailable,
    reminderJobConfigured: (runtime.CRON_SECRET?.trim().length ?? 0) >= 24,
  };
}
