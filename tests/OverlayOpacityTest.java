package nz.co.fordwalls.speedometer;
public class OverlayOpacityTest {
    static void near(float a,float b){if(Math.abs(a-b)>.0021f)throw new AssertionError(a+" != "+b);}
    public static void main(String[] args){
        for(int i=20;i<=100;i++){
            float requested=OverlayOpacity.requested(i);
            for(float limit:new float[]{0f,.5f,.8f,1f}){
                float window=OverlayOpacity.window(limit);
                int alpha=OverlayOpacity.pixelAlpha(requested,window);
                near(OverlayOpacity.visible(requested,window),Math.min(requested,limit));
                if(window>limit||alpha<0||alpha>255)throw new AssertionError("Unsafe or invalid opacity");
            }
        }
        near(OverlayOpacity.requested(0),.2f);
        near(OverlayOpacity.requested(110),1f);
        if(OverlayOpacity.maximumPercent(.8f)!=80||OverlayOpacity.maximumPercent(1f)!=100)throw new AssertionError("Slider maximum");
        System.out.println("Fixed window opacity and pixel alpha tests passed");
    }
}
