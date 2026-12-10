package com.chpark.kronos;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.*;
import java.util.*;

final class StepEditor extends LinearLayout {
    private final Activity activity;
    private final List<String> steps = new ArrayList<>();
    private static final String[] names = {"알림 표시","이 태스크의 알림 취소","짧은 메시지 표시","진동",
            "변수 저장","변수 지우기","변수 더하기","변수 빼기","태스크 중단","변수 값이 같으면","그 외","조건 종료","지도·웹 링크 열기","인텐트 전송"};

    StepEditor(Activity activity, String stored) {
        super(activity);
        this.activity = activity;
        setOrientation(VERTICAL);
        if (!stored.isEmpty()) steps.addAll(Arrays.asList(stored.split("\n")));
        render();
    }

    String script() {
        if (steps.isEmpty()) throw new IllegalArgumentException("액션을 하나 이상 추가하세요.");
        Engine.validateScript(String.join("\n",steps));
        return String.join("\n",steps);
    }

    private void button(String text, Runnable action) {
        Button button = new Button(activity);
        button.setText(text);
        button.setAllCaps(false);
        button.setOnClickListener(v -> action.run());
        addView(button);
    }

    private void render() {
        removeAllViews();
        for (int i = 0; i < steps.size(); i++) {
            int index = i;
            String[] pair = steps.get(i).split("\\s+",2);
            int type = Arrays.asList(Engine.actions).indexOf(pair[0]);
            String title = type < 0 ? pair[0] : names[type];
            button((i+1)+". "+title+(pair.length == 2 ? " · "+pair[1] : ""), () -> menu(index));
        }
        button("＋ 액션 추가", () -> new AlertDialog.Builder(activity).setTitle("액션 선택")
                .setItems(names,(dialog,type) -> edit(steps.size(),type,"")).show());
    }

    private void menu(int index) {
        List<String> choices = new ArrayList<>(Collections.singletonList("편집"));
        if (index > 0) choices.add("위로 이동");
        if (index+1 < steps.size()) choices.add("아래로 이동");
        choices.add("삭제");
        new AlertDialog.Builder(activity).setItems(choices.toArray(new String[0]),(dialog,which) -> {
            switch (choices.get(which)) {
                case "편집":
                    String[] pair = steps.get(index).split("\\s+",2);
                    int type = Arrays.asList(Engine.actions).indexOf(pair[0]);
                    if(type >= 0) edit(index,type,pair.length == 2 ? pair[1] : "");
                    return;
                case "위로 이동": Collections.swap(steps,index,index-1); break;
                case "아래로 이동": Collections.swap(steps,index,index+1); break;
                case "삭제": steps.remove(index); break;
            }
            render();
        }).show();
    }

    private EditText field(LinearLayout form, String hint, String value) {
        EditText input = new EditText(activity);
        input.setSingleLine(true);
        input.setHint(hint);
        input.setText(value);
        form.addView(input);
        return input;
    }

    private void edit(int index, int type, String value) {
        String action = Engine.actions[type];
        if(action.equals("send_intent")) {
            IntentAction.edit(activity,value,line -> {
                if(index==steps.size()) steps.add(line); else steps.set(index,line);
                render();
            });
            return;
        }
        boolean assignment = action.equals("set_variable") || action.equals("if");
        boolean arithmetic = action.equals("inc_variable") || action.equals("dec_variable");
        boolean noArgument = action.equals("stop") || action.equals("cancel_notification") || action.equals("else") || action.equals("end_if");
        String separator = assignment ? "=" : " ";
        String[] args = assignment || arithmetic ? value.split(separator,2) : new String[]{value};
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(VERTICAL);
        String hint = assignment || arithmetic || action.equals("clear_variable") ? "변수 이름" :
                action.equals("vibrate") ? "시간 (밀리초)" : action.equals("open_link") ? "링크 주소" : "메시지";
        EditText first = noArgument ? null : field(form,hint,args[0]);
        EditText second = assignment || arithmetic ? field(form,action.equals("if")?"비교할 값":assignment?"저장할 값":"정수",args.length==2?args[1]:"") : null;
        AlertDialog dialog = new AlertDialog.Builder(activity).setTitle(names[type]).setView(form)
                .setNegativeButton("취소",null).setPositiveButton("적용",null).create();
        dialog.show();
        dialog.getButton(-1).setOnClickListener(v -> {
            String line = action;
            if(first != null) line += " "+first.getText().toString().trim();
            if(second != null) line += separator+second.getText().toString().trim();
            try { Engine.validate(line); }
            catch(IllegalArgumentException error) { Toast.makeText(activity,error.getMessage(),Toast.LENGTH_SHORT).show(); return; }
            if(index == steps.size()) steps.add(line); else steps.set(index,line);
            dialog.dismiss();
            render();
        });
    }
}
