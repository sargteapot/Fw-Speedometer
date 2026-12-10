package nz.co.fordwalls.speedometer;
final class DialTicks {
    static int size(int v,int maximum,boolean offset){
        if(v==0||v==maximum||v%20==(offset?10:0))return 3;
        return v%10==0?2:1;
    }
}
