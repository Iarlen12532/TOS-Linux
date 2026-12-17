package br.tos.linux;

import android.app.*;
import android.content.Intent;
import android.os.IBinder;

public class KeepAlive extends Service {
  @Override public IBinder onBind(Intent i) { return null; }
  @Override public int onStartCommand(Intent i, int f, int s) {
    NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
    nm.createNotificationChannel(new NotificationChannel("tos", "TOS", NotificationManager.IMPORTANCE_LOW));
    startForeground(1, new Notification.Builder(this, "tos")
        .setContentTitle("TOS Linux rodando")
        .setSmallIcon(android.R.drawable.ic_menu_manage).build());
    return START_STICKY;
  }
}
