package com.chpark.kronos;

import android.content.Intent;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class IntentActionTest {
    @Test public void mapDeepLinkAndTypedExtrasSurviveEditing() throws Exception {
        JSONObject spec=new JSONObject().put("target","Activity").put("action",Intent.ACTION_VIEW)
                .put("package","com.nhn.android.nmap").put("data","nmap://map?lat=%Lat")
                .put("extras",new JSONObject().put("count",3).put("voice",true).toString());
        Engine.validateScript("send_intent "+spec);
        Intent result=new IntentAction(spec.toString()).build(value -> value.replace("%Lat","37.5"));
        assertEquals("nmap://map?lat=37.5",result.getDataString());
        assertEquals("com.nhn.android.nmap",result.getPackage());
        assertEquals(3,result.getIntExtra("count",0));
        assertTrue(result.getBooleanExtra("voice",false));
    }
    @Test public void serviceRequiresPackage() {
        assertThrows(IllegalArgumentException.class,() -> Engine.validateScript(
                "send_intent {\"target\":\"Service\",\"action\":\"example.START\"}"));
    }
}
