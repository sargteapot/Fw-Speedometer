package nz.co.fordwalls.speedometer;
import java.time.*;

public class DailyWindowTest {
    static long wall(String text,ZoneId zone){return LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli();}
    static void eq(long a,long b){if(a!=b)throw new AssertionError(a+" != "+b);}
    static void near(double a,double b){if(!Double.isFinite(a)||Math.abs(a-b)>.00001)throw new AssertionError(a+" != "+b);}
    public static void main(String[] args){
        ZoneId nz=ZoneId.of("Pacific/Auckland");
        long midnight=wall("2026-12-16T00:00",nz);
        eq(DailyWindow.start(midnight-1,nz,0),wall("2026-12-15T00:00",nz));
        eq(DailyWindow.start(midnight,nz,0),midnight);
        long four=wall("2026-12-16T04:00",nz);
        eq(DailyWindow.start(four-1,nz,240),wall("2026-12-15T04:00",nz));
        eq(DailyWindow.start(four,nz,240),four);
        eq(DailyWindow.next(four-1,nz,240),four);
        eq(DailyWindow.next(four,nz,240),wall("2026-12-17T04:00",nz));
        long spring=wall("2026-09-27T00:00",nz);
        eq(DailyWindow.next(spring,nz,0)-spring,23*3600000L);
        long autumn=wall("2026-04-05T00:00",nz);
        eq(DailyWindow.next(autumn,nz,0)-autumn,25*3600000L);
        long gap=wall("2026-09-27T03:30",nz);
        eq(DailyWindow.start(gap,nz,150),gap);
        long overlap=wall("2026-04-05T02:30",nz);
        eq(DailyWindow.start(overlap+3600000L,nz,150),overlap);
        DrivingStats day=new DrivingStats();
        DailyWindow.sample(day,midnight,midnight-1,1000,2000,20,20);
        near(day.metres,0);near(day.max,0);
        DailyWindow.sample(day,midnight,midnight+500,1000,2000,10,10);
        near(day.metres,5);near(day.seconds,.5);near(day.max,36);
        DailyWindow.sample(day,midnight,midnight+1000,2000,2500,10,20);
        near(day.metres,12.5);near(day.seconds,1);near(day.max,72);near(day.average(),45);
        DailyWindow.sample(day,midnight,midnight+9000,2500,10500,20,30);
        near(day.metres,12.5);near(day.max,108);
        DrivingStats combined=new DrivingStats();combined.merge(day);combined.merge(new DrivingStats(25,1,90));near(combined.average(),67.5);near(combined.max,108);
        near(day.movingSeconds,1);near(day.average(true),45);
        DailyWindow.sample(day,midnight,midnight+10000,10500,11500,0,0);
        near(day.seconds,2);near(day.movingSeconds,1);near(day.average(),22.5);near(day.average(true),45);
        System.out.println("Daily local reset, DST, moving intervals and aggregation checks passed");
    }
}
