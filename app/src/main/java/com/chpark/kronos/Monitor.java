package com.chpark.kronos;

import android.app.*;
import android.content.*;
import android.os.*;
import java.time.LocalDateTime;

public class Monitor extends Service {
    Engine engine;
    private final BroadcastReceiver changes=new BroadcastReceiver() {
        @Override public void onReceive(Context c,Intent i) {
            String action=i.getAction();
            String event=switch(action) {
                case Intent.ACTION_SCREEN_ON -> "screen_on";
                case Intent.ACTION_USER_PRESENT -> "user_present";
                case Intent.ACTION_DATE_CHANGED -> "date_set";
                case Intent.ACTION_BATTERY_CHANGED -> isInitialStickyBroadcast() ? "" : "battery_changed";
                default -> "";
            };
            check(event);
        }
    };
    private void check(String event) {
        engine.evaluate(LocalDateTime.now(),Conditions.current(this),event);
    }
    @Override public void onCreate() {
        super.onCreate();
        engine=new Engine(this);
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("monitor","자동화 감시",NotificationManager.IMPORTANCE_LOW));
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE);
        startForeground(1,new Notification.Builder(this,"monitor").setSmallIcon(android.R.drawable.ic_popup_sync)
                .setContentTitle("Kronos 실행 중").setContentIntent(open).setOngoing(true).build());
        IntentFilter filter=new IntentFilter();
        for(String a:new String[]{Intent.ACTION_BATTERY_CHANGED,Intent.ACTION_DATE_CHANGED,Intent.ACTION_SCREEN_OFF,Intent.ACTION_CONFIGURATION_CHANGED,Intent.ACTION_AIRPLANE_MODE_CHANGED,PowerManager.ACTION_POWER_SAVE_MODE_CHANGED,PowerManager.ACTION_DEVICE_IDLE_MODE_CHANGED,android.net.ConnectivityManager.CONNECTIVITY_ACTION,Intent.ACTION_TIME_TICK,Intent.ACTION_TIME_CHANGED,Intent.ACTION_TIMEZONE_CHANGED,
                Intent.ACTION_POWER_CONNECTED,Intent.ACTION_POWER_DISCONNECTED,Intent.ACTION_SCREEN_ON,Intent.ACTION_USER_PRESENT}) filter.addAction(a);
        registerReceiver(changes,filter);
        check("monitor_start");
    }
    @Override public int onStartCommand(Intent i,int flags,int id) {
        if(!engine.db.getBoolean("monitor",false)) { stopSelf(); return START_NOT_STICKY; }
        check("");
        return START_STICKY;
    }
    @Override public void onDestroy() { unregisterReceiver(changes); super.onDestroy(); }
    @Override public IBinder onBind(Intent i) { return null; }
}
