package dev.xgimitv.home

import android.service.notification.NotificationListenerService

/**
 * Exists only so that `MediaSessionManager.getActiveSessions` answers: Android grants that to a notification listener.
 * It overrides nothing, so no notification is read, stored or logged.
 */
class MediaAccessService : NotificationListenerService()
