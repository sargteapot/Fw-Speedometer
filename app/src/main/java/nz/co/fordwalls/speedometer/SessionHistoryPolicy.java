package nz.co.fordwalls.speedometer;

/** Minimum valid GPS tracking duration for a completed session to enter history. */
final class SessionHistoryPolicy {
    static final int DEFAULT_SECONDS=60;
    static final int[] OPTIONS={0,15,30,60,120,300,600};
    static int selection(int seconds){for(int i=0;i<OPTIONS.length;i++)if(OPTIONS[i]==seconds)return i;return 3;}
    static int minimum(int seconds){return OPTIONS[selection(seconds)];}
    static boolean eligible(double seconds,int minimum){
        return Double.isFinite(seconds)&&seconds>=0&&seconds>=minimum(minimum);
    }
}
