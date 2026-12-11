package nz.co.fordwalls.speedometer;
/** Position belongs only to an attached floating display, never a headless service. */
final class OverlayPosition {
    static float clamp(float v){return Float.isFinite(v)?Math.max(0f,Math.min(1f,v)):0f;}
    static float fraction(int coordinate,int available,float previous){return available>0?clamp((float)coordinate/available):clamp(previous);}
    static boolean canSave(boolean loaded,boolean widget,boolean params){return loaded&&widget&&params;}
}
