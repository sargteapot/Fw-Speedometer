package nz.co.fordwalls.speedometer;
public class DemoSweepTest {
    static void eq(double a,double b){if(Math.abs(a-b)>0.000001)throw new AssertionError(a+" != "+b);}
    public static void main(String[] args){
        eq(DemoSweep.countdownMillis(30),30000);eq(DemoSweep.countdownMillis(100),60000);
        eq(DemoSweep.remaining(-4900),5);eq(DemoSweep.remaining(0),0);
        eq(DemoSweep.speed(-5000),0);eq(DemoSweep.speed(0),0);eq(DemoSweep.speed(2500),100);
        eq(DemoSweep.speed(5000),200);eq(DemoSweep.speed(7500),100);eq(DemoSweep.speed(10000),0);eq(DemoSweep.speed(11000),0);
        for(int n=0;n<=200;n+=5){
            eq(DialTicks.size(n,200,false),n%20==0?3:n%10==0?2:1);
            eq(DialTicks.size(n,200,true),n==0||n==200||n%20==10?3:n%10==0?2:1);
        }
        System.out.println("Demo sweep and dial ticks passed");
    }
}
