package com.sstrickland.lyrics;

import android.service.notification.NotificationListenerService;

/**
 * Does nothing itself. Android only lets an app see other apps' media sessions (Spotify's song changes, see
 * SongWatch) when the user has given it "Notification access", which is granted to a listener like this one.
 * No notifications are read.
 */
public class SongListener extends NotificationListenerService { }
