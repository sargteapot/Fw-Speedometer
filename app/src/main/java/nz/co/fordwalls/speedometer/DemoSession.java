package nz.co.fordwalls.speedometer;
import android.os.SystemClock;
/** Transient display-only simulation, never written to a GPS or vehicle record. */
final class DemoSession {
    private static boolean active;
    private static long start,duration=10000L;
    private static double low=0,high=200;
    static boolean active(){return active;}
    static void begin(int seconds,int durationSeconds,double minimumKmh,double maximumKmh){
        start=SystemClock.elapsedRealtime()+DemoSweep.countdownMillis(seconds);
        duration=DemoSweep.durationMillis(durationSeconds);
        low=Math.max(0,Math.min(300,minimumKmh));
        high=Math.max(low,Math.min(300,maximumKmh));
        active=true;
    }
    static long elapsed(){return SystemClock.elapsedRealtime()-start;}
    static long duration(){return duration;}
    static double speed(){return DemoSweep.speed(elapsed(),duration,low,high);}
    static int dialMaximum(int normal,boolean mph){return DemoSweep.dialMaximum(normal,SpeedBands.display(high,mph));}
    static String label(){long seconds=DemoSweep.remaining(elapsed());return seconds>0?"DEMO IN "+seconds:"DEMO";}
    static String countdown(){return Long.toString(DemoSweep.remaining(elapsed()));}
    static void end(){active=false;}
}
