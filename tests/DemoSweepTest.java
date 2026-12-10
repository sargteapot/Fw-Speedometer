package nz.co.fordwalls.speedometer;
public class DemoSweepTest {
    static void eq(double a,double b){if(Math.abs(a-b)>0.000001)throw new AssertionError(a+" != "+b);}
    public static void main(String[] args){
        eq(DemoSweep.countdownMillis(30),30000);eq(DemoSweep.countdownMillis(100),60000);
        eq(DemoSweep.remaining(-4900),5);eq(DemoSweep.remaining(0),0);
        eq(DemoSweep.durationMillis(1),10000);eq(DemoSweep.durationMillis(100),60000);
        for(int seconds=10;seconds<=60;seconds++){
            long d=DemoSweep.durationMillis(seconds);
            for(int low=0;low<=200;low+=50){
                double high=low+100;
                eq(DemoSweep.speed(-5000,d,low,high),low);
                eq(DemoSweep.speed(0,d,low,high),low);
                eq(DemoSweep.speed(d/4,d,low,high),low+50);
                eq(DemoSweep.speed(d/2,d,low,high),high);
                eq(DemoSweep.speed(d*3/4,d,low,high),low+50);
                eq(DemoSweep.speed(d,d,low,high),low);
                eq(DemoSweep.speed(d+1000,d,low,high),low);
            }
        }
        eq(DemoSweep.dialMaximum(200,250),260);
        eq(DemoSweep.dialMaximum(200,100),200);
        for(int n=0;n<=200;n+=5){
            eq(DialTicks.size(n,200,false),n%20==0?3:n%10==0?2:1);
            eq(DialTicks.size(n,200,true),n==0||n==200||n%20==10?3:n%10==0?2:1);
        }
        System.out.println("Demo sweep and dial ticks passed");
    }
}
