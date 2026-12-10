package nz.co.fordwalls.speedometer;

import android.graphics.*;

/** Original beveled seven-segment geometry shared by every instrument readout. */
final class SegmentDisplay {
    private static final String[] MASK={"abcdef","bc","abdeg","abcdg","bcfg","acdfg","acdefg","abc","abcdefg","abcdfg"};
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path=new Path();
    private static boolean digit(char ch){return ch>='0'&&ch<='9';}
    private static boolean segmentChar(char ch){return digit(ch)||ch=='-'||ch=='—'||ch=='.'||ch==':'||ch=='/';}
    private static float advance(char ch){return ch==' '? .38f : ch=='.'||ch==':'?.28f:Character.isLetter(ch)||ch=='/'?.76f:.72f;}
    private static float units(String s){float width=0;for(int i=0;i<s.length();i++)width+=advance(s.charAt(i));return Math.max(0,width-.10f);}
    void draw(Canvas c,String s,float cx,float cy,float width,float height,int color,int minSlots){
        if(s==null||s.isEmpty()||width<=0||height<=0)return;
        float length=units(s),h=Math.min(height,width/Math.max(length,minSlots*.72f-.10f));
        drawAt(c,s,cx-length*h/2,cy-h/2,h,color);
    }
    private void drawAt(Canvas c,String s,float x,float y,float h,int color){
        float w=h*.62f;
        int dark=0xff1c292f;
        paint.setStyle(Paint.Style.FILL);
        for(int i=0;i<s.length();i++){
            char ch=s.charAt(i);
            if(ch==' '){x+=advance(ch)*h;continue;}
            float t=h*(Character.isLetter(ch)||ch=='/'?.095f:.112f),g=h*.012f;
            if(ch=='.'||ch==':'){
                paint.setColor(color);float left=x+h*.045f;
                if(ch==':')c.drawRect(left,y+h*.30f,left+t,y+h*.30f+t,paint);
                float dotY=y+h*(ch==':'?.61f:.88f);
                c.drawRect(left,dotY,left+t,dotY+t,paint);
            }else{
                if(Character.isLetter(ch)||ch=='/'){
                    drawLetter(c,Character.toUpperCase(ch),x,y,w,h,t,color);
                    x+=advance(ch)*h;continue;
                }
                String on=digit(ch)?MASK[ch-'0']:"g";
                float a=x+t/2+g,b=x+w-t/2-g,top=y+t/2,mid=y+h/2,bot=y+h-t/2,l=x+t/2,r=x+w-t/2;
                float[][] lines={{a,top,b,top},{r,top+t*.56f+g,r,mid-t*.56f-g},{r,mid+t*.56f+g,r,bot-t*.56f-g},{a,bot,b,bot},{l,mid+t*.56f+g,l,bot-t*.56f-g},{l,top+t*.56f+g,l,mid-t*.56f-g},{a,mid,b,mid},{l+t*.50f,top+t*.45f,x+w/2-t*.12f,mid-t*.55f},{r-t*.50f,top+t*.45f,x+w/2+t*.12f,mid-t*.55f},{x+w/2-t*.12f,mid+t*.55f,l+t*.50f,bot-t*.45f},{x+w/2+t*.12f,mid+t*.55f,r-t*.50f,bot-t*.45f},{x+w/2,top+t*.65f,x+w/2,mid-t*.65f},{x+w/2,mid+t*.65f,x+w/2,bot-t*.65f}};
                for(int j=0;j<lines.length;j++){boolean lit=on.indexOf((char)('a'+j))>=0;if(lit||(j<7&&h>=22))bar(c,lines[j],t,lit?color:dark);}
            }
            x+=advance(ch)*h;
        }
    }
    private void drawLetter(Canvas c,char ch,float x,float y,float w,float h,float t,int color){
        float l=x+t/2,r=x+w-t/2,top=y+t/2,bot=y+h-t/2,mid=y+h*.50f,center=x+w/2;
        float g=h*.018f;
        float[][] strokes;
        switch(ch){
            case 'K':strokes=new float[][]{{l,top,l,mid-g},{l,mid+g,l,bot},{l+t*.65f,mid-g,r,top},{l+t*.65f,mid+g,r,bot}};break;
            case 'M':strokes=new float[][]{{l,top,l,mid-g},{l,mid+g,l,bot},{r,top,r,mid-g},{r,mid+g,r,bot},{l+t*.65f,top+t*.45f,center,mid},{r-t*.65f,top+t*.45f,center,mid}};break;
            case 'H':strokes=new float[][]{{l,top,l,mid-g},{l,mid+g,l,bot},{r,top,r,mid-g},{r,mid+g,r,bot},{l+t*.7f,mid,r-t*.7f,mid}};break;
            case 'P':strokes=new float[][]{{l,top,l,mid-g},{l,mid+g,l,bot},{l+t*.7f,top,r-t*.7f,top},{r,top+t*.7f,r,mid-t*.7f},{l+t*.7f,mid,r-t*.7f,mid}};break;
            case 'I':strokes=new float[][]{{l,top,r,top},{center,top+t*.7f,center,mid-g},{center,mid+g,center,bot-t*.7f},{l,bot,r,bot}};break;
            case 'S':strokes=new float[][]{{l+t*.7f,top,r,top},{l,top+t*.7f,l,mid-t*.7f},{l+t*.7f,mid,r-t*.7f,mid},{r,mid+t*.7f,r,bot-t*.7f},{l,bot,r-t*.7f,bot}};break;
            case '/':strokes=new float[][]{{l,bot,r,top}};break;
            default:return;
        }
        for(float[] line:strokes)bar(c,line,t,color);
    }
    private void bar(Canvas c,float[] a,float t,int color){
        float dx=a[2]-a[0],dy=a[3]-a[1],len=(float)Math.hypot(dx,dy);if(len<=0)return;
        float ux=dx/len,uy=dy/len,nx=-uy*t/2,ny=ux*t/2,tip=Math.min(t*.5f,len*.3f);
        path.reset();path.moveTo(a[0],a[1]);path.lineTo(a[0]+ux*tip+nx,a[1]+uy*tip+ny);path.lineTo(a[2]-ux*tip+nx,a[3]-uy*tip+ny);path.lineTo(a[2],a[3]);path.lineTo(a[2]-ux*tip-nx,a[3]-uy*tip-ny);path.lineTo(a[0]+ux*tip-nx,a[1]+uy*tip-ny);path.close();
        paint.setColor(color);c.drawPath(path,paint);
    }
    // Numeric runs use the same segments; surrounding units and labels retain readable text.
    private static boolean numericRun(String s,int i){char ch=s.charAt(i);if(digit(ch))return true; if((ch=='-'||ch=='—'||ch=='.'||ch==':')&&((i>0&&segmentChar(s.charAt(i-1)))||(i+1<s.length()&&segmentChar(s.charAt(i+1)))))return true; java.util.regex.Matcher m=java.util.regex.Pattern.compile("(?i)(?<![a-z])(?:km/h|mph|km|mi|m|s)(?![a-z])").matcher(s);while(m.find())if(i>=m.start()&&i<m.end())return true;return false;}
    float measure(String s,Paint label,float height){
        float w=0;for(int i=0;i<s.length();){boolean n=numericRun(s,i);int j=i+1;while(j<s.length()&&numericRun(s,j)==n)j++;String run=s.substring(i,j);w+=n?units(run)*height+height*.08f:label.measureText(run);i=j;}return w;
    }
    void mixed(Canvas c,String s,float cx,float baseline,Paint label,int color){
        float height=label.getTextSize()*.82f, x=cx-measure(s,label,height)/2;
        Paint.Align prior=label.getTextAlign();label.setTextAlign(Paint.Align.LEFT);
        for(int i=0;i<s.length();){boolean n=numericRun(s,i);int j=i+1;while(j<s.length()&&numericRun(s,j)==n)j++;String run=s.substring(i,j);
            if(n){drawAt(c,run,x,baseline-height,height,color);x+=units(run)*height+height*.08f;}
            else{c.drawText(run,x,baseline,label);x+=label.measureText(run);}i=j;
        }label.setTextAlign(prior);
    }
}
