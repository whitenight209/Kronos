package com.chpark.kronos;

import android.app.*;
import android.content.*;
import android.os.*;
import android.view.View;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.util.*;

public class MainActivity extends Activity {
    private Engine engine;
    private LinearLayout body;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        engine=new Engine(this);
        if(Shortcuts.handle(this,engine)) return;
        ScrollView scroll=new ScrollView(this);
        scroll.setOnApplyWindowInsetsListener((v,i)->{
            v.setPadding(i.getSystemWindowInsetLeft(),i.getSystemWindowInsetTop(),i.getSystemWindowInsetRight(),i.getSystemWindowInsetBottom());
            return i;
        });
        body=column();
        scroll.addView(body);
        setContentView(scroll);
        home();
    }
    private LinearLayout column() {
        LinearLayout layout=new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int padding=Math.round(16*getResources().getDisplayMetrics().density);
        layout.setPadding(padding,padding,padding,padding);
        return layout;
    }
    private void label(LinearLayout parent,String text) {
        TextView view=new TextView(this); view.setText(text); parent.addView(view);
    }
    private void button(LinearLayout parent,String title,Runnable onClick) {
        Button view=new Button(this); view.setText(title); view.setAllCaps(false);
        parent.addView(view); view.setOnClickListener(v->onClick.run());
    }
    private EditText input(LinearLayout parent,String hint,String value) {
        EditText view=new EditText(this); view.setHint(hint); view.setText(value); parent.addView(view); return view;
    }
    private Spinner select(LinearLayout parent,String title,List<String> values,int selected) {
        label(parent,title);
        Spinner view=new Spinner(this);
        view.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,values));
        view.setSelection(Math.max(0,selected)); parent.addView(view); return view;
    }
    private CheckBox check(LinearLayout parent,String text,boolean value) {
        CheckBox box=new CheckBox(this); box.setText(text); box.setChecked(value); parent.addView(box); return box;
    }
    private void home() {
        body.removeAllViews();
        boolean running=engine.db.getBoolean("monitor",false);
        button(body,running?"자동화 감시 중지":"자동화 감시 시작",()->{
            engine.db.edit().putBoolean("monitor",!running).apply();
            Intent intent=new Intent(this,Monitor.class);
            if(running) {
                stopService(intent);
                SharedPreferences.Editor edit=engine.db.edit();
                for(String key:engine.keys("profile:")) edit.remove("active:"+key);
                edit.apply();
            } else {
                if(Build.VERSION.SDK_INT>=33) requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},1);
                startForegroundService(intent);
            }
            home();
        });

        button(body,"실행 기록",()->new AlertDialog.Builder(this).setTitle("실행 기록").setMessage(engine.db.getString("history","기록 없음")).setPositiveButton("닫기",null).show());
        button(body,"태스크 추가",()->task(null));
        for(String key:engine.keys("task:")) button(body,engine.get(key).optString("name"),()->new AlertDialog.Builder(this)
                .setItems(new String[]{"지금 실행","편집","홈 화면 바로가기 추가","삭제"},(d,n)->{
                    if(n==0) engine.run(key,"수동",this);
                    else if(n==1) task(key);
                    else if(n==2) Shortcuts.pin(this,engine,key);
                    else delete(key);
                }).show());
        button(body,"프로필 추가",()->profile(null));
        for(String key:engine.keys("profile:")) {
            JSONObject rule=engine.get(key);
            button(body,(rule.optBoolean("enabled")?"● ":"○ ")+rule.optString("name"),()->new AlertDialog.Builder(this)
                    .setItems(new String[]{"편집","삭제"},(d,n)->{ if(n==0) profile(key); else delete(key); }).show());
        }
    }
    private void delete(String key) {
        if(key.startsWith("task:")) {
            for(String profile:engine.keys("profile:")) {
                JSONObject rule=engine.get(profile);
                if(key.equals(rule.optString("entry")) || key.equals(rule.optString("exit"))) {
                    Toast.makeText(this,rule.optString("name")+" 프로필에서 사용 중이에요.",Toast.LENGTH_LONG).show();
                    return;
                }
            }
        }
        new AlertDialog.Builder(this).setMessage(engine.get(key).optString("name")+" 삭제할까요?")
                .setNegativeButton("취소",null).setPositiveButton("삭제",(d,n)->{
                    engine.db.edit().remove(key).remove("active:"+key).remove("shortcut:"+key).apply();
                    if(key.startsWith("task:")) getSystemService(android.content.pm.ShortcutManager.class)
                            .disableShortcuts(Collections.singletonList(key),"삭제된 태스크");
                    home();
                }).show();
    }
    interface Save { void apply() throws JSONException; }
    private void editor(String title,LinearLayout fields,Save save) {
        ScrollView scroll=new ScrollView(this); scroll.addView(fields);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(title).setView(scroll)
                .setPositiveButton("저장",null).setNegativeButton("취소",null).create();
        dialog.show();
        dialog.getButton(-1).setOnClickListener(v->{
            try {save.apply(); dialog.dismiss(); home();}
            catch(IllegalArgumentException | JSONException ex) {Toast.makeText(this,ex.getMessage(),Toast.LENGTH_LONG).show();}
        });
    }
    private String required(EditText field) {
        String s=field.getText().toString().trim();
        if(s.isEmpty()) throw new IllegalArgumentException("빈 항목을 입력하세요.");
        return s;
    }
    private void task(String existing) {
        String key=existing==null?"task:"+UUID.randomUUID():existing;
        JSONObject obj=engine.get(key);
        LinearLayout form=column();
        EditText name=input(form,"태스크 이름",obj.optString("name"));
        StepEditor steps=new StepEditor(this,obj.optString("steps"));
        form.addView(steps);
        editor("태스크 편집",form,()->{
            String script=steps.script();
            obj.put("name",required(name)).put("steps",script);
            engine.db.edit().putString(key,obj.toString()).apply();
        });
    }
    private int minute(String text) {
        if(!text.matches("([01][0-9]|2[0-3]):[0-5][0-9]")) throw new IllegalArgumentException("시간은 HH:mm 형식으로 입력하세요.");
        return Integer.parseInt(text.substring(0,2))*60+Integer.parseInt(text.substring(3));
    }
    private String clock(int minute) { return String.format(Locale.ROOT,"%02d:%02d",minute/60,minute%60); }
    private void profile(String existing) {
        List<String> keys=engine.keys("task:");
        if(keys.isEmpty()) {Toast.makeText(this,"태스크를 먼저 저장하세요.",Toast.LENGTH_SHORT).show(); task(null); return;}
        String key=existing==null?"profile:"+UUID.randomUUID():existing;
        JSONObject obj=engine.get(key);
        LinearLayout form=column();
        EditText name=input(form,"프로필 이름",obj.optString("name"));
        CheckBox enabled=check(form,"활성화",obj.optBoolean("enabled",true));
        CheckBox weekday=check(form,"평일에만",obj.optBoolean("weekday"));
        List<CheckBox> conditions=new ArrayList<>();
        JSONArray stored=obj.optJSONArray("states");
        Set<String> previous=new HashSet<>();
        if(stored!=null) for(int i=0;i<stored.length();i++) previous.add(stored.optString(i));
        for(int i=0;i<Conditions.states.size();i++) conditions.add(check(form,Conditions.labels.get(i),previous.contains(Conditions.states.get(i))));
        label(form,"시간대 · 시작과 종료가 같으면 하루 종일");
        EditText start=input(form,"시작 HH:mm",clock(obj.optInt("start")));
        EditText end=input(form,"종료 HH:mm",clock(obj.optInt("end")));
        List<String> triggers=Arrays.asList("","screen_on","user_present","battery_changed","date_set","monitor_start");
        Spinner trigger=select(form,"실행 시점",Arrays.asList("조건 성립 시","화면이 켜질 때","잠금을 풀 때","배터리 정보 변경","날짜 변경","감시 시작"),triggers.indexOf(obj.optString("event")));
        List<String> names=new ArrayList<>();
        for(String task:keys) names.add(engine.get(task).optString("name"));
        Spinner entry=select(form,"실행할 태스크",names,keys.indexOf(obj.optString("entry")));
        List<String> exits=new ArrayList<>(names); exits.add(0,"없음");
        Spinner exit=select(form,"상태 조건 해제 시",exits,keys.indexOf(obj.optString("exit"))+1);
        editor("프로필 편집",form,()->{
            JSONArray states=new JSONArray();
            for(int i=0;i<conditions.size();i++) if(conditions.get(i).isChecked()) states.put(Conditions.states.get(i));
            obj.put("name",required(name)).put("enabled",enabled.isChecked()).put("weekday",weekday.isChecked())
                    .put("states",states).put("start",minute(required(start))).put("end",minute(required(end)))
                    .put("event",triggers.get(trigger.getSelectedItemPosition())).put("entry",keys.get(entry.getSelectedItemPosition()))
                    .put("exit",exit.getSelectedItemPosition()==0?"":keys.get(exit.getSelectedItemPosition()-1));
            SharedPreferences.Editor write=engine.db.edit().putString(key,obj.toString());
            if(!enabled.isChecked()) write.remove("active:"+key);
            write.apply();
            if(engine.db.getBoolean("monitor",false)) startForegroundService(new Intent(this,Monitor.class));
        });
    }
}
