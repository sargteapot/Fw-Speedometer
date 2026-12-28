package nz.co.fordwalls.speedometer;
public class OverlayOpacityTest {
    static void near(float a,float b){if(Math.abs(a-b)>.0021f)throw new AssertionError(a+" != "+b);}
    public static void main(String[] args){
        for(int i=20;i<=100;i++){
            float requested=OverlayOpacity.requested(i);
            for(float limit:new float[]{0f,.5f,.8f,1f}){
                float window=OverlayOpacity.windowForMode(true,limit);
                float solid=OverlayOpacity.windowForMode(false,limit);
                near(solid,1f);near(OverlayOpacity.visible(requested,solid),requested);
                int alpha=OverlayOpacity.pixelAlpha(requested,window);
                near(OverlayOpacity.visible(requested,window),Math.min(requested,limit));
                if(window>limit||alpha<0||alpha>255)throw new AssertionError("Unsafe or invalid opacity");
            }
        }
        near(OverlayOpacity.visible(1f,OverlayOpacity.windowForMode(false,.8f)),1f);
        near(OverlayOpacity.visible(1f,OverlayOpacity.windowForMode(true,.8f)),.8f);
        near(OverlayOpacity.requested(0),.2f);
        if(OverlayOpacity.TEMPORARY_MS!=5000L)throw new AssertionError("Temporary touch duration");
        near(OverlayOpacity.temporaryRequested(1f),1f);
        near(OverlayOpacity.temporaryRequested(.2f),.2f);
        near(OverlayOpacity.visible(OverlayOpacity.temporaryRequested(1f),OverlayOpacity.windowForMode(true,.8f)),.8f);
        for(int i=20;i<=100;i++)for(float limit:new float[]{.5f,.8f,1f}){
            float requested=OverlayOpacity.requested(i);
            near(OverlayOpacity.visible(OverlayOpacity.temporaryRequested(requested),OverlayOpacity.windowForMode(true,limit)),Math.min(requested,limit));
        }
        near(OverlayOpacity.visible(1f,OverlayOpacity.windowForMode(false,.8f)),1f);
        near(OverlayOpacity.requested(110),1f);
        if(OverlayOpacity.maximumPercent(.8f)!=80||OverlayOpacity.maximumPercent(1f)!=100)throw new AssertionError("Slider maximum");
        near(OverlayOpacity.forDisplay(1f,35,false),1f);
        near(OverlayOpacity.forDisplay(1f,35,true),.35f);
        near(OverlayOpacity.visible(OverlayOpacity.forDisplay(1f,35,true),OverlayOpacity.windowForMode(true,.8f)),.35f);
        near(OverlayOpacity.forDisplay(.45f,80,true),.8f);
        near(OverlayOpacity.forDisplay(.45f,80,false),.45f);
        System.out.println("Fixed window opacity and pixel alpha tests passed");
    }
}
