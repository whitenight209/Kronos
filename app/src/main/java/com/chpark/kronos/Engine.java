package com.chpark.kronos;

import android.app.*;
import android.content.*;
import android.os.*;
import android.widget.Toast;
import org.json.*;
import java.time.*;
import java.util.*;
import java.util.regex.*;

final class Engine {
    final Context ctx;
    final SharedPreferences db;
    static final String[] actions={"notification","cancel_notification","flash","vibrate","set_variable","clear_variable","inc_variable","dec_variable","stop","if","else","end_if","open_link","send_intent"};
    static final Pattern variable=Pattern.compile("%([A-Za-z][A-Za-z0-9_]*)");
    Engine(Context c) { ctx=c.getApplicationContext(); db=ctx.getSharedPreferences("automation",0); }
    JSONObject get(String key) {
        try { return new JSONObject(db.getString(key,"{}")); }
        catch(JSONException ex) { throw new IllegalStateException(ex); }
    }
    List<String> keys(String prefix) {
        List<String> keys=new ArrayList<>();
        for(String key:db.getAll().keySet()) if(key.startsWith(prefix)) keys.add(key);
        keys.sort(Comparator.comparing(key -> get(key).optString("name")));
        return keys;
    }
    void log(String msg) {
        String old=db.getString("history","");
        String[] entries=old.split("\n",100);
        StringBuilder out=new StringBuilder(LocalDateTime.now().withNano(0)+"  "+msg.replace('\n',' ')+"\n");
        for(int i=0;i<Math.min(99,entries.length);i++) if(!entries[i].isEmpty()) out.append(entries[i]).append('\n');
        db.edit().putString("history",out.toString()).apply();
    }
    static boolean matches(JSONObject rule, LocalDateTime now, Set<String> states) {
        int minute=now.getHour()*60+now.getMinute();
        int start=rule.optInt("start"), end=rule.optInt("end");
        boolean overnight=start>end;
        if(start!=end && !(overnight ? minute>=start || minute<end : minute>=start && minute<end)) return false;
        LocalDate day=now.toLocalDate();
        if(overnight && minute<end) day=day.minusDays(1);
        JSONArray required=rule.optJSONArray("states");
        if(required!=null) for(int i=0;i<required.length();i++) if(!states.contains(required.optString(i))) return false;
        return !rule.optBoolean("weekday") || day.getDayOfWeek().getValue()<=5;
    }
    void evaluate(LocalDateTime now, Set<String> states, String event) {
        for(String key:keys("profile:")) {
            JSONObject rule=get(key);
            if(!rule.optBoolean("enabled")) continue;
            boolean match=matches(rule,now,states);
            String trigger=rule.optString("event");
            if(!trigger.isEmpty()) {
                if(match && trigger.equals(event)) run(rule.optString("entry"),rule.optString("name")+" · "+event);
                continue;
            }
            String flag="active:"+key;
            if(match==db.getBoolean(flag,false)) continue;
            db.edit().putBoolean(flag,match).apply();
            String task=rule.optString(match?"entry":"exit");
            if(!task.isEmpty()) run(task,rule.optString("name")+(match?" · 조건 성립":" · 조건 해제"));
        }
    }
    String expand(String input) {
        Matcher m=variable.matcher(input);
        StringBuffer out=new StringBuffer();
        while(m.find()) m.appendReplacement(out,Matcher.quoteReplacement(db.getString("var:"+m.group(1),m.group())));
        return m.appendTail(out).toString();
    }
    static void validate(String line) {
        String[] parts=line.trim().split("\\s+",2);
        if(!Arrays.asList(actions).contains(parts[0])) throw new IllegalArgumentException("지원하지 않는 액션: "+parts[0]);
        String value=parts.length==2?parts[1]:"";
        switch(parts[0]) {
            case "inc_variable": case "dec_variable":
                if(!value.matches("[A-Za-z][A-Za-z0-9_]* -?[0-9]{1,9}")) throw new IllegalArgumentException("변수 이름과 정수를 입력하세요.");
                break;
            case "if": case "set_variable": if(!value.matches("[A-Za-z][A-Za-z0-9_]*=.+")) throw new IllegalArgumentException("이름=값 형식으로 입력하세요."); break;
            case "clear_variable": if(!value.matches("[A-Za-z][A-Za-z0-9_]*")) throw new IllegalArgumentException("변수 이름을 입력하세요."); break;
            case "vibrate": if(!value.matches("[0-9]{1,5}") || Integer.parseInt(value)<1 || Integer.parseInt(value)>10000) throw new IllegalArgumentException("진동은 1~10000ms입니다."); break;
            case "send_intent": new IntentAction(value).build(java.util.function.UnaryOperator.identity()); break;
            case "open_link":
                String scheme=android.net.Uri.parse(value).getScheme();
                if(!Arrays.asList("https","geo","nmap","kakaomap").contains(scheme))
                    throw new IllegalArgumentException("https, geo, nmap, kakaomap 주소를 입력하세요.");
                break;
            case "notification": case "flash": if(value.trim().isEmpty()) throw new IllegalArgumentException("메시지를 입력하세요.");
        }
    }
    static void validateScript(String script) {
        Deque<Boolean> sawElse = new ArrayDeque<>();
        for (String line : script.split("\n")) {
            validate(line);
            String op = line.trim().split("\\s+",2)[0];
            switch (op) {
                case "if": sawElse.push(false); break;
                case "else":
                    if (sawElse.isEmpty() || sawElse.pop()) throw new IllegalArgumentException("조건마다 '그 외'는 한 번만 사용할 수 있어요.");
                    sawElse.push(true);
                    break;
                case "end_if":
                    if (sawElse.isEmpty()) throw new IllegalArgumentException("종료할 조건이 없어요.");
                    sawElse.pop();
            }
        }
        if (!sawElse.isEmpty()) throw new IllegalArgumentException("조건 끝에 '조건 종료'를 추가하세요.");
    }
    void run(String key,String reason) {
        run(key,reason,null);
    }
    void run(String key,String reason,Activity foreground) {
        JSONObject task=get(key);
        if(!task.has("steps")) { log(reason+" · 태스크 없음"); return; }
        NotificationManager nm=ctx.getSystemService(NotificationManager.class);
        try { validateScript(task.optString("steps")); }
        catch (IllegalArgumentException error) { log(reason+" · "+error.getMessage()); return; }
        Deque<Boolean> parents = new ArrayDeque<>();
        boolean active = true;
        for(String line:task.optString("steps").split("\n")) {
            try {
                String[] parts=line.trim().split("\\s+",2);
                String raw=parts.length==2?parts[1]:"";
                switch (parts[0]) {
                    case "if":
                        parents.push(active);
                        int split = raw.indexOf('=');
                        active = active && expand(raw.substring(split+1)).equals(db.getString("var:"+raw.substring(0,split),null));
                        continue;
                    case "else": active = parents.element() && !active; continue;
                    case "end_if": active = parents.pop(); continue;
                }
                if (!active) continue;
                switch(parts[0]) {
                    case "send_intent": new IntentAction(raw).send(this,foreground,key,task.optString("name")); break;
                    case "open_link":
                        Intent open=new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(expand(raw)))
                                .addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        if(foreground!=null) foreground.startActivity(open);
                        else {
                            nm.createNotificationChannel(new NotificationChannel("links","링크 열기",NotificationManager.IMPORTANCE_DEFAULT));
                            if(!nm.areNotificationsEnabled() || nm.getNotificationChannel("links").getImportance()==0)
                                throw new IllegalStateException("링크 알림이 꺼져 있습니다");
                            if (open.resolveActivity(ctx.getPackageManager()) == null)
                                throw new IllegalStateException("링크를 열 앱이 없습니다");
                            open.setComponent(open.resolveActivity(ctx.getPackageManager()));
                            PendingIntent launch=PendingIntent.getActivity(ctx,0,open,PendingIntent.FLAG_IMMUTABLE);
                            nm.notify(key,3,new Notification.Builder(ctx,"links").setSmallIcon(android.R.drawable.ic_dialog_info)
                                    .setContentTitle(task.optString("name")).setContentText("눌러서 링크 열기")
                                    .setContentIntent(launch).setAutoCancel(true).build());
                        }
                        break;
                    case "notification":
                        nm.createNotificationChannel(new NotificationChannel("actions","자동화 알림",NotificationManager.IMPORTANCE_DEFAULT));
                        if(!nm.areNotificationsEnabled() || nm.getNotificationChannel("actions").getImportance()==0) throw new IllegalStateException("알림이 꺼져 있습니다");
                        nm.notify(key,2,new Notification.Builder(ctx,"actions").setSmallIcon(android.R.drawable.ic_dialog_info)
                                .setContentTitle(task.optString("name")).setContentText(expand(raw)).build()); break;
                    case "cancel_notification": nm.cancel(key,2); break;
                    case "stop": log(reason+" · 태스크 중단"); return;
                    case "inc_variable": case "dec_variable":
                        String[] args=raw.split(" ");
                        long current=Long.parseLong(db.getString("var:"+args[0],"0"));
                        long delta=Long.parseLong(args[1]);
                        db.edit().putString("var:"+args[0],Long.toString(Math.addExact(current,parts[0].equals("inc_variable")?delta:-delta))).apply();
                        break;
                    case "flash": Toast.makeText(ctx,expand(raw),Toast.LENGTH_SHORT).show(); break;
                    case "vibrate": ctx.getSystemService(Vibrator.class).vibrate(VibrationEffect.createOneShot(Long.parseLong(raw),-1)); break;
                    case "set_variable":
                        int equal=raw.indexOf('=');
                        db.edit().putString("var:"+raw.substring(0,equal),expand(raw.substring(equal+1))).apply(); break;
                    case "clear_variable": db.edit().remove("var:"+raw).apply(); break;
                }
                log(reason+" → "+task.optString("name")+" · "+parts[0]);
            } catch(RuntimeException ex) { log(reason+" · 실행 실패 · "+ex.getMessage()); return; }
        }
    }
}
