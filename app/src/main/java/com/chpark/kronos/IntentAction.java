package com.chpark.kronos;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.widget.*;
import org.json.*;
import java.util.*;
import java.util.function.*;

final class IntentAction {
    static final String[] targets = {"Activity","Broadcast","Service"};
    final JSONObject spec;

    IntentAction(String value) {
        try { spec = new JSONObject(value); }
        catch (JSONException e) { throw new IllegalArgumentException("인텐트 설정을 읽을 수 없어요."); }
    }

    Intent build(UnaryOperator<String> expand) {
        String target = spec.optString("target");
        String action = expand.apply(spec.optString("action")).trim();
        String pkg = expand.apply(spec.optString("package")).trim();
        String cls = expand.apply(spec.optString("class")).trim();
        if (!Arrays.asList(targets).contains(target) || action.isEmpty())
            throw new IllegalArgumentException("대상과 Action을 지정하세요.");
        if ((!cls.isEmpty() || target.equals("Service")) && pkg.isEmpty())
            throw new IllegalArgumentException("클래스 또는 서비스를 지정할 때는 패키지를 입력하세요.");
        Intent intent = new Intent(action);
        if (!pkg.isEmpty()) intent.setPackage(pkg);
        if (!cls.isEmpty()) intent.setComponent(ComponentName.createRelative(pkg,cls));
        String category = spec.optString("category").trim();
        if (!category.isEmpty()) intent.addCategory(category);
        String uri = expand.apply(spec.optString("data"));
        String mime = spec.optString("mime").trim();
        intent.setDataAndType(uri.isEmpty()?null:Uri.parse(uri),mime.isEmpty()?null:mime);
        String raw = spec.optString("extras").trim();
        if (!raw.isEmpty()) {
            try {
                JSONObject extras = new JSONObject(raw);
                for (Iterator<String> keys=extras.keys(); keys.hasNext();) {
                    String key=keys.next();
                    Object val=extras.get(key);
                    if(val instanceof String s) intent.putExtra(key,expand.apply(s));
                    else if(val instanceof Boolean b) intent.putExtra(key,b.booleanValue());
                    else if(val instanceof Integer n) intent.putExtra(key,n.intValue());
                    else if(val instanceof Long n) intent.putExtra(key,n.longValue());
                    else if(val instanceof Double n) intent.putExtra(key,n.doubleValue());
                    else throw new IllegalArgumentException("Extra는 문자열·숫자·불리언 값을 지원해요.");
                }
            } catch(JSONException ex) {throw new IllegalArgumentException("Extras는 JSON 객체로 입력하세요.");}
        }
        return intent;
    }

    void send(Engine engine, Activity screen, String key, String title) {
        Intent intent=build(engine::expand);
        switch(spec.optString("target")) {
            case "Broadcast": engine.ctx.sendBroadcast(intent); break;
            case "Service":
                if(engine.ctx.startService(intent)==null) throw new IllegalStateException("서비스를 찾을 수 없어요.");
                break;
            case "Activity":
                if(screen!=null) { screen.startActivity(intent); break; }
                NotificationManager manager=engine.ctx.getSystemService(NotificationManager.class);
                manager.createNotificationChannel(new NotificationChannel("intents","인텐트 실행",NotificationManager.IMPORTANCE_DEFAULT));
                if(!manager.areNotificationsEnabled() || manager.getNotificationChannel("intents").getImportance()==0)
                    throw new IllegalStateException("인텐트 실행 알림이 꺼져 있어요.");
                PendingIntent tap=PendingIntent.getActivity(engine.ctx,key.hashCode(),intent,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
                manager.notify(key,4,new Notification.Builder(engine.ctx,"intents").setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle(title).setContentText("눌러서 앱 열기").setContentIntent(tap).setAutoCancel(true).build());
        }
    }

    static void edit(Activity activity,String stored,Consumer<String> save) {
        JSONObject prior=new IntentAction(stored.isEmpty()?"{}":stored).spec;
        LinearLayout form=new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        Spinner type=new Spinner(activity);
        type.setAdapter(new ArrayAdapter<>(activity,android.R.layout.simple_spinner_dropdown_item,targets));
        type.setSelection(Math.max(0,Arrays.asList(targets).indexOf(prior.optString("target"))));
        form.addView(type);
        Map<String,EditText> fields=new LinkedHashMap<>();
        String[][] labels={{"action","Action"},{"data","Data URI"},{"package","패키지"},{"class","클래스"},{"category","Category"},{"mime","MIME 타입"},{"extras","Extras (JSON 객체)"}};
        for(String[] pair:labels) {
            TextView label=new TextView(activity); label.setText(pair[1]); form.addView(label);
            EditText input=new EditText(activity); input.setSingleLine();
            input.setText(prior.optString(pair[0],pair[0].equals("action")?Intent.ACTION_VIEW:""));
            fields.put(pair[0],input); form.addView(input);
        }
        ScrollView scroll=new ScrollView(activity); scroll.addView(form);
        AlertDialog dialog=new AlertDialog.Builder(activity).setTitle("인텐트 전송").setView(scroll)
                .setPositiveButton("적용",null).setNegativeButton("취소",null).create();
        dialog.show();
        dialog.getButton(-1).setOnClickListener(v->{
            try {
                JSONObject spec=new JSONObject().put("target",type.getSelectedItem());
                for(Map.Entry<String,EditText> entry:fields.entrySet()) spec.put(entry.getKey(),entry.getValue().getText().toString().trim());
                new IntentAction(spec.toString()).build(UnaryOperator.identity());
                save.accept("send_intent "+spec);
                dialog.dismiss();
            } catch(JSONException | IllegalArgumentException e) { Toast.makeText(activity,e.getMessage(),Toast.LENGTH_LONG).show(); }
        });
    }
}
