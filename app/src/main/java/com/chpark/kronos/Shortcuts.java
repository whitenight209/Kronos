package com.chpark.kronos;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.drawable.Icon;
import android.widget.Toast;
import java.util.UUID;

final class Shortcuts {
    private static final String RUN = "com.chpark.kronos.RUN_SAVED_TASK";

    static void pin(Activity activity, Engine engine, String key) {
        ShortcutManager manager = activity.getSystemService(ShortcutManager.class);
        if (!manager.isRequestPinShortcutSupported()) {
            Toast.makeText(activity,"이 홈 화면은 바로가기 추가를 지원하지 않아요.",Toast.LENGTH_SHORT).show();
            return;
        }
        String token = engine.db.getString("shortcut:"+key,null);
        if (token == null) {
            token = UUID.randomUUID().toString();
            engine.db.edit().putString("shortcut:"+key,token).apply();
        }
        Intent launch = new Intent(activity,MainActivity.class).setAction(RUN)
                .putExtra("task",key).putExtra("token",token);
        ShortcutInfo shortcut = new ShortcutInfo.Builder(activity,key)
                .setShortLabel(engine.get(key).optString("name"))
                .setIcon(Icon.createWithResource(activity,R.mipmap.ic_launcher))
                .setIntent(launch).build();
        manager.requestPinShortcut(shortcut,null);
    }

    static boolean handle(Activity activity, Engine engine) {
        Intent intent = activity.getIntent();
        if (!RUN.equals(intent.getAction())) return false;
        String key = intent.getStringExtra("task");
        String token = intent.getStringExtra("token");
        if (key != null && key.startsWith("task:") && token != null &&
                token.equals(engine.db.getString("shortcut:"+key,null)) && engine.db.contains(key)) {
            engine.run(key,"바로가기",activity);
        }
        activity.finish();
        return true;
    }
}
