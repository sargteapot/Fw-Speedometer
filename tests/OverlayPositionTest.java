package nz.co.fordwalls.speedometer;
public class OverlayPositionTest {
    static void eq(float a,float b){if(Math.abs(a-b)>.00001f)throw new AssertionError(a+" != "+b);}
    public static void main(String[] args){
        eq(OverlayPosition.fraction(30,100,.92f),.3f);
        eq(OverlayPosition.fraction(75,100,.2f),.75f);
        eq(OverlayPosition.fraction(0,0,.75f),.75f);
        eq(OverlayPosition.fraction(-5,100,.2f),0f);
        eq(OverlayPosition.fraction(200,100,.2f),1f);
        for(int mask=0;mask<8;mask++){
            boolean result=OverlayPosition.canSave((mask&1)!=0,(mask&2)!=0,(mask&4)!=0);
            if(result!=(mask==7))throw new AssertionError("Headless session must never overwrite the saved overlay position");
        }
        System.out.println("Overlay position persistence guards passed");
    }
}
