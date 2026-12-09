package nz.co.fordwalls.speedometer;
public class SpeedBandsTest {
    static void eq(int a,int b){if(a!=b)throw new AssertionError(a+" != "+b);}
    public static void main(String[] args){
        SpeedBands d=SpeedBands.defaults();
        eq(d.colour(0),0xff35df78);eq(d.colour(49),0xff35df78);eq(d.colour(50),0xffffbd28);eq(d.colour(99),0xffffbd28);eq(d.colour(100),0xffff4646);eq(d.colour(180),0xffff4646);
        SpeedBands custom=new SpeedBands(new int[]{90,0,30},new int[]{0xffaa22cc,0xff123456,0xffabcdef});
        eq(custom.colour(29),0xff123456);eq(custom.colour(30),0xffabcdef);eq(custom.colour(90),0xffaa22cc);
        eq(SpeedBands.decode(custom.encode()).colour(90),0xffaa22cc);eq(SpeedBands.decode("bad").colour(100),0xffff4646);
        try{new SpeedBands(new int[]{0,0},new int[]{1,2});throw new AssertionError("duplicate accepted");}catch(IllegalArgumentException expected){}
        try{new SpeedBands(new int[]{1},new int[]{1});throw new AssertionError("missing zero accepted");}catch(IllegalArgumentException expected){}
        try{SpeedBands.parseColour("#123");throw new AssertionError("bad colour accepted");}catch(IllegalArgumentException expected){}
        System.out.println("Speed band tests passed");
    }
}
