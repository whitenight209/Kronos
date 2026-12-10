package com.chpark.kronos;

import android.app.KeyguardManager;
import android.content.*;
import android.content.res.Configuration;
import android.net.*;
import android.os.*;
import android.provider.Settings;
import org.json.*;
import java.util.*;

final class Conditions {
    static final List<String> states=Arrays.asList("power","power_save_mode","device_idle","display_state",
            "dark_mode","display_orientation","airplane_mode","user_active","wifi_connect","mobile_connect","vpn_connect","ethernet_connect");
    static final List<String> labels=Arrays.asList("충전 중","절전 모드","기기 유휴 모드","화면 켜짐",
            "다크 모드","가로 방향","비행기 모드","화면 잠금 해제됨","Wi-Fi 연결","셀룰러 연결","VPN 연결","이더넷 연결");
    static Set<String> current(Context c) {
        Set<String> result=new HashSet<>();
        Intent battery=c.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if(battery!=null && battery.getIntExtra(BatteryManager.EXTRA_PLUGGED,0)!=0) result.add("power");
        PowerManager pm=c.getSystemService(PowerManager.class);
        if(pm.isPowerSaveMode()) result.add("power_save_mode");
        if(pm.isDeviceIdleMode()) result.add("device_idle");
        if(pm.isInteractive()) result.add("display_state");
        if(!c.getSystemService(KeyguardManager.class).isKeyguardLocked() && pm.isInteractive()) result.add("user_active");
        Configuration config=c.getResources().getConfiguration();
        if((config.uiMode & Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES) result.add("dark_mode");
        if(config.orientation==Configuration.ORIENTATION_LANDSCAPE) result.add("display_orientation");
        if(Settings.Global.getInt(c.getContentResolver(),Settings.Global.AIRPLANE_MODE_ON,0)!=0) result.add("airplane_mode");
        ConnectivityManager cm=c.getSystemService(ConnectivityManager.class);
        NetworkCapabilities net=cm.getNetworkCapabilities(cm.getActiveNetwork());
        if(net!=null) {
            if(net.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) result.add("wifi_connect");
            if(net.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) result.add("mobile_connect");
            if(net.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) result.add("vpn_connect");
            if(net.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) result.add("ethernet_connect");
        }
        return result;
    }
}
