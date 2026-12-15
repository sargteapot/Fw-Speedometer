package nz.co.fordwalls.speedometer;

import android.content.SharedPreferences;
import org.json.*;
import java.util.*;

/** A bounded, device-local journal of real tracking sessions, independent of vehicle counters. */
final class SessionHistory {
    static final int LIMIT=10;
    static int minimumSeconds(SharedPreferences p){return SessionHistoryPolicy.minimum(p.getInt("sessionHistoryMinimumSeconds",SessionHistoryPolicy.DEFAULT_SECONDS));}
    private static final String HISTORY="drivingSessionHistory",PENDING="drivingSessionPending";
    private static String id;
    private static boolean ended;
    static boolean ended(){return ended;}
    private static long first,last;
    private static final LinkedHashSet<String> profiles=new LinkedHashSet<>();
    static void note(String vehicle,long wallStamp){
        if(id==null){id=UUID.randomUUID().toString();first=wallStamp;last=wallStamp;profiles.clear();}
        last=Math.max(last,wallStamp);profiles.add(vehicle);
    }
    private static JSONObject snapshot(){
        DrivingStats s=DrivingStats.session;
        if(id==null||!(s.seconds>0||s.metres>0||s.max>0))return null;
        try{
            JSONArray vehicles=new JSONArray();for(String profile:profiles)vehicles.put(profile);
            return new JSONObject().put("id",id).put("start",first).put("end",last)
                .put("metres",s.metres).put("seconds",s.seconds).put("max",s.max).put("movingMetres",s.movingMetres).put("movingSeconds",s.movingSeconds).put("profiles",vehicles);
        }catch(JSONException e){return null;}
    }
    static JSONArray read(SharedPreferences p){
        try{return new JSONArray(p.getString(HISTORY,"[]"));}catch(JSONException e){return new JSONArray();}
    }
    private static JSONObject pending(SharedPreferences p){
        try{return new JSONObject(p.getString(PENDING,"{}"));}catch(JSONException e){return null;}
    }
    /** Same editor as lifetime/daily counters, avoiding a second competing GPS writer. */
    static void checkpoint(SharedPreferences.Editor e){
        JSONObject row=snapshot();
        if(row!=null)e.putString(PENDING,row.toString());
    }
    static void finish(SharedPreferences p){
        JSONObject row=snapshot();
        if(row==null)row=pending(p);
        JSONArray result=new JSONArray();
        Set<String> seen=new HashSet<>();
        if(row!=null&&SessionHistoryPolicy.eligible(row.optDouble("seconds",Double.NaN),minimumSeconds(p))&&!row.optString("id").isEmpty()&&seen.add(row.optString("id")))result.put(row);
        JSONArray old=read(p);
        for(int i=0;i<old.length()&&result.length()<LIMIT;i++){
            JSONObject prior=old.optJSONObject(i);
            if(prior!=null&&!prior.optString("id").isEmpty()&&seen.add(prior.optString("id")))result.put(prior);
        }
        p.edit().putString(HISTORY,result.toString()).remove(PENDING).apply();
        id=null;first=last=0;profiles.clear();ended=true;
    }
    static void restart(SharedPreferences p,long elapsed){
        finish(p);DrivingStats.restartSession(elapsed);ended=false;
    }
}
