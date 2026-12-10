package nz.co.fordwalls.speedometer;

/** Presentation-only test curve, never a GPS sample. Times are monotonic milliseconds. */
final class DemoSweep {
    static final long DURATION=10000L;
    static long countdownMillis(int seconds){return Math.max(0,Math.min(60,seconds))*1000L;}
    static double speed(long elapsed){long t=Math.max(0,Math.min(DURATION,elapsed));return 200.0*(1.0-Math.abs(t-5000L)/5000.0);}
    static long remaining(long elapsed){return Math.max(0,(-elapsed+999L)/1000L);}
}
