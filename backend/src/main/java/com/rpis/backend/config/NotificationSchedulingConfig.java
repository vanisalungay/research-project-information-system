package com.rpis.backend.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Enables scheduling for the revision-deadline reminder, whose bean is conditional on
 * {@code rpis.notifications.deadline-reminders.enabled}.
 */
@Configuration
@EnableScheduling
public class NotificationSchedulingConfig {
}
