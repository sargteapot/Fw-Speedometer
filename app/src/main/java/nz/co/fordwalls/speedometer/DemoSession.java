package nz.co.fordwalls.speedometer;
import android.os.SystemClock;
/** Transient display-only simulation, never written to a GPS or vehicle record. */
final class DemoSession {
    private static boolean active;
    private static long start;
    static boolean active(){return active;}
    static void begin(int seconds){start=SystemClock.elapsedRealtime()+DemoSweep.countdownMillis(seconds);active=true;}
    static long elapsed(){return SystemClock.elapsedRealtime()-start;}
    static double speed(){return DemoSweep.speed(elapsed());}
    static String label(){long seconds=DemoSweep.remaining(elapsed());return seconds>0?"DEMO IN "+seconds:"DEMO";}
    static String countdown(){return Long.toString(DemoSweep.remaining(elapsed()));}
    static void end(){active=false;}
}
