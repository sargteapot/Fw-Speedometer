package nz.co.fordwalls.speedometer;

import java.time.*;

/** A local civil day beginning at a configurable hour/minute, not a fixed 24-hour interval. */
final class DailyWindow {
    static int minute(int value){return Math.max(0,Math.min(1439,value));}
    private static long boundary(LocalDate date,ZoneId zone,int resetMinute){
        int m=minute(resetMinute);
        // atZone shifts non-existent times forward in spring and chooses the earlier offset in autumn.
        return date.atTime(m/60,m%60).atZone(zone).toInstant().toEpochMilli();
    }
    static long start(long now,ZoneId zone,int resetMinute){
        LocalDate date=Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
        long today=boundary(date,zone,resetMinute);
        return now>=today?today:boundary(date.minusDays(1),zone,resetMinute);
    }
    static long next(long now,ZoneId zone,int resetMinute){
        LocalDate date=Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
        long today=boundary(date,zone,resetMinute);
        return now<today?today:boundary(date.plusDays(1),zone,resetMinute);
    }
    /** Attribute only the part of a valid monotonic GPS interval in the current day. */
    static void sample(DrivingStats out,long boundaryWall,long wallStamp,long from,long stamp,double oldSpeed,double speed){
        if(wallStamp<boundaryWall)return;
        long cutoff=stamp-(wallStamp-boundaryWall);
        if(from>0&&stamp>from&&stamp-from<=5000&&Double.isFinite(oldSpeed)){
            out.add(StatWindow.metres(from,stamp,oldSpeed,speed,cutoff),StatWindow.seconds(from,stamp,cutoff),0);
        }
        out.add(0,0,speed*3.6);
    }
}
