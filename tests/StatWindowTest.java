package nz.co.fordwalls.speedometer;
public class StatWindowTest {
    static void eq(double actual,double expected){if(Math.abs(actual-expected)>0.000001)throw new AssertionError(actual+" != "+expected);}
    public static void main(String[] args){
        eq(StatWindow.nextMode(0,-1),3);eq(StatWindow.nextMode(3,1),0);
        for(int i=0;i<4;i++)eq(StatWindow.nextMode(StatWindow.nextMode(i,1),-1),i);
        // Trip reset half way through a constant-speed sample: average and total keep full interval.
        long from=1000,to=2000,tripReset=1500,avgReset=0;
        eq(StatWindow.metres(from,to,20,20,tripReset),10);
        eq(StatWindow.metres(from,to,20,20,avgReset),20);
        eq(StatWindow.seconds(from,to,avgReset),1);
        // Average reset halfway through acceleration: trip is untouched, mean uses only post-reset speed.
        tripReset=0;avgReset=1500;
        eq(StatWindow.metres(from,to,10,30,tripReset),20);
        eq(StatWindow.metres(from,to,10,30,avgReset),12.5);
        eq(StatWindow.seconds(from,to,avgReset),.5);
        eq(StatWindow.metres(from,to,10,30,avgReset)/StatWindow.seconds(from,to,avgReset)*3.6,90);
        eq(StatWindow.metres(from,to,10,30,2200),0);
        eq(StatWindow.seconds(from,to,2200),0);
        eq(StatWindow.metres(from,to,10,30,100),20);
        System.out.println("Independent reset interval and swipe navigation tests passed");
    }
}
