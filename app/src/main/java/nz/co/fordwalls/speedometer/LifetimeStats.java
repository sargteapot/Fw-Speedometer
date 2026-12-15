package nz.co.fordwalls.speedometer;
import android.content.SharedPreferences;

/** Migrate the surviving average/max windows once; total distance is stored separately. */
final class LifetimeStats {
    private static double readNumber(SharedPreferences p,String key){
        try{return Double.parseDouble(p.getString(key,"0"));}catch(Exception e){return 0;}
    }
    static DrivingStats read(SharedPreferences p,String id){
        String k="vehicle."+id+".";
        if(p.contains(k+"lifeSeconds"))return new DrivingStats(readNumber(p,k+"lifeDistance"),readNumber(p,k+"lifeSeconds"),readNumber(p,k+"lifeMax"),readNumber(p,k+"lifeMovingDistance"),readNumber(p,k+"lifeMovingSeconds"));
        return new DrivingStats(readNumber(p,k+(p.contains(k+"avgDistance")?"avgDistance":"trip")),readNumber(p,k+"seconds"),readNumber(p,k+"max"));
    }
    static double total(SharedPreferences p,String id){double n=readNumber(p,"vehicle."+id+".total");return Double.isFinite(n)&&n>=0?n:0;}
    static SharedPreferences.Editor write(SharedPreferences.Editor e,String id,DrivingStats s){
        String k="vehicle."+id+".";
        return e.putString(k+"lifeDistance",Double.toString(s.metres)).putString(k+"lifeSeconds",Double.toString(s.seconds)).putString(k+"lifeMax",Double.toString(s.max)).putString(k+"lifeMovingDistance",Double.toString(s.movingMetres)).putString(k+"lifeMovingSeconds",Double.toString(s.movingSeconds));
    }
}
