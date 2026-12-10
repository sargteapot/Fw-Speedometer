package nz.co.fordwalls.speedometer;
public class OverlayOpacityTest {
    static void eq(float a,float b){if(Math.abs(a-b)>.00001f)throw new AssertionError(a+" != "+b);}
    public static void main(String[] args){
        for(int i=20;i<=100;i++){
            float requested=OverlayOpacity.requested(i);
            for(float limit:new float[]{.5f,.8f,1f}){
                float unlocked=OverlayOpacity.window(false,limit),locked=OverlayOpacity.window(true,limit);
                eq(OverlayOpacity.visible(requested,unlocked),requested);
                eq(OverlayOpacity.visible(requested,locked),Math.min(requested,limit));
                eq(OverlayOpacity.visible(requested,unlocked),requested);
                if(locked>limit)throw new AssertionError("Unsafe touch obscuring alpha");
            }
        }
        eq(OverlayOpacity.requested(0),.2f);
        eq(OverlayOpacity.requested(110),1f);
        eq(OverlayOpacity.visible(.5f,0f),0f);
        System.out.println("Overlay opacity lock/unlock tests passed");
    }
}
