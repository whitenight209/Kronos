package com.chpark.kronos;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.json.*;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.time.LocalDateTime;
import java.util.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class EngineTest {
    final LocalDateTime monday=LocalDateTime.parse("2026-12-07T22:00");
    final Set<String> charging=Collections.singleton("power");
    @Test public void conditionOrderAndReentry() throws Exception {
        for(boolean plugFirst:new boolean[]{false,true}) {
            Engine e=new Engine(RuntimeEnvironment.getApplication());
            e.db.edit().clear().commit();
            JSONObject rule=new JSONObject().put("enabled",true).put("start",1320).put("end",360)
                    .put("states",new JSONArray().put("power")).put("entry","task:t").put("weekday",true);
            e.db.edit().putString("profile:r",rule.toString()).putString("task:t",new JSONObject()
                    .put("steps","inc_variable Count 1\nset_variable Last=%Count").toString()).apply();
            e.evaluate(monday.minusMinutes(1),plugFirst?charging:Collections.emptySet(),"");
            if(!plugFirst) e.evaluate(monday,Collections.emptySet(),"");
            e.evaluate(monday,charging,""); e.evaluate(monday.plusMinutes(1),charging,"");
            assertEquals("1",e.expand("%Last"));
            e.evaluate(monday.plusMinutes(2),Collections.emptySet(),"");
            e.evaluate(monday.plusMinutes(3),charging,"");
            assertEquals("2",e.expand("%Count"));
            assertTrue(Engine.matches(rule,monday.plusDays(5).withHour(1),charging));
        }
    }
    @Test public void eventOnlyRunsOnMatchingSignal() throws Exception {
        Engine e=new Engine(RuntimeEnvironment.getApplication());
        e.db.edit().putString("profile:e",new JSONObject().put("enabled",true).put("event","screen_on").put("entry","task:t").toString())
                .putString("task:t",new JSONObject().put("steps","inc_variable Count 1\nstop\nclear_variable Count").toString()).apply();
        e.evaluate(monday,charging,"screen_on");
        e.evaluate(monday,charging,"");
        assertEquals("1",e.expand("%Count"));
    }
    @Test public void editAndRunNestedConditionalTask() throws Exception {
        MainActivity activity=Robolectric.buildActivity(MainActivity.class).setup().get();
        String steps="set_variable Mode=quiet\nif Mode=loud\nif Mode=quiet\nstop\nelse\nstop\nend_if\nelse\nset_variable Result=ok\nend_if";
        StepEditor editor=new StepEditor(activity,steps);
        assertEquals(11,editor.getChildCount());
        Engine engine=new Engine(activity);
        engine.db.edit().putString("task:test",new JSONObject().put("steps",editor.script()).toString()).apply();
        engine.run("task:test","수동");
        assertEquals("ok",engine.expand("%Result"));
        assertThrows(IllegalArgumentException.class,()->Engine.validateScript("if Mode=quiet\nelse\nelse\nend_if"));
    }
    @Test public void shortcutRunsOnlyThePinnedTask() throws Exception {
        android.app.Activity host=Robolectric.buildActivity(android.app.Activity.class).setup().get();
        Engine engine=new Engine(host);
        String task="task:shortcut";
        engine.db.edit().putString(task,new JSONObject().put("steps","inc_variable Taps 1").toString())
                .putString("shortcut:"+task,"test-token").apply();
        android.content.Intent intent=new android.content.Intent("com.chpark.kronos.RUN_SAVED_TASK")
                .putExtra("task",task).putExtra("token","incorrect");
        host.setIntent(intent);
        Shortcuts.handle(host,engine);
        assertEquals("%Taps",engine.expand("%Taps"));
        intent.putExtra("token","test-token");
        Shortcuts.handle(host,engine);
        assertEquals("1",engine.expand("%Taps"));
    }
}
