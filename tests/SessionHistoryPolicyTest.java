package nz.co.fordwalls.speedometer;
public class SessionHistoryPolicyTest {
    static void check(boolean ok){if(!ok)throw new AssertionError("Session minimum duration");}
    public static void main(String[] args){
        int min=SessionHistoryPolicy.DEFAULT_SECONDS;
        check(min==60);
        check(!SessionHistoryPolicy.eligible(0,min));
        check(!SessionHistoryPolicy.eligible(59.999,min));
        check(SessionHistoryPolicy.eligible(60,min));
        check(SessionHistoryPolicy.eligible(60.001,min));
        check(!SessionHistoryPolicy.eligible(119,120));
        check(SessionHistoryPolicy.eligible(120,120));
        check(SessionHistoryPolicy.eligible(0,0));
        check(!SessionHistoryPolicy.eligible(Double.NaN,0));
        check(!SessionHistoryPolicy.eligible(-1,0));
        check(SessionHistoryPolicy.minimum(-1)==60);
        check(SessionHistoryPolicy.minimum(999)==60);
        System.out.println("Session history duration threshold checks passed");
    }
}
