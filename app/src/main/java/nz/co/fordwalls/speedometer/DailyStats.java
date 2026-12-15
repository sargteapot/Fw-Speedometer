package nz.co.fordwalls.speedometer;

import android.content.SharedPreferences;
import java.time.ZoneId;

/** One active vehicle's daily window. Saved alongside lifetime counters on GPS handoff and shutdown. */
final class DailyStats {
    private final SharedPreferences prefs;
    private final String id;
    private long period=Long.MIN_VALUE,revision=Long.MIN_VALUE;
    private DrivingStats stats=new DrivingStats();
    DailyStats(SharedPreferences prefs,String id){this.prefs=prefs;this.id=id;ensure(System.currentTimeMillis());}
    static int resetMinute(SharedPreferences p){return DailyWindow.minute(p.getInt("dailyResetMinute",0));}
    static long revision(SharedPreferences p){return p.getLong("dailyResetRevision",0L);}
    static String resetLabel(int minutes){int m=DailyWindow.minute(minutes);return String.format(java.util.Locale.ROOT,"%02d:%02d",m/60,m%60);}
    static void changeReset(SharedPreferences p,int minutes){
        int next=DailyWindow.minute(minutes);
        if(next==resetMinute(p))return;
        // A changed schedule starts a fresh daily bucket for all profiles, including inactive ones.
        p.edit().putInt("dailyResetMinute",next).putLong("dailyResetRevision",revision(p)+1).putLong("dailyResetChangedAt",System.currentTimeMillis()).apply();
    }
    boolean ensure(long now){
        long start=DailyWindow.start(now,ZoneId.systemDefault(),resetMinute(prefs)),rev=revision(prefs);
        if(start==period&&rev==revision)return false;
        period=start;revision=rev;stats=readCurrent(prefs,id,period,revision);
        return true;
    }
    private static double number(SharedPreferences p,String key){
        try{return Double.parseDouble(p.getString(key,"0"));}catch(Exception e){return 0;}
    }
    static DrivingStats readCurrent(SharedPreferences p,String id,long period,long revision){
        String k="vehicle."+id+".daily.";
        if(p.getLong(k+"period",Long.MIN_VALUE)!=period||p.getLong(k+"revision",Long.MIN_VALUE)!=revision)return new DrivingStats();
        return new DrivingStats(number(p,k+"metres"),number(p,k+"seconds"),number(p,k+"max"),number(p,k+"movingMetres"),number(p,k+"movingSeconds"));
    }
    DrivingStats current(long now){ensure(now);return stats;}
    DrivingStats other(String otherId){return readCurrent(prefs,otherId,period,revision);}
    void sample(long nowWall,long nowElapsed,long from,long stamp,double oldSpeed,double speed){
        ensure(nowWall);
        long cutoff=Math.max(period,Math.min(nowWall,prefs.getLong("dailyResetChangedAt",Long.MIN_VALUE)));
        DailyWindow.sample(stats,cutoff,nowWall-(nowElapsed-stamp),from,stamp,oldSpeed,speed);
    }
    SharedPreferences.Editor write(SharedPreferences.Editor e,long now){
        ensure(now);
        String k="vehicle."+id+".daily.";
        return e.putLong(k+"period",period).putLong(k+"revision",revision)
            .putString(k+"metres",Double.toString(stats.metres)).putString(k+"seconds",Double.toString(stats.seconds)).putString(k+"max",Double.toString(stats.max)).putString(k+"movingMetres",Double.toString(stats.movingMetres)).putString(k+"movingSeconds",Double.toString(stats.movingSeconds));
    }
}
