package nz.co.fordwalls.speedometer;

import java.util.Arrays;
import java.util.Locale;

final class SpeedBands {
    final int[] starts, colours;
    SpeedBands(int[] input, int[] values) {
        if(input.length!=values.length || input.length<1 || input.length>12)throw new IllegalArgumentException();
        Integer[] order=new Integer[input.length];for(int i=0;i<order.length;i++)order[i]=i;
        Arrays.sort(order,(a,b)->Integer.compare(input[a],input[b]));
        starts=new int[input.length];colours=new int[input.length];
        for(int i=0;i<order.length;i++){
            int n=order[i];starts[i]=input[n];colours[i]=values[n]|0xff000000;
            if(starts[i]<0||starts[i]>300||(i==0&&starts[i]!=0)||(i>0&&starts[i]==starts[i-1]))throw new IllegalArgumentException();
        }
    }
    // Stored speeds remain km/h; presentation can use mph without changing distance records.
    static double display(double kmh,boolean mph){return mph?kmh/1.609344:kmh;}
    static int shown(int kmh,boolean mph){return (int)Math.round(display(kmh,mph));}
    static int canonical(int speed,boolean mph){return mph?(int)Math.round(speed*1.609344):speed;}
    static int dialMax(int range,boolean mph){return !mph?range:range==120?80:range==220?140:120;}
    static String unit(boolean mph){return mph?"mph":"km/h";}
    int displayColour(double kmh,boolean mph){long speed=Math.round(display(kmh,mph));int result=colours[0];for(int i=1;i<starts.length&&speed>=shown(starts[i],mph);i++)result=colours[i];return result;}
    static SpeedBands defaults(){return new SpeedBands(new int[]{0,50,100},new int[]{0xff35df78,0xffffbd28,0xffff4646});}
    int colour(long speed){int result=colours[0];for(int i=1;i<starts.length&&speed>=starts[i];i++)result=colours[i];return result;}
    static int parseColour(String s){if(!s.matches("#[0-9a-fA-F]{6}"))throw new IllegalArgumentException();return 0xff000000|Integer.parseInt(s.substring(1),16);}
    String encode(){StringBuilder s=new StringBuilder();for(int i=0;i<starts.length;i++){if(i>0)s.append(",");s.append(starts[i]).append(":").append(String.format(Locale.US,"#%06X",colours[i]&0xffffff));}return s.toString();}
    static SpeedBands decode(String value){try{String[] rows=value.split(",");int[] s=new int[rows.length],c=new int[rows.length];for(int i=0;i<rows.length;i++){String[] parts=rows[i].split(":");s[i]=Integer.parseInt(parts[0]);c[i]=parseColour(parts[1]);}return new SpeedBands(s,c);}catch(RuntimeException e){return defaults();}}
}
