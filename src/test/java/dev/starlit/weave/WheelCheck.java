package dev.starlit.weave;
public final class WheelCheck{
public static void main(String[] args) {
  int checks=0;
  for(int c=1;c<=12;c++){
    if(WheelMath.slot(0,0,c)!=-1)throw new AssertionError("center");checks++;
    for(int i=0;i<c;i++) {
      for(double n:new double[]{-.45,0,.45}){
        double a=(i+n)*2*Math.PI/c;
        if(WheelMath.slot(Math.sin(a)*68,-Math.cos(a)*68,c)!=i)throw new AssertionError("direction");
        checks++;
      }
    }
  }
  System.out.println(checks+" wheel checks passed");
}
}
