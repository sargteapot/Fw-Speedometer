package nz.co.fordwalls.speedometer;

import android.content.SharedPreferences;
import org.json.*;
import java.util.UUID;

/** Local per-vehicle performance history. Simulated and invalid runs are never recorded. */
final class PerformanceHistory {
    private static final int LIMIT=200;
    static JSONArray read(SharedPreferences prefs,String vehicle){
        try{return new JSONArray(prefs.getString("vehicle."+vehicle+".testHistory","[]"));}
        catch(JSONException e){return new JSONArray();}
    }
    private static void putFinite(JSONObject row,String key,double value)throws JSONException{
        if(Double.isFinite(value))row.put(key,value);
    }
    static boolean append(SharedPreferences prefs,String vehicle,PerformanceRun run,String id,long timestamp){
        if(!run.recordable())return false;
        try{
            JSONArray previous=read(prefs,vehicle);
            for(int i=0;i<previous.length();i++){JSONObject row=previous.optJSONObject(i);if(row!=null&&id.equals(row.optString("id")))return true;}
            JSONObject row=new JSONObject().put("id",id).put("date",timestamp).put("status",run.status);
            putFinite(row,"sixty",run.sixty);putFinite(row,"hundred",run.hundred);putFinite(row,"sixtyMph",run.sixtyMph);
            putFinite(row,"eighth",run.eighth);putFinite(row,"quarter",run.quarter);putFinite(row,"trap",run.trap);
            putFinite(row,"metres",run.metres);putFinite(row,"elapsed",run.elapsed);
            JSONArray result=new JSONArray().put(row);
            for(int i=0;i<Math.min(LIMIT-1,previous.length());i++)result.put(previous.get(i));
            return prefs.edit().putString("vehicle."+vehicle+".testHistory",result.toString()).commit();
        }catch(JSONException e){return false;}
    }
    static void restore(PerformanceRun run,JSONObject row){
        run.clear();if(row==null)return;
        run.sixty=row.optDouble("sixty",Double.NaN);run.hundred=row.optDouble("hundred",Double.NaN);
        run.sixtyMph=row.optDouble("sixtyMph",Double.NaN);run.eighth=row.optDouble("eighth",Double.NaN);
        run.quarter=row.optDouble("quarter",Double.NaN);run.trap=row.optDouble("trap",Double.NaN);
        run.metres=row.optDouble("metres",0);run.elapsed=row.optDouble("elapsed",0);
        run.state=PerformanceRun.State.FINISHED;run.status="Saved · "+row.optString("status","Test completed");
    }
    static String newId(){return UUID.randomUUID().toString();}
}
